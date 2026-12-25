(ns landing.endpoints.csp-report
  "Where browsers send the violations of the Content-Security-Policy (socle:REQ-JRW-002,
  `auto-core.web.ops.csp-report`, which reads a report against a closed schema and keeps of it only the
  directive, the site blocked and the page). Each violation is a security event `:csp-violation`, a report
  that is not one an `:invalid-input` event."
  (:require
   [auto-core.web.ops.csp-report :as csp]
   [landing.config               :as config]
   [landing.security             :as security]))

(def max-report-chars
  "A report is a few hundred characters: anything beyond this is not read (`LANDING_CSP_REPORT_MAX_CHARS`)."
  (config/env-long "LANDING_CSP_REPORT_MAX_CHARS" csp/default-max-chars))

(def csp-report-handler
  (csp/handler {:event! security/event!
                :max-chars max-report-chars}))

(defn csp-report-route
  [prefix]
  [prefix {:post {:handler #(csp-report-handler %)
                  :middleware []
                  :no-doc true}}])
