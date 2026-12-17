(ns landing.page-settings-test
  (:require
   [clojure.string        :as str]
   [clojure.test          :refer [deftest is testing]]
   [landing.config        :as config]
   [landing.page-settings :as sut]))

(deftest the-settings-go-after-the-charset-test
  (let [html (sut/stamp
              "<head>\n  <meta charset=\"utf-8\">\n  <script src=\"/js/errors.js\"></script>")]
    (is (str/includes?
         html
         (str "<meta charset=\"utf-8\">\n  <meta name=\"landing-settings\" content=\""
              "contact-timeout-ms=8000; contact-retries=1; contact-retry-delay-ms=300\">"))
        "the defaults, before the scripts of <head>")
    (is (str/includes? html "<script src=\"/js/errors.js\" data-per-page=\"3\"></script>")
        "the errors a page reports, on the tag of the script that reads it"))
  (testing "a value set in the environment is the one the page gets (socle:REQ-TST-006)"
    (with-redefs [config/env-long (fn [var default]
                                    (if (= "LANDING_CONTACT_TIMEOUT_MS" var) 500 default))]
      (is (str/includes? (sut/meta-tag) "contact-timeout-ms=500;")))
    (with-redefs [config/env-long (fn [var default]
                                    (if (= "LANDING_JS_ERRORS_PER_PAGE" var) 7 default))]
      (is (str/includes? (sut/errors-tag "/js/errors.js") "data-per-page=\"7\"")))
    (is (= "<script src=\"/js/errors.b7a1260d.js\" data-per-page=\"3\"></script>"
           (sut/stamp "<script src=\"/js/errors.b7a1260d.js\"></script>"))
        "the fingerprinted name of the jar too"))
  (is (= "<p>no head</p>" (sut/stamp "<p>no head</p>")) "a fragment without charset is left as is"))
