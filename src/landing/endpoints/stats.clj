(ns landing.endpoints.stats
  "The JavaScript errors the visitors' browsers report (socle:REQ-JRW-004), and the reserved view of the counts
  (socle:REQ-JRN-012), both from `auto-core`.

  The view's password is `LANDING_STATS_PASSWORD`, set on the host; without it, the view does not exist
  (404). A wrong password is a security event, and the rate limits bound the attempts."
  (:require
   [auto-core.web.domain.js-errors    :as js-rules]
   [auto-core.web.ops.stats-view      :as view]
   [jsonista.core                     :as json]
   [landing.config                    :as config]
   [landing.endpoints.default-handler :as default-handler]
   [landing.js-errors                 :as js-errors]
   [landing.security                  :as security]
   [landing.stats                     :as stats]
   [malli.core                        :as m]))

;; ********************************************************************************
;; JavaScript errors
;; ********************************************************************************

(def max-report-chars
  "A report is a path and a message of 200 characters at most (`LANDING_JS_ERROR_MAX_CHARS`)."
  (config/env-long "LANDING_JS_ERROR_MAX_CHARS" 2048))

(def report-schema
  "What `js/errors.js` sends, and nothing else (socle:REQ-SEC-004): the page's path and the error's message."
  [:map {:closed true}
   ["page"
    [:string {:min 1
              :max 300}]]
   ["message" [:string {:max 1000}]]])

(defn error-name
  "The counter of a reported error: its page, as counted, and its message, on one line, cut short."
  [report]
  (js-rules/error-name stats/counted-name report))

(defn js-error-handler
  [req]
  (let [body (some-> (:body req)
                     slurp)
        report (when (and body (<= (count body) max-report-chars))
                 (try (json/read-value body) (catch Exception _ nil)))]
    (if (m/validate report-schema report)
      (let [error (error-name report)]
        (stats/add! "js-error" error)
        (js-errors/reported! req error)
        {:status 204
         :headers {}})
      (do (security/event! :invalid-input req "js-error")
          {:status 400
           :headers {}}))))

(defn js-error-route
  [prefix]
  [prefix {:post {:handler js-error-handler
                  :no-doc true}}])

;; ********************************************************************************
;; Reserved view
;; ********************************************************************************

(def stats-handler
  (view/handler {:password #(config/env-string "LANDING_STATS_PASSWORD" nil)
                 :counts #(stats/all-counts %)
                 :on-bad-password #(security/event! :stats-auth %)
                 :not-found #(default-handler/not-found %)
                 :realm "Hephaistox"}))

(defn stats-route
  [prefix]
  [prefix {:get {:handler #(stats-handler %)
                 :no-doc true}}])
