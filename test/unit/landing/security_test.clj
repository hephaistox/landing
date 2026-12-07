(ns landing.security-test
  (:require
   [clojure.test      :refer [deftest is testing]]
   [landing.endpoints.contact]
   [landing.handler   :as handler]
   [landing.mail      :as mail]
   [landing.security  :as sut]
   [ring.mock.request :as mock]))

(deftest the-source-is-never-logged-in-clear-test
  (let [h (sut/source-hash "203.0.113.7")]
    (is (re-matches #"[0-9a-f]{12}" h))
    (is (= h (sut/source-hash "203.0.113.7")) "the same source, the same hash, within a run")
    (is (not= h (sut/source-hash "203.0.113.8")))))

(deftest alert-past-the-threshold-once-an-hour-test
  (let [max-h (get-in sut/thresholds [:honeypot :max])
        st (reduce #(sut/record %1 :honeypot %2) {} (range max-h))]
    (is (not (sut/alert? st :honeypot max-h)) "at the threshold, no alert")
    (let [st (sut/record st :honeypot max-h)]
      (is (sut/alert? st :honeypot max-h) "past it, an alert")
      (is (not (sut/alert? (assoc-in st [:alerted :honeypot] max-h) :honeypot (+ max-h 1000)))
          "not twice within the hour"))
    (testing "events older than the window no longer count"
      (let [window (get-in sut/thresholds [:honeypot :window-ms])
            st (sut/record st :honeypot (+ window max-h 10))]
        (is (= 1 (count (get-in st [:events :honeypot]))))))))

(deftest the-alert-says-the-rule-and-the-concentration-test
  (let [events (concat (repeat 180
                               {:source "aaa"
                                :detail "minute"})
                       (repeat 15
                               {:source "bbb"
                                :detail "ping"})
                       (for [i (range 6)]
                         {:source (str "s" i)
                          :detail "health-global (global)"}))
        text (sut/message :rate-limit events)]
    (is (re-find #"^201 événements de sécurité « rate-limit » en 10 minutes \(seuil : 200\)" text))
    (is (re-find #"minute : 180" text))
    (is (re-find #"ping : 15" text))
    (is (re-find #"health-global \(global\) : 6" text))
    (is (re-find #"180 des 201 d'une même source ; les 21 autres réparties sur 7 source\(s\)" text))
    (is (not (re-find #"aaa|bbb|s0" text)) "no source named, not even by its hash"))
  (is (re-find #"toutes d'une même source" (sut/message :honeypot [{:source "x"} {:source "x"}]))))

(defn- event-counted?
  [kind f]
  (let [before (sut/event-count kind)]
    (f)
    (< before (sut/event-count kind))))

(deftest refusals-are-security-events-test
  (with-redefs [mail/send! (fn [_ _])
                landing.endpoints.contact/send-email (fn [& _])]
    (let [h (handler/handler)
          post (fn [m]
                 (h (-> (mock/request :post "/contact")
                        (mock/header "content-type" "application/x-www-form-urlencoded")
                        (assoc :remote-addr (str "10.9.0." (rand-int 250)))
                        (mock/body m))))
          valid {:company "A"
                 :firstname "J"
                 :name "D"
                 :mail "j@d.fr"
                 :phone "0601020304"
                 :check_field ""}]
      (is (event-counted? :oversized-request
                          #(h (-> (assoc (mock/request :get "/ping")
                                         :remote-addr
                                         (str "10.5." (rand-int 250) "." (rand-int 250)))
                                  (mock/header "x-big" (apply str (repeat (* 17 1024) "a")))))))
      (is (event-counted? :cross-site-write
                          #(h (-> (mock/request :post "/contact")
                                  (mock/header "sec-fetch-site" "cross-site")))))
      (is (event-counted? :invalid-input #(post (assoc valid :mail "x"))))
      (is (event-counted? :honeypot #(post (assoc valid :check_field "bot"))))
      (is (event-counted? :rate-limit
                          ;; /ping allows 3 in 7 s per address: the 4th is refused
                          #(let [ip (str "10.8." (rand-int 250) "." (rand-int 250))]
                             (dotimes [_ 4]
                               (h (assoc (mock/request :get "/ping") :remote-addr ip)))))))))
