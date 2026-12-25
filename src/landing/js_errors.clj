(ns landing.js-errors
  "The operator is told by e-mail of the JavaScript errors the visitors' browsers report (REQ-LND-016,
  `auto-core.web.ops.js-errors` of socle:REQ-JRW-005): a new error once a day, many errors — more than
  `LANDING_JS_ERROR_MAX_PER_HOUR`, 50 by default, in an hour — at most once an hour. An error already counted
  today in the database (before a restart) is not new."
  (:require
   [auto-core.web.ops.js-errors :as js]
   [landing.clock               :as clock]
   [landing.config              :as config]
   [landing.mail                :as mail]
   [landing.stats               :as stats]
   [landing.vigie-id            :as vigie-id]))

(defn max-per-hour [] (config/env-long "LANDING_JS_ERROR_MAX_PER_HOUR" 50))

(defn window-ms
  "The span of the « many errors » count: an hour, or `LANDING_JS_ERROR_WINDOW_MIN` minutes."
  []
  (* 60000 (config/env-long "LANDING_JS_ERROR_WINDOW_MIN" 60)))

(defn max-new-per-hour
  "« New error » alerts in that span at most: 10, or `LANDING_JS_ERROR_MAX_NEW`."
  []
  (config/env-long "LANDING_JS_ERROR_MAX_NEW" 10))

(defonce watcher
  (js/watcher {:max-per-hour #(max-per-hour)
               :window-ms #(window-ms)
               :max-new-per-hour #(max-new-per-hour)
               :counted-today? (fn [day error] (pos? (stats/stored-count day "js-error" error)))
               :alert! (fn [subject text] (mail/send! subject text))
               :monitor? vigie-id/vigie-request?
               :clock #(clock/now-ms)
               :signature "hephaistox.fr"}))

(def state (:state watcher))

(defn reported!
  "`error` (page — message) was reported by `req`: mail the operator if it calls for it."
  [req error]
  (js/reported! watcher req error))
