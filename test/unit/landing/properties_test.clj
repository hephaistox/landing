(ns landing.properties-test
  "What must hold for every input, tried on generated ones (socle:REQ-STR-001): the bounds of the contact form, the
  redirections and the choice of the language."
  (:require
   [clojure.string                  :as str]
   [clojure.test.check.clojure-test :refer [defspec]]
   [clojure.test.check.generators   :as gen]
   [clojure.test.check.properties   :as prop]
   [landing.endpoints.contact       :as contact]
   [landing.handler                 :as handler]
   [landing.language                :as language]
   [landing.preferences             :as preferences]
   [malli.core                      :as m]
   [ring.mock.request               :as mock]))

(def ^:private valid-form
  {:company "Hephaistox"
   :name "Durand"
   :firstname "Anne"
   :mail "anne@example.com"
   :phone "0600000000"})

(def ^:private accepted? (m/validator contact/form-schema))

(defn- text-of
  "Texts of `lo` to `hi` characters."
  [lo hi]
  (gen/fmap str/join (gen/vector gen/char-alphanumeric lo hi)))

(defspec
 a-field-is-accepted-up-to-its-bound-only
 200
 (prop/for-all
  [field (gen/elements [:company :name :firstname]) text (text-of 0 (* 2 contact/field-max-chars))]
  (= (<= 1 (count text) contact/field-max-chars) (accepted? (assoc valid-form field text)))))

(defspec a-message-is-accepted-up-to-its-bound-only
         60
         (prop/for-all
          [length (gen/choose (- contact/message-max-chars 50) (+ contact/message-max-chars 50))]
          (= (<= length contact/message-max-chars)
             (accepted? (assoc valid-form :message (str/join (repeat length "a")))))))

(defspec a-field-the-form-does-not-have-is-refused
         100
         (prop/for-all [field gen/keyword value gen/string-alphanumeric]
                       (or (contains? #{:company :name :firstname :mail :phone :message :check_field
                                        :adress :key :lang}
                                      field)
                           (not (accepted? (assoc valid-form field value))))))

(def ^:private app (delay (handler/handler)))

(def ^:private awkward
  "Pieces of addresses an attacker writes: another site, a line break, an encoded sequence, markup."
  (gen/elements
   ["/"
    "//"
    "\\"
    "example.org"
    "%0d%0a"
    "\r\n"
    "%2f"
    "fr"
    "en"
    "pl"
    "index.html"
    "articles"
    "."
    ".."
    "@"
    ":"
    "<b>"
    "?"
    "a=1"
    " "
    "é"]))

(def ^:private site-location #"/(?!/)[A-Za-z0-9._~/-]*(?:\?[^\s\\<>\"]*)?")

(defspec a-redirection-never-leaves-the-site
         300
         (prop/for-all
          [uri
           (gen/fmap #(str "/" (str/join %)) (gen/vector awkward 0 6))
           query
           (gen/one-of [(gen/return nil) (gen/fmap str/join (gen/vector awkward 1 4))])]
          (let [resp (@app
                      (assoc (mock/request :get "/")
                             :uri uri
                             :query-string query
                             :remote-addr (str "10.1." (rand-int 250) "." (rand-int 250))))
                location (get-in resp [:headers "Location"])]
            (or (nil? location) (some? (re-matches site-location location))))))

(defspec a-supported-language-is-always-chosen
         300
         (prop/for-all [cookie gen/string-ascii accept gen/string-ascii]
                       (contains? language/supported-langs
                                  (language/pick-lang {:headers {"cookie" cookie
                                                                 "accept-language" accept}}))))

(defspec a-display-mode-is-one-of-the-three
         200
         (prop/for-all [value gen/string-ascii]
                       (contains? #{:auto :light :dark}
                                  (preferences/mode {:headers {"cookie" (str "theme=" value)}}))))
