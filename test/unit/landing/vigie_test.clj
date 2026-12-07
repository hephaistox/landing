(ns landing.vigie-test
  (:require
   [clojure.test      :refer [deftest is testing]]
   [landing.config]
   [landing.handler   :as handler]
   [landing.stats     :as stats]
   [landing.vigie     :as sut]
   [ring.mock.request :as mock]))

(deftest fresh-test
  (is (sut/fresh? "ok 1000\n" 1100))
  (is (not (sut/fresh? "ok 1000" (+ 1000 sut/stale-s 1))) "the vigie stopped writing")
  (is (not (sut/fresh? "<html>Apache</html>" 1100)) "not the heartbeat")
  (is (not (sut/fresh? nil 1100))))

(deftest one-mail-when-it-stops-one-when-it-is-back-test
  (let [events (->> [false false false false true true]
                    (reductions (fn [[st _] ok?] (sut/step st ok?))
                                [{:failures 0
                                  :alerted false}
                                 nil])
                    rest
                    (map second))]
    (is (= [nil nil :down nil :up nil] events)))
  (testing "two misses, then back: no mail"
    (is (= [nil nil nil]
           (->> [false false true]
                (reductions (fn [[st _] ok?] (sut/step st ok?))
                            [{:failures 0
                              :alerted false}
                             nil])
                rest
                (map second))))))

(defn- with-token
  [f]
  (with-redefs [landing.config/env-string (fn [var default]
                                            (if (= "LANDING_VIGIE_TOKEN" var) "t0ken" default))]
    (f)))

(deftest the-token-alone-says-it-is-the-vigie-test
  (with-token #(do (is (sut/vigie-request? {:headers {"x-vigie-token" "t0ken"}}))
                   (is (not (sut/vigie-request? {:headers {"x-vigie-token" "wrong"}})))
                   (is (not (sut/vigie-request? {:headers {"user-agent"
                                                           "hephaistox-vigie/1 (monitor)"}}))
                       "a User-Agent is copied by anyone")))
  (is (not (sut/vigie-request? {:headers {"x-vigie-token" "t0ken"}})) "no token set, no vigie"))

(defn- health-from
  [ip headers]
  ((handler/handler)
   (reduce-kv mock/header (assoc (mock/request :get "/health") :remote-addr ip) headers)))

(deftest the-vigie-has-its-own-limits-test
  (with-token
   #(let [ip "10.77.1.1"
          statuses (map :status (repeatedly 20 (fn [] (health-from ip {"x-vigie-token" "t0ken"}))))]
      (is (not-any? #{429} statuses)
          "20 calls a minute to /health: above any address, within the vigie's")
      (reset! stats/counts {})
      (health-from ip
                   {"x-vigie-token" "t0ken"
                    "user-agent" "hephaistox-vigie/1 (monitor)"})
      (is (some (fn [[[_ kind _] _]] (= "vigie" kind)) @stats/counts) "counted as the vigie")
      (is (not-any? (fn [[[_ kind _] _]] (= "bot" kind)) @stats/counts) "not as a robot")))
  (testing "the same calls without the token meet the address's limit"
    (let [statuses
          (map :status (repeatedly 10 (fn [] (health-from "10.77.1.2" {"x-vigie-token" "t0ken"}))))]
      (is (some #{429} statuses)))))
