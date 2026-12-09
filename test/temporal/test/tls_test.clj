;; Copyright © Manetu, Inc.  All rights reserved

(ns temporal.test.tls-test
  (:require [clojure.test :refer [deftest testing is]]
            [clojure.java.io :as io]
            [temporal.tls :as tls])
  (:import [io.temporal.shaded.io.grpc.netty.shaded.io.netty.buffer UnpooledByteBufAllocator]
           [io.temporal.shaded.io.grpc.netty.shaded.io.netty.handler.ssl SslContext]))

;;-----------------------------------------------------------------------------
;; Tests
;;-----------------------------------------------------------------------------

(deftest positive-tests
  (testing "Verify that we can create a default SSL context"
    (let [ctx (tls/new-ssl-context {})]
      (is (some? ctx))))
  (testing "Verify that we can create an SSL context with only a CA"
    (let [ctx (tls/new-ssl-context {:ca-path (io/resource "ca.crt")})]
      (is (some? ctx))))
  (testing "Verify that we can create an SSL context with only mTLS cert"
    (let [ctx (tls/new-ssl-context {:cert-path (io/resource "tls.crt") :key-path (io/resource "tls.key")})]
      (is (some? ctx)))))

(deftest negative-tests
  (testing "Verify that we cannot create an SSL context with a bogus CA"
    (is (thrown? java.io.FileNotFoundException (tls/new-ssl-context {:ca-path "invalid"}))))
  (testing "Verify that we cannot create an SSL context with a bogus Cert"
    (is (thrown? java.lang.IllegalArgumentException (tls/new-ssl-context {:cert-path "invalid" :key-path "invalid"})))))

(deftest pqc-key-exchange-test
  ;; NOTE: temporal-shaded relocates netty, but its bundled tcnative (BoringSSL) natives keep the unrelocated
  ;; filenames, so they cannot load and TLS goes through the JDK provider.  Hybrid post-quantum key exchange is
  ;; therefore a property of the JDK's JSSE (X25519MLKEM768 is a default named group as of JDK 27), not of gRPC's BoringSSL.
  (testing "Verify the client SSL engine offers hybrid post-quantum key exchange when the JDK supports it (JDK 27+)"
    (when (>= (.feature (Runtime/version)) 27)
      (let [^SslContext ctx (tls/new-ssl-context {})
            engine (.newEngine ctx UnpooledByteBufAllocator/DEFAULT)
            groups (set (.getNamedGroups (.getSSLParameters engine)))]
        (is (contains? groups "X25519MLKEM768"))))))
