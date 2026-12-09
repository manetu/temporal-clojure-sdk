;; Copyright © Manetu, Inc.  All rights reserved

(ns temporal.test.dev-server-test
  (:require [clojure.java.shell :as sh]
            [clojure.string :as str]
            [clojure.test :refer [deftest testing is]]
            [taoensso.timbre :as log]
            [temporal.client.core :as c]
            [temporal.testing.env :as e]
            [temporal.workflow :refer [defworkflow]])
  (:import [java.time Duration]))

(defworkflow dev-server-workflow
  [_]
  :ok)

(defn- cli-path []
  (let [{:keys [exit out]} (try (sh/sh "which" "temporal") (catch Exception _ {:exit 1}))]
    (when (zero? exit) (str/trim out))))

(deftest dev-server-options-test
  (testing "dev server options map onto TemporalDevServerOptions"
    (let [opts (e/dev-server-options-> {:existing-path "/x/temporal" :port 7233 :log-level "error"})]
      (is (some? opts)))))

(deftest start-local-test
  (if-let [path (cli-path)]
    (testing "start-local runs a workflow against a real dev server"
      (let [env (e/start-local {} {:existing-path path :startup-timeout (Duration/ofSeconds 60)})]
        (try
          (e/start env {:task-queue ::dev})
          (let [h (c/create-workflow (e/get-client env) dev-server-workflow {:task-queue ::dev})]
            (c/start h nil)
            (is (= :ok @(c/get-result h))))
          (finally
            (e/synchronized-stop env)))))
    (log/warn "temporal CLI not found; skipping start-local-test")))
