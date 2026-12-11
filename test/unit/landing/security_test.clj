(ns landing.security-test
  (:require
   [clojure.test      :refer [deftest is]]
   [landing.endpoints.contact]
   [landing.handler   :as handler]
   [landing.mail      :as mail]
   [landing.security  :as sut]
   [ring.mock.request :as mock]))

;; the hash, the threshold and the alert's text are tested with `auto-web.ops.security-events`

(deftest thresholds-are-landings-test
  (is (= 20 (get-in sut/thresholds [:honeypot :max])))
  (is (= {:max 2
          :window-ms 600000}
         (:honeypot (sut/tuned sut/default-thresholds
                               {:honeypot {:max 2}
                                :unknown {:max 1}})))
      "REQ-TST-006 a setting changes one value of one kind")
  (is (not (contains? (sut/tuned sut/default-thresholds {:unknown {:max 1}}) :unknown)))
  (is (re-matches #"[0-9a-f]{12}" (sut/source-hash "203.0.113.7")) "never in clear"))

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
