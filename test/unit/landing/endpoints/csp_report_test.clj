(ns landing.endpoints.csp-report-test
  "How a report is read is tested with `auto-core.web.ops.csp-report`; here, that landing routes the reports
  to it and counts their violations as security events."
  (:require
   [clojure.test      :refer [deftest is testing]]
   [landing.handler   :as handler]
   [landing.security  :as security]
   [ring.mock.request :as mock]))

(defn- post
  [content-type body]
  ((handler/handler)
   (-> (mock/request :post "/csp-report")
       (mock/header "content-type" content-type)
       (assoc :remote-addr (str "10.1.0." (rand-int 250)))
       (mock/body body))))

(defn- violations [] (security/event-count :csp-violation))

(deftest csp-reports-are-counted-test
  (testing "the report-uri format"
    (let [before (violations)]
      (is
       (=
        204
        (:status
         (post
          "application/csp-report"
          "{\"csp-report\":{\"document-uri\":\"https://hephaistox.fr/fr/index.html\",\"effective-directive\":\"script-src-elem\",\"blocked-uri\":\"inline\"}}"))))
      (is (= (inc before) (violations)))))
  (testing "the Reporting API format"
    (let [before (violations)]
      (is
       (=
        204
        (:status
         (post
          "application/reports+json"
          "[{\"type\":\"csp-violation\",\"body\":{\"effectiveDirective\":\"img-src\",\"blockedURL\":\"https://x.example/a.png\",\"documentURL\":\"https://hephaistox.fr/\"}}]"))))
      (is (= (inc before) (violations)))))
  (testing "anything else is refused and not counted"
    (let [before (violations)]
      (is (= 400 (:status (post "application/json" "{\"hello\":1}"))))
      (is (= 400 (:status (post "application/json" "not json"))))
      (is (= 400
             (:status (post "application/csp-report"
                            "{\"csp-report\":{\"effective-directive\":\"img-src\",\"extra\":1}}")))
          "a field the formats do not have (socle:REQ-SEC-004)")
      (is (= before (violations))))))
