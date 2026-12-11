(ns landing.endpoints.csp-report-test
  (:require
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
  ;; REQ-JRN-004: nothing a report carries is logged as it came
  (let [[r] (sut/reports
             (str "{\"csp-report\":{\"effective-directive\":\"img-src https://x.example\","
                  "\"blocked-uri\":\"https://Evil.example/path?token=secret\\nFAKE LOG LINE\","
                  "\"document-uri\":\"https://hephaistox.fr/fr/index.html?token=secret#x\"}}"))]
    (is (= {:directive "img-src"
            :blocked "https://evil.example"
            :page "/fr/index.html"}
           r)
        "the directive's name, the site blocked, the page's path: no parameter, no free text"))
  (is (= "inline" (sut/blocked-site "inline")))
  (is (= "data" (sut/blocked-site "data:image/png;base64,AAAA")))
  (is (nil? (sut/page-path (apply str "/" (repeat 500 "a")))))
  (is (nil? (sut/page-path "/fr/<script>"))))

(deftest reports-follow-a-closed-schema-test
  ;; REQ-SEC-004
  (testing "a field the formats do not have refuses the report"
    (is (nil? (sut/reports "{\"csp-report\":{\"effective-directive\":\"img-src\",\"extra\":1}}")))
    (is (nil? (sut/reports "{\"csp-report\":{\"effective-directive\":\"img-src\"},\"extra\":1}")))
    (is
     (nil?
      (sut/reports
       "[{\"type\":\"csp-violation\",\"extra\":1,\"body\":{\"effectiveDirective\":\"img-src\"}}]"))))
  (testing "a field of another type too"
    (is (nil? (sut/reports "{\"csp-report\":\"x\"}")))
    (is (nil? (sut/reports "{\"csp-report\":{\"effective-directive\":1}}")))
    (is (nil? (sut/reports "{\"csp-report\":{\"line-number\":\"12\"}}"))))
  (testing "a report that names no directive is not one"
    (is (nil? (sut/reports "{\"csp-report\":{}}")))
    (is (= 400 (:status (post "application/csp-report" "{\"csp-report\":{}}")))))
  (testing "what a browser really sends is read"
    (is
     (=
      [{:directive "script-src-elem"
        :blocked "inline"
        :page "/fr/index.html"}]
      (sut/reports
       (str
        "{\"csp-report\":{\"document-uri\":\"https://hephaistox.fr/fr/index.html\",\"referrer\":\"\","
        "\"violated-directive\":\"script-src-elem\",\"effective-directive\":\"script-src-elem\","
        "\"original-policy\":\"default-src 'self'\",\"disposition\":\"enforce\","
        "\"blocked-uri\":\"inline\",\"line-number\":12,\"column-number\":3,"
        "\"source-file\":\"https://hephaistox.fr/fr/index.html\",\"status-code\":200,"
        "\"script-sample\":\"\"}}"))))))
