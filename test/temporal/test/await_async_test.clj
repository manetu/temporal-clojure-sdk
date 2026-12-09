;; Copyright © Manetu, Inc.  All rights reserved

(ns temporal.test.await-async-test
  (:require [clojure.test :refer [deftest testing is use-fixtures]]
            [promesa.core :as p]
            [temporal.client.core :as c]
            [temporal.workflow :refer [defworkflow] :as w]
            [temporal.test.utils :as t])
  (:import [java.time Duration]))

(use-fixtures :once t/wrap-service)

(defworkflow await-async-workflow
  [_]
  (let [state (atom false)]
    (-> (w/new-timer (Duration/ofMillis 100))
        (p/then (fn [_] (reset! state true))))
    @(w/await-async (fn [] @state))
    :ok))

(defworkflow await-async-timeout-workflow
  [_]
  {:timed-out  @(w/await-async (Duration/ofMillis 100) (fn [] false))
   :satisfied  @(w/await-async (Duration/ofSeconds 10) (fn [] true))})

(defworkflow sleep-await-options-workflow
  [_]
  (w/sleep (Duration/ofMillis 100) {:summary "nap"})
  {:await-timeout (w/await (Duration/ofMillis 100) {:summary "waiting"} (fn [] false))})

(defn- run [wf]
  (let [h (c/create-workflow (t/get-client) wf {:task-queue t/task-queue})]
    (c/start h nil)
    @(c/get-result h)))

(deftest await-async-test
  (testing "await-async resolves once the condition becomes true"
    (is (= :ok (run await-async-workflow)))))

(deftest await-async-timed-test
  (testing "timed await-async resolves to false on timeout and true when satisfied"
    (is (= {:timed-out false :satisfied true} (run await-async-timeout-workflow)))))

(deftest sleep-await-options-test
  (testing "sleep and timed await accept timer options"
    (is (= {:await-timeout false} (run sleep-await-options-workflow)))))
