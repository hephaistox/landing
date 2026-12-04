(ns landing.endpoints.csp-report-test
  (:require
   [clojure.string               :as str]
   [clojure.test                 :refer [deftest is testing]]
   [landing.endpoints.csp-report :as sut]
   [landing.handler              :as handler]
   [ring.mock.request            :as mock]))

(defn- post
  [content-type body]
  ((handler/handler)
   (-> (mock/request :post "/csp-report")
       (mock/header "content-type" content-type)
       (assoc :remote-addr (str "10.1.0." (rand-int 250)))
       (mock/body body))))

(deftest csp-reports-are-counted-test
  (testing "the report-uri format"
    (let [before @sut/violations]
      (is
       (=
        204
        (:status
         (post
          "application/csp-report"
          "{\"csp-report\":{\"document-uri\":\"https://hephaistox.fr/fr/index.html\",\"effective-directive\":\"script-src-elem\",\"blocked-uri\":\"inline\"}}"))))
      (is (= (inc before) @sut/violations))))
  (testing "the Reporting API format"
    (let [before @sut/violations]
      (is
       (=
        204
        (:status
         (post
          "application/reports+json"
          "[{\"type\":\"csp-violation\",\"body\":{\"effectiveDirective\":\"img-src\",\"blockedURL\":\"https://x.example/a.png\",\"documentURL\":\"https://hephaistox.fr/\"}}]"))))
      (is (= (inc before) @sut/violations))))
  (testing "anything else is refused and not counted"
    (let [before @sut/violations]
      (is (= 400 (:status (post "application/json" "{\"hello\":1}"))))
      (is (= 400 (:status (post "application/json" "not json"))))
      (is (= before @sut/violations)))))

(deftest a-report-cannot-write-into-the-log-test
  (let [[r] (sut/reports
             (str "{\"csp-report\":{\"blocked-uri\":\"x\\nFAKE LOG LINE\",\"document-uri\":\""
                  (apply str (repeat 500 "a"))
                  "\"}}"))]
    (is (not (str/includes? (:blocked r) "\n")))
    (is (<= (count (:page r)) 200))))
