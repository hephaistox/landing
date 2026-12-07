(ns landing.vigie-test
  (:require
   [clojure.string    :as str]
   [clojure.test      :refer [deftest is testing]]
   [landing.clock     :as clock]
   [landing.config]
   [landing.handler   :as handler]
   [landing.mail      :as mail]
   [landing.stats     :as stats]
   [landing.vigie     :as sut]
   [ring.mock.request :as mock]))

(deftest one-mail-when-it-falls-silent-one-when-it-is-back-test
  (let [events (->> [false true true true false false]
                    (reductions (fn [[st _] silent?] (sut/step st silent?)) [{:alerted false} nil])
                    rest
                    (map second))]
    (is (= [nil :down nil nil :up nil] events))))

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

(defn- beat
  [ip headers body]
  ((handler/handler)
   (-> (mock/request :post "/vigie" body)
       (assoc :remote-addr ip)
       (as-> r (reduce-kv mock/header r headers)))))

(deftest the-heartbeat-is-kept-with-the-token-only-test
  (with-token
   #(with-redefs [clock/now-ms (constantly 1000000)]
      (reset! sut/last-beat {:at nil
                             :body nil})
      (is (= 404 (:status (beat "10.77.2.1" {"x-vigie-token" "wrong"} "ok 1")))
          "a wrong token: unknown address")
      (is (nil? (:at @sut/last-beat)))
      (is (= 204
             (:status (beat "10.77.2.1" {"x-vigie-token" "t0ken"} "ok 1000\n30/30 \tsondes ok"))))
      (is (= {:at 1000000
              :body "ok 1000 30/30 sondes ok"}
             @sut/last-beat)
          "kept on one line"))))

(deftest silence-past-the-delay-alerts-once-test
  (let [sent (atom [])
        minute 60000]
    (with-redefs [mail/send! (fn [subject body] (swap! sent conj [subject body]))
                  landing.config/env-string (fn [_ default] default)]
      (reset! sut/state {:alerted false})
      (reset! sut/last-beat {:at 0
                             :body "ok 0 30/30"})
      (sut/check! (* 5 minute))
      (is (empty? @sent) "5 minutes: still within the delay")
      (sut/check! (inc (* 5 minute)))
      (sut/check! (* 9 minute))
      (is (= 1 (count @sent)) "one mail, not one a minute")
      (is (str/includes? (second (first @sent)) "« ok 0 30/30 »") "the last heartbeat is quoted")
      (reset! sut/last-beat {:at (* 10 minute)
                             :body "ok 600"})
      (sut/check! (* 10 minute))
      (is (= 2 (count @sent)))
      (is (str/starts-with? (ffirst (rest @sent)) "La vigie donne de nouveau")))))
