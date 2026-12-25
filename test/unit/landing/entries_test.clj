(ns landing.entries-test
  "The entry points that come from auto-core refuse what they do not expect (socle:REQ-SEC-004), and stay closed without
  the secret that protects them (socle:REQ-SEC-024)."
  (:require
   [clojure.test      :refer [deftest is testing]]
   [landing.config    :as config]
   [landing.handler   :as handler]
   [ring.mock.request :as mock])
  (:import (java.util Base64)))

(defn- status-with
  "The status answered to `req` when the settings are `settings`."
  [settings req]
  (with-redefs [config/env-string (fn [var default] (get settings var default))]
    (:status ((handler/handler) (assoc req :remote-addr (str "198.51.100." (rand-int 250)))))))

(defn- with-password
  [req password]
  (mock/header req
               "authorization"
               (str "Basic "
                    (.encodeToString (Base64/getEncoder) (.getBytes (str "x:" password) "UTF-8")))))

(deftest the-reserved-view-test
  (let [settings {"LANDING_STATS_PASSWORD" "right"}]
    (testing "without its password set, it does not exist, whatever is given"
      (doseq [password ["" "right"]]
        (is (= 404 (status-with {} (with-password (mock/request :get "/stats") password))))))
    (is (= 401 (status-with settings (with-password (mock/request :get "/stats") "wrong"))))
    (is (= 200 (status-with settings (with-password (mock/request :get "/stats") "right"))))
    (testing "a parameter it does not know, or out of its bounds, is refused"
      (doseq [query ["days=abc" "days=-1" "unknown=1" "format=exe"]]
        (is (= 400
               (status-with settings
                            (with-password (mock/request :get (str "/stats?" query)) "right")))
            query)))))

(deftest the-heartbeat-of-the-vigie-test
  (let [settings {"LANDING_VIGIE_TOKEN" "secret"}
        beat (fn [token body]
               (-> (mock/request :post "/vigie" body)
                   (mock/header "x-vigie-token" token)))]
    (testing "without a token set, no token is the right one"
      (is (<= 400 (status-with {} (beat "" "")) 499)))
    (is (<= 400 (status-with settings (beat "wrong" "")) 499))
    (is (= 400 (status-with settings (beat "secret" (apply str (repeat 100000 "a"))))))))
