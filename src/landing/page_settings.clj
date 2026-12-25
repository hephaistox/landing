(ns landing.page-settings
  "The settings the pages' scripts read (socle:REQ-TST-006), so the la app and a test set them without changing
  the code: the server writes them into each HTML page it sends, as
  `<meta name=\"landing-settings\" content=\"contact-timeout-ms=8000; …\">` right after the charset. A
  script that finds none keeps its own default, the same value.

  | Setting                  | Variable                        | Default | What                                   |
  |--------------------------|---------------------------------|---------|----------------------------------------|
  | `contact-timeout-ms`     | `LANDING_CONTACT_TIMEOUT_MS`    | 8000    | the contact page gives up an attempt   |
  | `contact-retries`        | `LANDING_CONTACT_RETRIES`       | 1       | attempts after the first one           |
  | `contact-retry-delay-ms` | `LANDING_CONTACT_RETRY_DELAY_MS`| 300     | first delay between them, then doubled |

  The JavaScript errors a page reports, `LANDING_JS_ERRORS_PER_PAGE`, 3 by default, go to the `data-per-page`
  of the tag of `js/errors.js`, the script auto-core gives, which reads it there."
  (:require
   [clojure.string :as str]
   [landing.config :as config]))

(def ^:private settings
  [["contact-timeout-ms" "LANDING_CONTACT_TIMEOUT_MS" 8000]
   ["contact-retries" "LANDING_CONTACT_RETRIES" 1]
   ["contact-retry-delay-ms" "LANDING_CONTACT_RETRY_DELAY_MS" 300]])

(defn meta-tag
  "The `<meta>` that carries the settings."
  []
  (str "<meta name=\"landing-settings\" content=\""
       (str/join "; " (for [[k var default] settings] (str k "=" (config/env-long var default))))
       "\">"))

(def ^:private errors-tag-re
  "The tag that loads `js/errors.js`, under its own name or the fingerprinted one of the jar
  (`js/errors.b7a1260d.js`)."
  #"<script src=\"(/js/errors(?:\.[0-9a-f]+)?\.js)\"></script>")

(defn errors-tag
  "The tag that loads the script at `src`, with the JavaScript errors a page reports at most."
  [src]
  (str "<script src=\""
       src
       "\" data-per-page=\""
       (config/env-long "LANDING_JS_ERRORS_PER_PAGE" 3)
       "\"></script>"))

(defn stamp
  "`html` with the settings' `<meta>` after its charset, so the scripts of `<head>` see them, and the tag of
  `js/errors.js` with its own setting."
  [html]
  (-> html
      (str/replace-first #"<meta charset=\"utf-8\">"
                         (str "<meta charset=\"utf-8\">\n  " (meta-tag)))
      (str/replace-first errors-tag-re #(errors-tag (second %)))))
