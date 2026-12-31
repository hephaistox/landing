(ns landing.language-test
  (:require
   [clojure.test                      :refer [deftest is testing]]
   [landing.availability              :as availability]
   [landing.endpoints.api-error       :as api-error]
   [landing.endpoints.contact         :as contact]
   [landing.endpoints.default-handler :as default-handler]
   [landing.language                  :as sut]
   [landing.preferences               :as preferences]))

(defn- req [headers] {:headers headers})

(deftest every-text-is-in-every-language-test
  ;; REQ-LND-003: a language added to `languages` without its texts would show empty pages
  (doseq [[what texts] {"names" sut/language-name
                        "locales" sut/og-locale
                        "lists" (update-keys preferences/texts name)
                        "acknowledgments" contact/acknowledgments
                        "months" @#'availability/months
                        "availability" @#'availability/texts
                        "fields refused" @#'api-error/fields-shown
                        "refusal" @#'api-error/refusal-texts
                        "405" (get @#'default-handler/inline-messages 405)
                        "406" (get @#'default-handler/inline-messages 406)}]
    (testing what
      (is (= sut/supported-langs (set (keys texts))))
      (when (every? map? (vals texts))
        (is (apply = (map (comp set keys) (vals texts))) "the same texts in each")))))

(deftest cookie-lang-test
  (testing "Recognized cookie values are normalized to lowercase strings"
    (is (= "fr" (sut/cookie-lang (req {"cookie" "lang=fr"}))))
    (is (= "en" (sut/cookie-lang (req {"cookie" "lang=EN"})))))
  (testing "Legacy `:fr` / URL-encoded `%3Afr` forms are still accepted"
    (is (= "fr" (sut/cookie-lang (req {"cookie" "lang=:fr"}))))
    (is (= "fr" (sut/cookie-lang (req {"cookie" "lang=%3Afr"})))))
  (testing "Cookie header lookup is case-insensitive"
    (is (= "en" (sut/cookie-lang (req {"Cookie" "lang=en"})))))
  (testing "Other cookies don't get picked up as `lang`"
    (is (nil? (sut/cookie-lang (req {"cookie" "session=abc; theme=dark"}))))
    (is (nil? (sut/cookie-lang (req {"cookie" "lang=de"}))))
    (is (nil? (sut/cookie-lang (req {}))))))

(deftest accept-lang-test
  (testing "First supported language in Accept-Language wins"
    (is (= "en" (sut/accept-lang (req {"accept-language" "en-US,en;q=0.9,fr;q=0.8"}))))
    (is (= "fr" (sut/accept-lang (req {"accept-language" "fr-FR,fr;q=0.9"})))))
  (testing "Only the language of a range counts, never its region (socle:REQ-LAN-001)"
    (is (= "en" (sut/accept-lang (req {"accept-language" "de-FR,en;q=0.8"}))))
    (is (= "en" (sut/accept-lang (req {"accept-language" "en-FR"}))))
    (is (= "fr" (sut/accept-lang (req {"accept-language" "fr-CA"}))))
    (is (= "pl" (sut/accept-lang (req {"accept-language" "pl-PL,pl;q=0.9,en;q=0.8"}))))
    (is (nil? (sut/accept-lang (req {"accept-language" "de-FR"})))))
  (testing "Weights order the ranges, and a range of weight 0 is refused"
    (is (= "fr" (sut/accept-lang (req {"accept-language" "en;q=0.5, fr;q=0.9"}))))
    (is (= "en" (sut/accept-lang (req {"accept-language" "fr;q=0, en;q=0.1"}))))
    (is (= "fr" (sut/accept-lang (req {"accept-language" "FR ; Q=0.7 , en;q=0.7"}))))
    (is (nil? (sut/accept-lang (req {"accept-language" "fr;q=abc"})))))
  (testing "Unsupported languages fall through to nil"
    (is (nil? (sut/accept-lang (req {"accept-language" "de-DE,de"}))))
    (is (nil? (sut/accept-lang (req {}))))))

(deftest pick-lang-precedence-test
  (testing "Cookie wins over Accept-Language"
    (is (= "fr"
           (sut/pick-lang (req {"cookie" "lang=fr"
                                "accept-language" "en"})))))
  (testing "Accept-Language is used when no cookie"
    (is (= "en" (sut/pick-lang (req {"accept-language" "en-US,en;q=0.9"})))))
  (testing "Default falls back to `fr` when neither header is informative"
    (is (= "fr" (sut/pick-lang (req {}))))
    (is (= "fr"
           (sut/pick-lang (req {"cookie" "lang=de"
                                "accept-language" "de-DE"}))))))
