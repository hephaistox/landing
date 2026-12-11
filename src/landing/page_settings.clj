(ns landing.page-settings
  "The settings the pages' scripts read (REQ-TST-006), so the la app and a test set them without changing
  the code: the server writes them into each HTML page it sends, as
  `<meta name=\"landing-settings\" content=\"contact-timeout-ms=8000; …\">` right after the charset. A
  script that finds none keeps its own default, the same value.

  | Setting                  | Variable                        | Default | What                                   |
  |--------------------------|---------------------------------|---------|----------------------------------------|
  | `contact-timeout-ms`     | `LANDING_CONTACT_TIMEOUT_MS`    | 8000    | the contact page gives up an attempt   |
  | `contact-retries`        | `LANDING_CONTACT_RETRIES`       | 1       | attempts after the first one           |
  | `contact-retry-delay-ms` | `LANDING_CONTACT_RETRY_DELAY_MS`| 300     | first delay between them, then doubled |
  | `js-errors-per-page`     | `LANDING_JS_ERRORS_PER_PAGE`    | 3       | JavaScript errors a page reports       |"
  (:require
   [clojure.string :as str]
   [landing.config :as config]))

(def ^:private settings
  [["contact-timeout-ms" "LANDING_CONTACT_TIMEOUT_MS" 8000]
   ["contact-retries" "LANDING_CONTACT_RETRIES" 1]
   ["contact-retry-delay-ms" "LANDING_CONTACT_RETRY_DELAY_MS" 300]
   ["js-errors-per-page" "LANDING_JS_ERRORS_PER_PAGE" 3]])

(defn meta-tag
  "The `<meta>` that carries the settings."
  []
  (str "<meta name=\"landing-settings\" content=\""
       (str/join "; " (for [[k var default] settings] (str k "=" (config/env-long var default))))
       "\">"))

(defn stamp
  "`html` with the settings' `<meta>` after its charset: the scripts of `<head>` see them."
  [html]
  (str/replace-first html
                     #"<meta charset=\"utf-8\">"
                     (str "<meta charset=\"utf-8\">\n  " (meta-tag))))
