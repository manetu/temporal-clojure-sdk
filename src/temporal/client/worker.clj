;; Copyright © Manetu, Inc.  All rights reserved

(ns temporal.client.worker
  "Methods for managing a Temporal worker instance"
  (:require [taoensso.timbre :as log]
            [temporal.internal.activity :as a]
            [temporal.internal.utils :as u]
            [temporal.internal.workflow :as w])
  (:import [io.temporal.common.interceptors WorkerInterceptor]
           [io.temporal.worker Worker WorkerFactory WorkerFactoryOptions WorkerFactoryOptions$Builder WorkerOptions WorkerOptions$Builder WorkerPlugin]
           [io.temporal.worker.tuning PollerBehavior PollerBehaviorAutoscaling]
           [io.temporal.workflow DynamicWorkflow]
           [temporal.internal.dispatcher DynamicWorkflowProxy]))

(defn ^:no-doc init
  "
Initializes a worker instance, suitable for real connections or unit-testing with temporal.testing.env
"
  [^Worker worker {:keys [ctx hot-reload-activities? hot-reload-workflows?] {:keys [activities workflows] :as dispatch} :dispatch}]
  (let [activity-dispatch-opts {:hot-reload? hot-reload-activities?}
        workflow-dispatch-opts {:hot-reload? hot-reload-workflows?}
        dispatch (if (nil? dispatch)
                   {:activities (a/auto-dispatch activity-dispatch-opts)
                    :workflows  (w/auto-dispatch workflow-dispatch-opts)}
                   {:activities (a/import-dispatch activities activity-dispatch-opts)
                    :workflows  (w/import-dispatch workflows workflow-dispatch-opts)})]
    (log/trace "init:" dispatch)
    (.registerActivitiesImplementations worker (to-array [(a/dispatcher ctx (:activities dispatch))]))
    (.registerWorkflowImplementationFactory worker DynamicWorkflowProxy
                                            (u/->Func
                                             (fn []
                                               (new DynamicWorkflowProxy
                                                    (reify DynamicWorkflow
                                                      (execute [_ args]
                                                        (w/execute ctx (:workflows dispatch) args)))))))))
(def worker-factory-options
  "
Options for configuring the worker-factory (See [[start]])

| Value                                          | Description                                                        | Type             | Default |
| ------------                                   | ----------------------------------------------------------------- | ---------------- | ------- |
| :enable-logging-in-replay                      |                                                                    | boolean | false       |
| :max-workflow-thread-count                     | Maximum number of threads available for workflow execution across all workers created by the Factory. | int | 600 |
| :worker-interceptors                           | Collection of WorkerInterceptors                                   | [WorkerInterceptor](https://javadoc.io/doc/io.temporal/temporal-sdk/latest/io/temporal/common/interceptors/WorkerInterceptor.html) | |
| :plugins                                       | Collection of plugins to customize worker behavior (since Temporal Java SDK 1.33).  | [WorkerPlugin](https://javadoc.io/doc/io.temporal/temporal-sdk/latest/io/temporal/worker/WorkerPlugin.html) | |
| :workflow-cache-size                           | To avoid constant replay of code the workflow objects are cached on a worker. This cache is shared by all workers created by the Factory. | int | 600 |
| :using-virtual-workflow-threads                | Use Virtual Threads for all workflow threads across all workers created by this factory. This option is only supported for JDK >= 21. If set then :max-workflow-thread-count is ignored. | boolean | false       |
| :logger-tag-prefix                             | Prefix for the structured-logging tags (MDC keys) the SDK sets in worker context (since Temporal Java SDK 1.41). | String | |
| :shutdown-check-interval                       | Polling interval used during graceful shutdown to check whether all tasks have drained. **Test-only** — Temporal discourages changing this in production; it is useful for speeding up worker shutdown in unit tests. | [Duration](https://docs.oracle.com/javase/8/docs/api//java/time/Duration.html) | 50ms |
"

  {:enable-logging-in-replay             #(.setEnableLoggingInReplay ^WorkerFactoryOptions$Builder %1 %2)
   :max-workflow-thread-count            #(.setMaxWorkflowThreadCount ^WorkerFactoryOptions$Builder %1 %2)
   :worker-interceptors                  #(.setWorkerInterceptors ^WorkerFactoryOptions$Builder %1 (into-array WorkerInterceptor %2))
   :plugins                              #(.setPlugins ^WorkerFactoryOptions$Builder %1 (into-array WorkerPlugin %2))
   :workflow-cache-size                  #(.setWorkflowCacheSize ^WorkerFactoryOptions$Builder %1 %2)
   :using-virtual-workflow-threads       #(.setUsingVirtualWorkflowThreads ^WorkerFactoryOptions$Builder %1 %2)
   :shutdown-check-interval              #(.setShutdownCheckInterval ^WorkerFactoryOptions$Builder %1 %2)
   :logger-tag-prefix                    #(.setLoggerTagPrefix ^WorkerFactoryOptions$Builder %1 %2)})

(defn ^:no-doc worker-factory-options->
  ^WorkerFactoryOptions [params]
  (u/build (WorkerFactoryOptions/newBuilder (WorkerFactoryOptions/getDefaultInstance)) worker-factory-options params))

(defn ^:no-doc poller-behavior->
  "Converts a poller behavior keyword or map to a PollerBehavior instance.
   - :autoscaling - Creates a PollerBehaviorAutoscaling with default options
   - {:type :autoscaling} - Same as :autoscaling
   - {:type :autoscaling :min-pollers n :max-pollers m} - Autoscaling with custom bounds"
  ^PollerBehavior [behavior]
  (cond
    (= behavior :autoscaling)
    (PollerBehaviorAutoscaling.)

    (map? behavior)
    (let [{:keys [type min-pollers max-pollers]} behavior]
      (case type
        ;; PollerBehaviorAutoscaling is immutable (no setters) - min/max/initial pollers are only
        ;; configurable via its 3-arg constructor. A `nil` component defaults to the SDK's own
        ;; built-in default (1/100/5 respectively; see PollerBehaviorAutoscaling's no-arg ctor).
        :autoscaling
        (PollerBehaviorAutoscaling. (some-> min-pollers int) (some-> max-pollers int) nil)
        (throw (IllegalArgumentException. (str "Unknown poller behavior type: " type)))))

    :else
    (throw (IllegalArgumentException. (str "Invalid poller behavior: " behavior)))))

(def worker-options
  "
Options for configuring workers (See [[start]])

| Value                                           | Mandatory | Description                                                                                                                                                                                                                                       | Type                                                                           | Default                                                     |
|-------------------------------------------------|-----------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------|-------------------------------------------------------------|
| :task-queue                                     | y         | The name of the task-queue for this worker instance to listen on.                                                                                                                                                                                 | String / keyword                                                               |                                                             |
| :ctx                                            |           | An opaque handle that is passed back as the first argument of [[temporal.workflow/defworkflow]] and [[temporal.activity/defactivity]], useful for passing state such as database or network connections.                                          | <any>                                                                          | nil                                                         |
| :dispatch                                       |           | An optional map explicitly setting the dispatch table                                                                                                                                                                                             | See below                                                                      | All visible activities/workers are automatically registered |
| :hot-reload-activities?                         |           | When true, stores activity Vars in the dispatch table and dereferences them at execution time. Intended for development / REPL use.                                                                                                               | boolean                                                                        | false                                                       |
| :hot-reload-workflows?                          |           | When true, stores workflow Vars in the dispatch table and dereferences them at execution time. Development-only; changing workflow code can break Temporal replay determinism.                                                                     | boolean                                                                        | false                                                       |
| :default-deadlock-detection-timeout             |           | Time period in ms that will be used to detect workflow deadlock.                                                                                                                                                                                  | long                                                                           | 1000                                                        |
| :default-heartbeat-throttle-interval            |           | Default amount of time between sending each pending heartbeat.                                                                                                                                                                                    | [Duration](https://docs.oracle.com/javase/8/docs/api//java/time/Duration.html) | 30s                                                         |
| :local-activity-worker-only                     |           | Worker should only handle workflow tasks and local activities.                                                                                                                                                                                    | boolean                                                                        | false                                                       |
| :max-concurrent-activity-execution-size         |           | Maximum number of activities executed in parallel.                                                                                                                                                                                                | int                                                                            | 200                                                         |
| :max-concurrent-activity-execution-size         |           | Maximum number of activities executed in parallel.                                                                                                                                                                                                | int                                                                            | 200                                                         |
| :max-concurrent-activity-task-pollers           |           | Number of simultaneous poll requests on activity task queue. Consider incrementing if the worker is not throttled due to `MaxActivitiesPerSecond` or `MaxConcurrentActivityExecutionSize` options and still cannot keep up with the request rate. | int                                                                            | 5                                                           |
| :max-concurrent-local-activity-execution-size   |           | Maximum number of local activities executed in parallel.                                                                                                                                                                                          | int                                                                            | 200                                                         |
| :max-concurrent-nexus-execution-size            |           | Maximum number of simultaneously executed nexus tasks.                                                                                                                                                                                            | int                                                                            | 200                                                         |
| :max-concurrent-nexus-task-pollers              |           | Number of simultaneous poll requests on nexus tasks.                                                                                                                                                                                              | int                                                                            | 5                                                           |
| :max-concurrent-workflow-task-execution-size    |           | Maximum number of simultaneously executed workflow tasks.                                                                                                                                                                                         | int                                                                            | 200                                                         |
| :max-concurrent-workflow-task-pollers           |           | Number of simultaneous poll requests on workflow task queue.                                                                                                                                                                                      | int                                                                            | 5                                                           |
| :max-heartbeat-throttle-interval                |           | Maximum amount of time between sending each pending heartbeat.                                                                                                                                                                                    | [Duration](https://docs.oracle.com/javase/8/docs/api//java/time/Duration.html) | 60s                                                         |
| :max-taskqueue-activities-per-second            |           | Sets the rate limiting on number of activities per second.                                                                                                                                                                                        | double                                                                         | 0.0 (unlimited)                                             |
| :max-workers-activities-per-second              |           | Maximum number of activities started per second.                                                                                                                                                                                                  | double                                                                         | 0.0 (unlimited)                                             |
| :using-virtual-threads                          |           | Use virtual threads for all the task executors created by this worker.                                                                                                                                                                            | boolean                                                                        | false                                                       |
| :using-virtual-threads-on-activity-worker       |           | Use virtual threads for the activity task executors created by this worker.                                                                                                                                                                       | boolean                                                                        | false                                                       |
| :using-virtual-threads-on-local-activity-worker |           | Use virtual threads for the local activity task executors created by this worker.                                                                                                                                                                 | boolean                                                                        | false                                                       |
| :using-virtual-threads-on-nexus-worker          |           | Use Virtual Threads for the Nexus task executors created by this worker.                                                                                                                                                                          | boolean                                                                        | false                                                       |
| :using-virtual-threads-on-workflow-worker       |           | Use Virtual Threads for the Workflow task executors created by this worker.                                                                                                                                                                       | boolean                                                                        | false                                                       |
| :workflow-task-pollers-behavior                 |           | Configures poller scaling behavior for workflow tasks. Use :autoscaling for automatic scaling or a map with {:type :autoscaling :min-pollers n :max-pollers m}.                                                                                 | keyword / map                                                                  |                                                             |
| :activity-task-pollers-behavior                 |           | Configures poller scaling behavior for activity tasks. Use :autoscaling for automatic scaling or a map with {:type :autoscaling :min-pollers n :max-pollers m}.                                                                                 | keyword / map                                                                  |                                                             |
| :nexus-task-pollers-behavior                    |           | Configures poller scaling behavior for nexus tasks. Use :autoscaling for automatic scaling or a map with {:type :autoscaling :min-pollers n :max-pollers m}.                                                                                    | keyword / map                                                                  |                                                             |
| :allow-activity-heartbeat-during-shutdown       |           | When true, removes the restriction on activity heartbeats during graceful shutdown. **Trade-off:** enabling this makes `ActivityWorkerShutdownException` undetectable — activities can no longer distinguish normal heartbeat failure from worker shutdown. | boolean | false |
| :disable-eager-execution                        |           | Disables eager activity execution, where the server piggybacks an activity task directly onto a workflow task completion response instead of a separate poll. | boolean | false |
| :max-eager-activity-reservations-per-workflow-task |         | Maximum number of activity slots reserved for eager execution when completing a workflow task. Must be positive; use `:disable-eager-execution` to turn eager execution off entirely — setting this to `0` fails at worker start rather than at options-build time. (Temporal Java SDK 1.38+) | int | 3 |
| :disable-payload-error-limit                    |           | Since Temporal Java SDK 1.41, workers retryably fail a workflow or activity task whose payloads exceed the namespace's size limit instead of sending it to the server. Set to true to restore the previous behavior. | boolean | false |

#### dispatch-table

| Value        | Description                                                       |
| ------------ | ----------------------------------------------------------------- |
| :activities  | Vector of [[temporal.activity/defactivity]] symbols to register   |
| :workflows   | Vector of [[temporal.workflow/defworkflow]] symbols to register   |

```clojure
(defactivity my-activity ...)
(defworkflow my-workflow ...)

(let [worker-options {:dispatch {:activities [my-activity] :workflows [my-workflow]}}]
   ...)
```

"
  {:default-deadlock-detection-timeout               #(.setDefaultDeadlockDetectionTimeout ^WorkerOptions$Builder %1 %2)
   :default-heartbeat-throttle-interval              #(.setDefaultHeartbeatThrottleInterval ^WorkerOptions$Builder %1 %2)
   :local-activity-worker-only                       #(.setLocalActivityWorkerOnly ^WorkerOptions$Builder %1 %2)
   :max-concurrent-activity-execution-size           #(.setMaxConcurrentActivityExecutionSize ^WorkerOptions$Builder %1 %2)
   :max-concurrent-activity-task-pollers             #(.setMaxConcurrentActivityTaskPollers ^WorkerOptions$Builder %1 %2)
   :max-concurrent-local-activity-execution-size     #(.setMaxConcurrentLocalActivityExecutionSize ^WorkerOptions$Builder %1 %2)
   :max-concurrent-nexus-execution-size              #(.setMaxConcurrentNexusExecutionSize ^WorkerOptions$Builder %1 %2)
   :max-concurrent-nexus-task-pollers                #(.setMaxConcurrentNexusTaskPollers ^WorkerOptions$Builder %1 %2)
   :max-concurrent-workflow-task-execution-size      #(.setMaxConcurrentWorkflowTaskExecutionSize ^WorkerOptions$Builder %1 %2)
   :max-concurrent-workflow-task-pollers             #(.setMaxConcurrentWorkflowTaskPollers ^WorkerOptions$Builder %1 %2)
   :max-heartbeat-throttle-interval                  #(.setMaxHeartbeatThrottleInterval ^WorkerOptions$Builder %1 %2)
   :max-taskqueue-activities-per-second              #(.setMaxTaskQueueActivitiesPerSecond ^WorkerOptions$Builder %1 %2)
   :max-workers-activities-per-second                #(.setMaxWorkerActivitiesPerSecond ^WorkerOptions$Builder %1 %2)
   :using-virtual-threads                            #(.setUsingVirtualThreads ^WorkerOptions$Builder %1 %2)
   :using-virtual-threads-on-activity-worker         #(.setUsingVirtualThreadsOnActivityWorker ^WorkerOptions$Builder %1 %2)
   :using-virtual-threads-on-local-activity-worker   #(.setUsingVirtualThreadsOnLocalActivityWorker ^WorkerOptions$Builder %1 %2)
   :using-virtual-threads-on-nexus-worker            #(.setUsingVirtualThreadsOnNexusWorker ^WorkerOptions$Builder %1 %2)
   :using-virtual-threads-on-workflow-worker         #(.setUsingVirtualThreadsOnWorkflowWorker ^WorkerOptions$Builder %1 %2)
   :workflow-task-pollers-behavior                   #(.setWorkflowTaskPollersBehavior ^WorkerOptions$Builder %1 (poller-behavior-> %2))
   :activity-task-pollers-behavior                   #(.setActivityTaskPollersBehavior ^WorkerOptions$Builder %1 (poller-behavior-> %2))
   :nexus-task-pollers-behavior                      #(.setNexusTaskPollersBehavior ^WorkerOptions$Builder %1 (poller-behavior-> %2))
   :allow-activity-heartbeat-during-shutdown         #(.setAllowActivityHeartbeatDuringShutdown ^WorkerOptions$Builder %1 %2)
   :disable-eager-execution                          #(.setDisableEagerExecution ^WorkerOptions$Builder %1 %2)
   :max-eager-activity-reservations-per-workflow-task #(.setMaxEagerActivityReservationsPerWorkflowTask ^WorkerOptions$Builder %1 %2)
   :disable-payload-error-limit                      #(.setDisablePayloadErrorLimit ^WorkerOptions$Builder %1 %2)})

(defn ^:no-doc worker-options->
  ^WorkerOptions [params]
  (u/build (WorkerOptions/newBuilder (WorkerOptions/getDefaultInstance)) worker-options params))

(defn start
  "
Starts a worker processing loop.

Arguments:

- `client`:             WorkflowClient instance returned from [[temporal.client.core/create-client]]
- `options`:            Worker start options (See [[worker-options]])
- `factory-options`:    WorkerFactory options (See [[worker-factory-options]])

```clojure
(start {:task-queue ::my-queue :ctx {:some \"context\"}})
```
"
  ([client options] (start client options nil))
  ([client {:keys [task-queue] :as options} factory-options]
   (let [factory (WorkerFactory/newInstance client (worker-factory-options-> factory-options))
         worker  (.newWorker factory (u/namify task-queue) (worker-options-> options))]
     (init worker options)
     (.start factory)
     {:factory factory :worker worker})))

(defn stop
  "
Stops a running worker.

Arguments:

- `instance`: Result returned from original call to ([[start]])

```clojure
(let [instance (start {:task-queue ::my-queue})]
   ...
   (stop instance))
```
"
  [{:keys [^WorkerFactory factory] :as _instance}]
  (.shutdown factory))
