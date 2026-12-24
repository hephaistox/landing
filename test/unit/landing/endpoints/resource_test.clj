(ns landing.endpoints.resource-test
  (:require
   [clojure.string             :as str]
   [clojure.test               :refer [deftest is testing]]
   [env]
   [landing.endpoints.resource :as sut]
   [reitit.ring                :as rring]
   [ring.mock.request          :as mock]))

(def ^:private static-assets
  ["/css/custom.css"
   "/js/menu.js"
   "/fontawesome/css/brands.css"
   "/font/Roboto.woff2"
   "/images/foo.png"
   "/favicon.ico"])

(defn- fingerprinted [uri] (str/replace uri #"\.([a-z0-9]+)$" ".34f0a84f.$1"))

(deftest cache-control-test
  (testing "In :prod, a fingerprinted asset gets a long, immutable cache"
    (with-redefs [env/env :prod]
      (doseq [uri (map fingerprinted static-assets)]
        (is (= "public, max-age=31536000, immutable" (#'sut/cache-control uri)) uri))))
  (testing "An asset under a stable name revalidates: it may change at the next deploy"
    (doseq [e [:prod :dev]
            uri static-assets]
      (with-redefs [env/env e] (is (= "no-cache" (#'sut/cache-control uri)) (str e " " uri)))))
  (testing "In :dev, nothing is immutable: nothing is fingerprinted"
    (with-redefs [env/env :dev]
      (doseq [uri (map fingerprinted static-assets)]
        (is (= "no-cache" (#'sut/cache-control uri)) uri))))
  (testing "HTML must revalidate every time, in any env"
    (doseq [e [:prod :dev]]
      (with-redefs [env/env e] (is (= "no-cache" (#'sut/cache-control "/fr/index.html"))))))
  (testing "Any other file under a stable name revalidates too (socle:REQ-DEP-001)"
    (doseq [uri ["/robots.txt" "/manifest.json" "/cv_caumond.pdf" nil]]
      (is (= "no-cache" (#'sut/cache-control uri)) (str uri)))))

(def ^:private byte-array-class (Class/forName "[B"))

(deftest resource-handler-test
  (let [h (rring/ring-handler (rring/router [] {}) sut/resource-handler)]
    (testing "A simple resource query"
      (let [resp (h {:request-method :get
                     :uri "/css/custom.css"})]
        (is (= 200 (:status resp)))
        (is (= "text/css" (get-in resp [:headers "Content-Type"])))))
    (testing "Bodies are realized to byte arrays for in-memory caching"
      (let [resp (h {:request-method :get
                     :uri "/css/print.css"})]
        (is (instance? byte-array-class (:body resp)))))
    (testing "Gzippable types are pre-compressed when the client asks for gzip"
      (let [resp (h (-> (mock/request :get "/css/custom.css")
                        (mock/header "accept-encoding" "gzip")))]
        (is (= "gzip" (get-in resp [:headers "Content-Encoding"])))
        (is (= "Accept-Encoding" (get-in resp [:headers "Vary"])))))
    (testing "Already-compressed binaries (PDF) are not gzipped"
      (let [resp (h (-> (mock/request :get "/cv_caumond.pdf")
                        (mock/header "accept-encoding" "gzip")))]
        (is (nil? (get-in resp [:headers "Content-Encoding"])))))))

(defn- css-response
  []
  ((rring/ring-handler (rring/router [] {}) sut/resource-handler)
   {:request-method :get
    :uri "/css/custom.css"}))

(deftest response-headers-test
  (testing "CSS under its stable name is served no-cache, in :prod as in :dev"
    (doseq [e [:prod :dev]]
      (with-redefs [env/env e]
        (is (= "no-cache" (get-in (css-response) [:headers "Cache-Control"]))))))
  (testing "CORS is permissive on static assets"
    (is (= "*" (get-in (css-response) [:headers "Access-Control-Allow-Origin"])))))


