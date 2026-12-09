;; Copyright © Manetu, Inc.  All rights reserved

(ns temporal.testing.env
  "Methods and utilities to assist with unit-testing Temporal workflows"
  (:require [medley.core :as m]
            [temporal.client.worker :as worker]
            [temporal.client.options :as copts]
            [temporal.internal.utils :as u]
            [temporal.internal.search-attributes :as search-attributes])
  (:import [io.temporal.testing TemporalDevServerOptions TemporalDevServerOptions$Builder TestWorkflowEnvironment TestEnvironmentOptions TestEnvironmentOptions$Builder]))

(defn set-search-attributes [^TestEnvironmentOptions$Builder builder attributes]
  (run! (fn [[name value]]
          (.registerSearchAttribute builder name (search-attributes/indexvalue-type-> value)))
        attributes))

(def ^:no-doc test-env-options
  {:worker-factory-options         #(.setWorkerFactoryOptions ^TestEnvironmentOptions$Builder %1 (worker/worker-factory-options-> %2))
   :workflow-client-options        #(.setWorkflowClientOptions ^TestEnvironmentOptions$Builder %1 (copts/workflow-client-options-> %2))
   :workflow-service-stub-options  #(.setWorkflowServiceStubsOptions ^TestEnvironmentOptions$Builder %1 (copts/stub-options-> %2))
   :metrics-scope                  #(.setMetricsScope ^TestEnvironmentOptions$Builder %1 %2)
   :search-attributes              set-search-attributes})

(defn ^:no-doc test-env-options->
  ^TestEnvironmentOptions [params]
  (->> (merge {:workflow-client-options nil} params)
       (u/build (TestEnvironmentOptions/newBuilder) test-env-options)))

(defn create
  "
Creates a mock Temporal backend, suitable for unit testing.

A worker may be created with [[start]] and a client may be connected with [[get-client]]

Arguments:

- `options`: Client configuration option map (See below)

#### options map

| Value                           | Description                                   | Type         | Default |
| -------------------------       | --------------------------------------------- | ------------ | ------- |
| :worker-factory-options         |                                               | [[temporal.client.worker/worker-factory-options]] | |
| :workflow-client-options        |                                               | [[temporal.client.options/workflow-client-options]] | |
| :workflow-service-stub-options  |                                               | [[temporal.client.options/stub-options]] | |
| :metrics-scope                  | The scope to be used for metrics reporting    | [Scope](https://github.com/uber-java/tally/blob/master/core/src/main/java/com/uber/m3/tally/Scope.java) | |
| :search-attributes              | Add a map of search attributes to be registered on the Temporal Server. Format: `{\"Key\" :keyword}`. For runtime value formats, see [Search attribute input formats](/doc/workflows.md#search-attribute-input-formats). | map | |


Valid search-attributes types: see [[temporal.workflow/upsert-search-attributes]]

```clojure
(create {:search-attributes {\"CustomerId\" :keyword
                             \"OrderTotal\" :double}})
```

"
  (^TestWorkflowEnvironment []
   (create {}))

  (^TestWorkflowEnvironment [options]
   (TestWorkflowEnvironment/newInstance (test-env-options-> options))))

(def ^:no-doc dev-server-options
  {:existing-path     #(.setExistingPath ^TemporalDevServerOptions$Builder %1 %2)
   :download-version  #(.setDownloadVersion ^TemporalDevServerOptions$Builder %1 %2)
   :download-enabled  #(.setDownloadEnabled ^TemporalDevServerOptions$Builder %1 %2)
   :ip                #(.setIp ^TemporalDevServerOptions$Builder %1 %2)
   :port              #(.setPort ^TemporalDevServerOptions$Builder %1 (int %2))
   :ui-enabled        #(.setUiEnabled ^TemporalDevServerOptions$Builder %1 %2)
   :ui-port           #(.setUiPort ^TemporalDevServerOptions$Builder %1 (int %2))
   :database-filename #(.setDatabaseFilename ^TemporalDevServerOptions$Builder %1 %2)
   :log-level         #(.setLogLevel ^TemporalDevServerOptions$Builder %1 %2)
   :log-format        #(.setLogFormat ^TemporalDevServerOptions$Builder %1 %2)
   :startup-timeout   #(.setStartupTimeout ^TemporalDevServerOptions$Builder %1 %2)
   :extra-args        #(.setExtraArgs ^TemporalDevServerOptions$Builder %1 ^java.util.List (vec %2))})

(defn ^:no-doc dev-server-options->
  ^TemporalDevServerOptions [params]
  (u/build (TemporalDevServerOptions/newBuilder) dev-server-options params))

(defn start-local
  "
Like [[create]], but backs the environment with a real Temporal dev server (the Temporal CLI's `temporal server
start-dev`) instead of the in-memory mock.  Requires the Temporal CLI, which is downloaded automatically unless
`:existing-path` is given.  (Not experimental as of Temporal Java SDK 1.41.)

Use [[start]], [[get-client]], [[stop]] and [[synchronized-stop]] exactly as with [[create]].

Arguments:

- `options`: Same as [[create]]
- `dev-server-options`: (optional) Dev server option map (see below)

#### dev-server-options map

| Value               | Description                                                | Type     | Default |
| ------------------- | ---------------------------------------------------------- | -------- | ------- |
| :existing-path      | Path of an existing Temporal CLI executable to use         | String   | |
| :download-version   | CLI version to download                                    | String   | |
| :download-enabled   | Whether the CLI may be downloaded                          | boolean  | true |
| :ip                 | IP to bind the server to                                   | String   | |
| :port               | Frontend port                                              | int      | random |
| :ui-enabled         | Enable the Web UI                                          | boolean  | false |
| :ui-port            | Web UI port                                                | int      | |
| :database-filename  | Persist state to this file rather than in memory           | String   | |
| :log-level          | Server log level                                           | String   | |
| :log-format         | Server log format                                          | String   | |
| :startup-timeout    | How long to wait for the server to come up                 | [Duration](https://docs.oracle.com/javase/8/docs/api//java/time/Duration.html) | |
| :extra-args         | Additional CLI arguments                                   | [String] | |

```clojure
(let [env (start-local {} {:existing-path \"/opt/homebrew/bin/temporal\"})]
  (start env {:task-queue ::my-queue})
  ;; create and invoke workflows
  (synchronized-stop env))
```
"
  (^TestWorkflowEnvironment []
   (start-local {} {}))

  (^TestWorkflowEnvironment [options]
   (start-local options {}))

  (^TestWorkflowEnvironment [options dev-server-options]
   (TestWorkflowEnvironment/startLocal (test-env-options-> options) (dev-server-options-> dev-server-options))))

(defn start
  "
Starts a Temporal worker associated with the mock environment created with [[create]].

Arguments:

  - `options`:  See [[temporal.client.worker/worker-options]]

```clojure
(let [env (create)]
  (start env {:task-queue ::my-queue :ctx {:some \"context\"}})
  ;; create and invoke workflows
  (stop env))
```
"
  [^TestWorkflowEnvironment env {:keys [task-queue] :as options}]
  (let [options (dissoc options :task-queue)
        worker (.newWorker env (u/namify task-queue) (worker/worker-options-> options))]
    (worker/init worker options)
    (.start env)
    worker))

(defn stop
  "
Stops the test environment created by [[create]].  Does not wait for shutdown to complete.  For coordinated shutdown,
see [[synchronized-stop]].

```clojure
(stop instance)
```
"
  [^TestWorkflowEnvironment env]
  (.shutdown env))

(defn synchronized-stop
  "
Stops the test environment created by [[create]].  Blocks until the environment has shut down.  For async termination,
see [[stop]]

```clojure
(synchronized-stop instance)
```
"
  [^TestWorkflowEnvironment env]
  (.close env))

(defn get-client
  "Returns a client instance associated with the mock environment created by [[create]]"
  [^TestWorkflowEnvironment env]
  (.getWorkflowClient env))
