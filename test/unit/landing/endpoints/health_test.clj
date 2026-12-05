(ns landing.endpoints.health-test
  (:require
   [clojure.test             :refer [deftest is]]
   [landing.endpoints.health :as sut]
   [landing.handler          :as handler]
   [ring.mock.request        :as mock]))

(deftest report-test
  (is (= 200
         (:status (sut/report {:database :ok
                               :smtp :ok}))))
  (is (= 200
         (:status (sut/report {:database :ok
                               :smtp :not-configured})))
      "a service the environment does not have (the la app's mail) is not a failure")
  (is (= 503
         (:status (sut/report {:database :failed
                               :smtp :ok})))))

(deftest health-route-test
  (with-redefs [sut/database (constantly :ok)
                sut/smtp (constantly :not-configured)]
    (let [r ((handler/handler) (assoc (mock/request :get "/health") :remote-addr "10.4.0.1"))]
      (is (= 200 (:status r)))
      (is (= "{\"database\":\"ok\",\"smtp\":\"not configured\"}" (:body r))
          "states only: no host, no error")
      (is (= "no-store" (get-in r [:headers "Cache-Control"])))))
  (with-redefs [sut/database (constantly :failed)
                sut/smtp (constantly :ok)]
    (is (= 503
           (:status ((handler/handler)
                     (assoc (mock/request :get "/health") :remote-addr "10.4.0.2")))))))
