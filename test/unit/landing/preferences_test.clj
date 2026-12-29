(ns landing.preferences-test
  "The display mode and the language chosen in the header, without JavaScript (socle:REQ-AFF-001,
  socle:REQ-LAN-009, socle:REQ-SOB-001)."
  (:require
   [clojure.java.io                   :as io]
   [clojure.string                    :as str]
   [clojure.test                      :refer [deftest is testing]]
   [landing.config                    :as config]
   [landing.endpoints.default-handler :as default-handler]
   [landing.handler                   :as handler]
   [landing.preferences               :as sut]
   [ring.mock.request                 :as mock]))

(defn- text
  [{:keys [body]}]
  (if (bytes? body)
    (String. ^bytes body "UTF-8")
    (slurp (or body (io/input-stream (byte-array 0))))))

(defn- page
  ([uri] (page uri nil))
  ([uri cookie & [headers]]
   ((handler/handler)
    (reduce-kv mock/header
               (cond-> (mock/request :get uri)
                 cookie (mock/header "cookie" cookie))
               headers))))

(defn- choose
  [form]
  ((handler/handler)
   (-> (mock/request :post "/preferences")
       (mock/header "content-type" "application/x-www-form-urlencoded")
       (assoc :remote-addr (str "203.0.113." (rand-int 250)))
       (mock/body form))))

(deftest the-page-is-drawn-in-the-mode-chosen-test
  (let [uri "/fr/articles/contacts.html"
        plain (page uri)
        dark (page uri "theme=dark")]
    (testing "without a choice, the page follows the device"
      (is (str/includes? (text plain) "<html lang=\"fr\">")))
    (testing "with one, the page carries it from its first drawing"
      (is (str/includes? (text dark) "<html lang=\"fr\" data-theme=\"dark\">")))
    (testing "the lists are there, in place of their marker"
      (doseq [html [(text plain) (text dark)]]
        (is (not (str/includes? html sut/slot)))
        (is (re-find #"<form[^>]*class=\"preferences\"" html))
        (is (str/includes? html "<span>Affichage</span>") "a label for screen readers")
        (is (str/includes? html ">Mode sombre</option>")
            "a choice says by itself it is a mode (REQ-LND-031)")))
    (testing "a value that is no mode is no choice"
      (is (str/includes? (text (page uri "theme=%22%3E%3Cscript%3E")) "<html lang=\"fr\">")))
    (testing
      "a cache keeps one copy per choice, and a browser never revalidates the page of the mode it left"
      (is (str/includes? (get-in plain [:headers "Vary"]) "Cookie"))
      (let [etag (get-in plain [:headers "ETag"])
            again {"if-none-match" etag
                   "if-modified-since" (get-in plain [:headers "Last-Modified"])}]
        (is (some? etag))
        (is (not= etag (get-in dark [:headers "ETag"])))
        (is (= 304 (:status (page uri nil again))))
        (is (= 200 (:status (page uri "theme=dark" again))))))
    (testing "a style sheet is the same for everyone"
      (is (= "Accept-Encoding" (get-in (page "/css/custom.css" "theme=dark") [:headers "Vary"]))))))

(deftest an-error-page-has-the-lists-too-test
  (let [resp (page "/en/no-such-page" "theme=dark")]
    (is (= 404 (:status resp)))
    (is (str/includes? (text resp) "<html lang=\"en\" data-theme=\"dark\">"))
    (is (str/includes? (text resp) "/en/index.html") "a choice made there leads to the home page"))
  (is (= 503 (:status (default-handler/error-page (mock/request :get "/x") 503)))))

(deftest a-choice-is-kept-and-leads-back-to-the-page-test
  (let [resp (choose {:path "/fr/articles/contacts.html"
                      :lang "fr"
                      :mode "dark"})]
    (is (= 303 (:status resp)))
    (is (= "/fr/articles/contacts.html" (get-in resp [:headers "Location"])))
    (is (some #(str/includes? % "theme=dark") (get-in resp [:headers "Set-Cookie"]))))
  (testing "the other language leads to the same page in it"
    (is (= "/en/articles/contacts.html"
           (get-in (choose {:path "/fr/articles/contacts.html"
                            :lang "en"
                            :mode "auto"})
                   [:headers "Location"]))))
  (testing "a form that is not the one of the pages is refused, and leads nowhere"
    (doseq [form [{:path "//example.org/"
                   :lang "fr"
                   :mode "dark"}
                  {:path "/fr/index.html"
                   :lang "fr"
                   :mode "purple"}
                  {}]]
      (let [resp (choose form)]
        (is (= 400 (:status resp)) (str form))
        (is (nil? (get-in resp [:headers "Location"])))))))

(deftest how-long-a-choice-is-kept-is-a-setting-test
  (with-redefs [config/env-long (fn [variable _] (when (= "LANDING_PREFERENCES_DAYS" variable) 2))]
    (let [[_ {{:keys [handler]} :post}] (sut/preferences-route "/preferences")
          resp (handler (-> (mock/request :post "/preferences")
                            (mock/body {:path "/fr/index.html"
                                        :lang "fr"
                                        :mode "dark"})))]
      (is (some #(and (str/includes? % "theme=dark") (str/includes? % "Max-Age=172800"))
                (get-in resp [:headers "Set-Cookie"]))
          "socle:REQ-TST-006"))))
