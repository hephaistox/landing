(ns landing.stats-test
  (:require
   [clojure.string          :as str]
   [clojure.test            :refer [deftest is testing]]
   [landing.clock           :as clock]
   [landing.config]
   [landing.db]
   [landing.endpoints.stats :as endpoint]
   [landing.handler         :as handler]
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

(deftest bot-test
  (is (sut/bot? "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)"))
  (is (sut/bot? "curl/8.4.0"))
  (is (sut/bot? nil) "no User-Agent at all is a robot")
  (is (not (sut/bot?
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_0) AppleWebKit/605.1.15 Safari/605.1.15"))))

(deftest counted-name-test
  (is (= "/fr/index.html" (sut/counted-name "/fr/index.html")) "a page is counted under its path")
  (is (= "/contact" (sut/counted-name "/contact")))
  (is (= "(inconnu)" (sut/counted-name "/wp-login.php"))
      "what a scanner asks for never becomes a name")
  (is (= "(inconnu)" (sut/counted-name "/fr/nope.html")))
  (is (= "(fichiers)" (sut/counted-name "/favicon.ico"))))

(deftest referrer-domain-test
  (is (= "google.com"
         (sut/referrer-domain "https://www.google.com/search?q=hephaistox" "hephaistox.fr")))
  (is (= "linkedin.com" (sut/referrer-domain "https://linkedin.com/in/someone/" "hephaistox.fr"))
      "only the domain: the rest of the address can say who the visitor is")
  (is (nil? (sut/referrer-domain "https://hephaistox.fr/fr/index.html" "hephaistox.fr"))
      "the site itself")
  (is (nil? (sut/referrer-domain "https://www.hephaistox.fr/" "hephaistox.fr")))
  (is (nil? (sut/referrer-domain "android-app://com.google" "hephaistox.fr"))))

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
     (testing "nothing that tells a visitor apart"
       (is (not-any? #(re-find #"10\.8\.|Mozilla|Googlebot|search\?q" (str %))
                     (keys @sut/counts)))))))

(deftest a-flood-of-names-stays-bounded-test
  (with-clean-counts (with-redefs [sut/max-names 3]
                       (doseq [n ["a" "b" "c" "d" "e"]] (sut/add! "js-error" n))
                       (is (= 4 (count @sut/counts)) "3 names, then « (autres) »")
                       (is (= 2 (counted "js-error" "(autres)"))))))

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
