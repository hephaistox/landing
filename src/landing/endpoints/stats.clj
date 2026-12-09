(ns landing.endpoints.stats
  "The JavaScript errors the visitors' browsers report (REQ-JRW-004), and the reserved view of the counts
  (REQ-JRN-012), both from `auto-web.ops`.

  The view's password is `LANDING_STATS_PASSWORD`, set on the host; without it, the view does not exist
  (404). A wrong password is a security event, and the rate limits bound the attempts."
  (:require
   [auto-web.ops.js-errors  :as js]
   [auto-web.ops.stats-view :as view]
   [jsonista.core           :as json]
   [landing.config          :as config]
   [landing.js-errors       :as js-errors]
   [landing.security        :as security]
   [landing.stats           :as stats]))

;; ********************************************************************************
;; JavaScript errors
;; ********************************************************************************

(def max-report-chars 2048)

(defn error-name
  "The counter of a reported error: its page, as counted, and its message, on one line, cut short."
  [report]
  (js/error-name stats/counted-name report))

(defn js-error-handler
  [req]
  (let [body (some-> (:body req)
                     slurp)
        report (when (and body (<= (count body) max-report-chars))
                 (try (json/read-value body) (catch Exception _ nil)))]
    (if (map? report)
      (let [error (error-name report)]
        (stats/add! "js-error" error)
        (js-errors/reported! req error)
        {:status 204
         :headers {}})
      {:status 400
       :headers {}})))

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
                 :realm "Hephaistox"}))

(defn stats-route
  [prefix]
  [prefix {:get {:handler #(stats-handler %)
                 :no-doc true}}])
