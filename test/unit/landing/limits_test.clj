(ns landing.limits-test
  (:require
   [clojure.test      :refer [deftest is testing]]
   [landing.clock     :as clock]
   [landing.handler   :as handler]
   [landing.limits    :as sut]
   [ring.mock.request :as mock]))

(defn- fresh-ip [] (str "10.6." (rand-int 250) "." (rand-int 250)))

(deftest the-site-applies-its-limits-test
  (let [h (handler/handler)
        ip (fresh-ip)]
    (testing "the counts survive the handler being built again for each request"
      (dotimes [_ 3] ((handler/handler) (assoc (mock/request :get "/ping") :remote-addr ip)))
      (let [r ((handler/handler) (assoc (mock/request :get "/ping") :remote-addr ip))]
        (is (= 429 (:status r)) "/ping: 3 in 7 s per address (REQ-LND-004)")
        (is (get-in r [:headers "Retry-After"]) "with when to come back")))
    (testing "behind the host's proxy, the address is the one the proxy saw"
      (let [visitor (fresh-ip)
            via-proxy #(h (-> (mock/request :get "/ping")
                              (assoc :remote-addr "10.0.0.1")
                              (mock/header "x-forwarded-for" (str "1.2.3.4, " visitor))))]
        (dotimes [_ 3] (via-proxy))
        (is (= 429 (:status (via-proxy))))
        (is (= 200
               (:status (h (-> (mock/request :get "/ping")
                               (assoc :remote-addr "10.0.0.1")
                               (mock/header "x-forwarded-for" (fresh-ip))))))
            "another visitor behind the same proxy is not refused")))))

(deftest the-limits-read-the-site-clock-test
  (let [now (atom 1000000)
        ip (fresh-ip)
        ping #((handler/handler) (assoc (mock/request :get "/ping") :remote-addr ip))]
    (with-redefs [clock/now-ms #(deref now)]
      (dotimes [_ 3] (ping))
      (is (= 429 (:status (ping))))
      (swap! now + 8000)
      (is (= 200 (:status (ping)))
          "7 s later on the site's clock, the window has passed: no waiting in tests"))))

(deftest every-entry-point-declares-its-capacity-test
  ;; socle:REQ-SEC-016, socle:REQ-SEC-015
  (let [global (filter #(= :global (:scope %)) sut/address-rules)
        covers? (fn [method uri]
                  (some #((or (:match %) (constantly true))
                           {:request-method method
                            :uri uri})
                        global))]
    (doseq [[method uri] [[:get "/fr/index.html"]
                          [:get "/css/custom.css"]
                          [:get "/ping"]
                          [:get "/health"]
                          [:get "/stats"]
                          [:get "/version"]
                          [:post "/contact"]
                          [:post "/csp-report"]
                          [:post "/js-error"]
                          [:post "/vigie"]
                          [:get "/api/api-docs/"]]]
      (is (covers? method uri) (str method " " uri)))
    (testing "the password of the reserved view has a ceiling all sources together"
      (is (some #(and (= :stats-global (:name %))
                      ((:match %)
                       {:request-method :get
                        :uri "/stats"}))
                global)))))
