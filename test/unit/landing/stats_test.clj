(ns landing.stats-test
  (:require
   [clojure.string          :as str]
   [clojure.test            :refer [deftest is testing]]
   [landing.clock           :as clock]
   [landing.config]
   [landing.db]
   [landing.endpoints.stats :as endpoint]
   [landing.handler         :as handler]
   [landing.language        :as language]
   [landing.stats           :as sut]
   [next.jdbc]
   [ring.mock.request       :as mock])
  (:import (java.util Base64)))

(def ^:private now 1764936000000)
(def ^:private today (sut/day now))

(defn- fresh-ip [] (str "10.8." (rand-int 250) "." (rand-int 250)))

(defn- counted [kind name] (get @sut/counts [today kind name] 0))

(defmacro ^:private with-clean-counts
  [& body]
  `(with-redefs [clock/now-ms (constantly now)]
     (reset! sut/counts {})
     ~@body))

(deftest counted-name-test
  (is (= "/fr/index.html" (sut/counted-name "/fr/index.html")) "a page is counted under its path")
  (is (= "/contact" (sut/counted-name "/contact")))
  (doseq [lang language/languages]
    (is (= (str "/" lang) (sut/counted-name (str "/" lang))) "the bare address of each language"))
  (is (= "(inconnu)" (sut/counted-name "/wp-login.php"))
      "what a scanner asks for never becomes a name")
  (is (= "(inconnu)" (sut/counted-name "/fr/nope.html")))
  (is (= "(fichiers)" (sut/counted-name "/favicon.ico"))))

(deftest responses-are-counted-test
  (with-clean-counts
   (let [h (handler/handler)
         browser "Mozilla/5.0 (Macintosh) Safari/605.1.15"]
     (h (-> (mock/request :get "/fr/index.html")
            (mock/header "user-agent" browser)
            (mock/header "referer" "https://www.google.com/search?q=x")
            (mock/header "host" "hephaistox.fr")
            (assoc :remote-addr (fresh-ip))))
     (h (-> (mock/request :get "/fr/index.html")
            (mock/header "user-agent" "Googlebot/2.1")
            (assoc :remote-addr (fresh-ip))))
     (h (-> (mock/request :get "/wp-login.php")
            (mock/header "user-agent" browser)
            (assoc :remote-addr (fresh-ip))))
     (testing "a person's consultation, and where it came from"
       (is (= 1 (counted "view" "/fr/index.html")))
       (is (= 1 (counted "referrer" "google.com"))))
     (testing "a robot is counted apart, never as a consultation"
       (is (= 1 (counted "bot" "/fr/index.html"))))
     (testing "every request, its status and its time"
       (is (= 2 (counted "req" "/fr/index.html")))
       (is (= 2 (counted "status" "/fr/index.html 200")))
       (is (= 1 (counted "status" "(inconnu) 404")))
       (is (contains? @sut/counts [today "ms" "/fr/index.html"])))
     (testing "what the rate limits refuse is counted too (socle:REQ-JRN-002)"
       (let [ip (fresh-ip)]
         (dotimes [_ 4] (h (assoc (mock/request :get "/ping") :remote-addr ip)))
         (is (= 4 (counted "req" "/ping")))
         (is (= 1 (counted "status" "/ping 429")))))
     (testing "the vigie's heartbeat and the reserved view are counted under their name"
       (h (assoc (mock/request :post "/vigie") :remote-addr (fresh-ip)))
       (h (assoc (mock/request :get "/stats") :remote-addr (fresh-ip)))
       (is (= 1 (counted "req" "/vigie")))
       (is (= 1 (counted "req" "/stats"))))
     (testing "nothing that tells a visitor apart"
       (is (not-any? #(re-find #"10\.8\.|Mozilla|Googlebot|search\?q" (str %))
                     (keys @sut/counts)))))))

(deftest js-errors-are-counted-test
  (with-clean-counts
   (let [resp ((handler/handler)
               (-> (mock/request :post "/js-error")
                   (mock/content-type "text/plain")
                   (mock/body
                    "{\"page\":\"/fr/index.html\",\"message\":\"x is not defined\\nat line 3\"}")
                   (assoc :remote-addr (fresh-ip))))]
     (is (= 204 (:status resp)))
     (is (= 1 (counted "js-error" "/fr/index.html — x is not defined at line 3")) "on one line")))
  (with-clean-counts (is (= 400
                            (:status ((handler/handler)
                                      (-> (mock/request :post "/js-error")
                                          (mock/body "not json")
                                          (assoc :remote-addr (fresh-ip)))))))
                     (is (= "(inconnu) — boom"
                            (endpoint/error-name {"page" "/secret/path?user=me"
                                                  "message" "boom"}))
                         "an unknown page is not stored as sent")))

(defn- basic
  [user password]
  (str "Basic " (.encodeToString (Base64/getEncoder) (.getBytes (str user ":" password)))))

(defn- view
  [authorization]
  ((handler/handler)
   (cond-> (assoc (mock/request :get "/stats") :remote-addr (fresh-ip))
     authorization (mock/header "authorization" authorization))))

(deftest the-view-is-reserved-test
  (with-redefs [landing.config/env-string (fn [var default]
                                            (if (= "LANDING_STATS_PASSWORD" var) nil default))]
    (is (= 404 (:status (view (basic "x" "anything"))))
        "without a password set, the view does not exist"))
  (with-redefs [landing.config/env-string (fn [var default]
                                            (if (= "LANDING_STATS_PASSWORD" var) "s3cret" default))]
    (let [r (view nil)]
      (is (= 401 (:status r)))
      (is (str/starts-with? (get-in r [:headers "WWW-Authenticate"]) "Basic")
          "the browser asks for it"))
    (is (= 401 (:status (view (basic "anthony" "wrong")))))
    (let [r (view (basic "whoever" "s3cret"))]
      (is (= 200 (:status r)) "the name typed does not matter")
      (is (str/includes? (:body r) "Pages consultées"))
      (is (= "no-store" (get-in r [:headers "Cache-Control"]))))))

(deftest flush-keeps-counts-the-database-refused-test
  (with-clean-counts (with-redefs [landing.db/db-name "db"
                                   next.jdbc/get-connection (fn [& _] (throw (ex-info "down" {})))]
                       (sut/add! "view" "/fr/index.html")
                       (sut/flush!)
                       (is (= 1 (counted "view" "/fr/index.html")) "kept for the next minute"))))

(deftest the-counts-as-json-for-a-program-test
  (with-redefs [landing.config/env-string (fn [var default]
                                            (if (= "LANDING_STATS_PASSWORD" var) "s3cret" default))]
    (let [r ((handler/handler)
             (-> (mock/request :get "/stats?format=json&days=2")
                 (assoc :remote-addr (fresh-ip))
                 (mock/header "authorization" (basic "vigie" "s3cret"))))]
      (is (= 200 (:status r)))
      (is (str/starts-with? (get-in r [:headers "Content-Type"]) "application/json"))
      (is (str/includes? (:body r) "\"days\":2")))))
