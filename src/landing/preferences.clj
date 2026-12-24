(ns landing.preferences
  "The display mode and the language a visitor chooses, in the header of every page (socle:REQ-AFF-001,
  socle:REQ-LAN-001): the two lists of `auto-web.http-request.preferences`. The pages hold the marker `slot` where
  the lists go; the server writes them there, with the mode chosen on the `html` element, so that a page is right
  from its first drawing and the choice works without JavaScript (socle:REQ-SOB-001)."
  (:require
   [auto-web.http-request.preferences :as prefs]
   [auto-web.lang                     :as lang]
   [clojure.string                    :as str]
   [landing.language                  :as language]
   [landing.security                  :as security]
   [ring.middleware.cookies           :refer [cookies-request wrap-cookies]]
   [ring.middleware.params            :refer [wrap-params]]))

(def slot
  "Where a page, or the fragment it is built from, asks for the lists."
  "<!-- PREFERENCES -->")

(def langs "The site's languages, in the order shown." (mapv keyword language/languages))

(def texts
  "What the lists say, shorter than auto-web's: they hold in the bar at the top of the home page. The text of the
  languages still says the page changes, which must be known before choosing (WCAG 3.2.2)."
  {:fr {:mode "Affichage"
        :lang "Langue (change la page)"
        :auto "Automatique"
        :light "Clair"
        :dark "Sombre"
        :apply "Appliquer"}
   :en {:mode "Display"
        :lang "Language (changes the page)"
        :auto "Automatic"
        :light "Light"
        :dark "Dark"
        :apply "Apply"}})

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

(def ^:private choose
  (-> (prefs/handler {:langs langs
                      :default-lang (keyword language/default-lang)
                      :invalid invalid})
      wrap-cookies
      wrap-params))

(defn preferences-route
  "Where the lists send a choice: kept in a cookie, only when it is not the default (socle:REQ-TRC-003)."
  [prefix]
  [prefix {:post {:handler choose
                  :no-doc true}}])
