(ns landing.security-test
  (:require
   [clojure.test      :refer [deftest is]]
   [landing.clock]
   [landing.endpoints.contact]
   [landing.handler   :as handler]
   [landing.mail      :as mail]
   [landing.security  :as sut]
   [landing.stats     :as stats]
   [landing.web-server]
   [ring.mock.request :as mock]))

;; the hash, the threshold and the alert's text are tested with `auto-core.web.ops.security-events`

(deftest thresholds-are-landings-test
  (is (= 20 (get-in sut/thresholds [:honeypot :max])))
  (is (= {:max 2
          :window-ms 600000}
         (:honeypot (sut/tuned sut/default-thresholds
                               {:honeypot {:max 2}
                                :unknown {:max 1}})))
      "socle:REQ-TST-006 a setting changes one value of one kind")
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
      (is (event-counted? :plain-http-write
                          #(h (-> (mock/request :post "/contact")
                                  (mock/header "x-forwarded-proto" "http")))))
      (is (event-counted? :invalid-input
                          #(h (-> (mock/request :post "/csp-report")
                                  (assoc :remote-addr (str "10.9.1." (rand-int 250)))
                                  (mock/body "{\"hello\":1}")))))
      (is (event-counted? :invalid-input
                          #(h (-> (mock/request :post "/js-error")
                                  (assoc :remote-addr (str "10.9.2." (rand-int 250)))
                                  (mock/body
                                   "{\"page\":\"/fr/index.html\",\"message\":\"x\",\"more\":1}")))))
      (is (event-counted? :honeypot #(post (assoc valid :check_field "bot"))))
      (is (event-counted? :rate-limit
                          ;; /ping allows 3 in 7 s per address: the 4th is refused
                          #(let [ip (str "10.8." (rand-int 250) "." (rand-int 250))]
                             (dotimes [_ 4]
                               (h (assoc (mock/request :get "/ping") :remote-addr ip)))))))))

(deftest a-request-the-server-refused-for-its-size-is-an-event-test
  (is (event-counted? :oversized-request
                      #(landing.web-server/server-event! "httpkit.server.status.413")))
  (is (event-counted? :oversized-request
                      #(landing.web-server/server-event! "httpkit.server.status.414")))
  (is (not (event-counted? :oversized-request
                           #(landing.web-server/server-event! "httpkit.server.status.404")))))

(deftest events-are-counted-for-the-reserved-view-test
  ;; socle:REQ-JRN-012
  (let [day (stats/day (landing.clock/now-ms))
        before (get @stats/counts [day "security" "honeypot"] 0)
        before-entry (get @stats/counts [day "security-entry" "/contact — honeypot"] 0)]
    (sut/event! :honeypot
                {:request-method :post
                 :uri "/contact"})
    (is (= (inc before) (get @stats/counts [day "security" "honeypot"])))
    (is (= (inc before-entry) (get @stats/counts [day "security-entry" "/contact — honeypot"]))
        "and by entry point")))

(deftest an-event-logs-nothing-a-request-carries-test
  ;; socle:REQ-JRN-004: the Origin of a cross-site write is not written
  (let [details (atom [])]
    (with-redefs [sut/event! (fn [kind & args]
                               (when (= :cross-site-write kind)
                                 (swap! details conj (vec (rest args)))))]
      ((handler/handler)
       (-> (mock/request :post "/contact")
           (assoc :remote-addr (str "10.9.3." (rand-int 250)))
           (mock/header "origin" "https://evil.example")
           (mock/header "sec-fetch-site" "cross-site"))))
    (is (= [[]] @details))))
