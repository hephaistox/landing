(ns landing.preferences
  "The display mode and the language a visitor chooses, in the header of every page (socle:REQ-AFF-001,
  socle:REQ-LAN-001): the two lists of `auto-core.web.http-request.preferences`. The pages hold the marker `slot` where
  the lists go; the server writes them there, with the mode chosen on the `html` element, so that a page is right
  from its first drawing and the choice works without JavaScript (socle:REQ-SOB-001)."
  (:require
   [auto-core.web.http-request.preferences :as prefs]
   [auto-core.web.lang                     :as lang]
   [clojure.string                         :as str]
   [landing.config                         :as config]
   [landing.language                       :as language]
   [landing.security                       :as security]
   [ring.middleware.cookies                :refer [cookies-request wrap-cookies]]
   [ring.middleware.params                 :refer [wrap-params]]))

(def slot
  "Where a page, or the fragment it is built from, asks for the lists."
  "<!-- PREFERENCES -->")

(def langs "The site's languages, in the order shown." (mapv keyword language/languages))

(def texts
  "What the lists say. Their labels are read by screen readers and not shown (REQ-LND-031): each choice says by itself
  what it is, a mode or the name of a language. The label of the languages says the page changes (WCAG 3.2.2)."
  {:fr {:mode "Affichage"
        :lang "Langue (change la page)"
        :auto "Mode auto"
        :light "Mode clair"
        :dark "Mode sombre"
        :apply "Appliquer"}
   :en {:mode "Display"
        :lang "Language (changes the page)"
        :auto "Auto mode"
        :light "Light mode"
        :dark "Dark mode"
        :apply "Apply"}
   :pl {:mode "Wyświetlanie"
        :lang "Język (zmienia stronę)"
        :auto "Tryb automatyczny"
        :light "Tryb jasny"
        :dark "Tryb ciemny"
        :apply "Zastosuj"}})

(defn mode
  "The display mode the visitor of `req` chose, `:auto` without a choice."
  [req]
  (prefs/visitor-mode (cookies-request (select-keys req [:headers]))))

(defn stamp
  "`html`, a page in `page-lang`, with the lists set to `mode` and that language, and the mode on its `html`
  element. A choice leads back to the page at `path`, or to the home page when `path` is none of the site's
  languages: an error page is shown at any address."
  [html path page-lang mode]
  (let [path (if (lang/path-lang path langs) path (str "/" page-lang "/index.html"))]
    (-> html
        (str/replace-first (str "<html lang=\"" page-lang "\">")
                           (str "<html lang=\"" page-lang "\"" (prefs/theme-attribute mode) ">"))
        (str/replace slot
                     (prefs/controls {:path path
                                      :lang (keyword page-lang)
                                      :mode mode
                                      :langs langs
                                      :texts texts})))))

(defn- invalid
  "A form that is not the one of the pages is refused, and counted as such (socle:REQ-SEC-013)."
  [req]
  (security/event! :invalid-input req "preferences")
  {:status 400
   :headers {"Content-Type" "text/plain; charset=utf-8"}
   :body "Unknown choice"})

(defn- choose
  []
  (-> (prefs/handler {:langs langs
                      :default-lang (keyword language/default-lang)
                      :max-age (* 86400 (max 1 (config/env-long "LANDING_PREFERENCES_DAYS" 365)))
                      :invalid invalid})
      wrap-cookies
      wrap-params))

(defn preferences-route
  "Where the lists send a choice: kept in a cookie, only when it is not the default (socle:REQ-TRC-003)."
  [prefix]
  [prefix {:post {:handler (choose)
                  :no-doc true}}])
