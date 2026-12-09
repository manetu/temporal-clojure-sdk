(defproject io.github.manetu/temporal-sdk "2.5.0-SNAPSHOT"
  :description "A Temporal SDK for Clojure"
  :url "https://github.com/manetu/temporal-clojure-sdk"
  :license {:name "Apache License 2.0"
            :url "https://www.apache.org/licenses/LICENSE-2.0"
            :year 2023
            :key "apache-2.0"}
  :plugins [[dev.weavejester/lein-cljfmt "0.15.6"]
            [lein-kibit "0.1.8"]
            [lein-bikeshed "0.5.2"]
            [lein-cloverage "1.2.4"]
            [jonase/eastwood "1.3.0"]
            [lein-codox "0.10.8"]]
  :dependencies [[org.clojure/clojure "1.12.6"]
                 [org.clojure/core.async "1.9.865"]
                 [org.clojure/tools.analyzer.jvm "1.3.4"]
                 [io.temporal/temporal-shaded "1.42.0"]
                 [com.jayway.jsonpath/json-path "3.0.0"]
                 [com.taoensso/encore "3.172.1"]
                 [com.taoensso/timbre "6.8.0"]
                 [com.taoensso/nippy "3.9.0"]
                 [funcool/promesa "12.0.1"]
                 [metosin/jsonista "1.0.1"]
                 [medley "1.4.0"]
                 [org.clj-commons/slingshot "0.13.0"]]
  :repl-options {:init-ns user}
  :java-source-paths ["src" "resources"]
  :javac-options ["-target" "11" "-source" "11"]
  :global-vars {*warn-on-reflection* true}

  :eastwood {:add-linters [:unused-namespaces]}
  :codox {:metadata {:doc/format :markdown}}

  :profiles {:dev {:dependencies   [[org.clojure/tools.namespace "1.5.1"]
                                    [criterium "0.4.6"]
                                    [eftest "0.6.0"]
                                    [mockery "0.1.4"]
                                    [io.temporal/temporal-opentracing "1.42.0"]
                                    [io.opentracing/opentracing-mock "0.33.0"]
                                    [same/ish "0.1.7"]
                                    [org.apache.commons/commons-compress "1.28.0"]]
                   :resource-paths ["test/temporal/test/resources"]}}
  :cloverage {:runner :eftest
              :runner-opts {:multithread? false
                            :fail-fast? true}
              :fail-threshold 90
              :ns-exclude-regex [#"temporal.client.worker"]})
