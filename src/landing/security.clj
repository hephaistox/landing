(ns landing.security
  "Landing's security events (REQ-SEC-013, REQ-JRN-011 of the socle, `auto-web.ops.security-events`): its
  thresholds (REQ-LND-010), and the alert sent by e-mail to the operator."
  (:require
   [auto-web.ops.security-events :as sec]
   [landing.clock                :as clock]
   [landing.config               :as config]
   [landing.mail                 :as mail]))

(def default-thresholds
  "Events of a kind over `window-ms` beyond which the operator is alerted (REQ-LND-010). Set well above
  what visitors and ordinary robots cause: an alert means an attack, not noise."
  {:rate-limit {:max 200
                :window-ms (* 10 60 1000)}
   :invalid-input {:max 100
                   :window-ms (* 10 60 1000)}
   :honeypot {:max 20
              :window-ms (* 10 60 1000)}
   :cross-site-write {:max 20
                      :window-ms (* 10 60 1000)}
   :oversized-request {:max 50
                       :window-ms (* 10 60 1000)}
   :csp-violation {:max 100
                   :window-ms (* 10 60 1000)}
   ;; a wrong password on the reserved view of the counts: the operator mistypes it once or twice
   :stats-auth {:max 10
                :window-ms (* 10 60 1000)}})

(defn tuned
  "`defaults` as `overrides` adjust them, kind by kind: `{:honeypot {:max 2}}` changes that maximum and
  nothing else. A kind `defaults` does not have is ignored: a threshold is not invented by a setting."
  [defaults overrides]
  (reduce-kv (fn [m kind v] (if (and (contains? m kind) (map? v)) (update m kind merge v) m))
             defaults
             overrides))

(def thresholds
  "The thresholds in force: `default-thresholds` as `LANDING_ALERT_THRESHOLDS` adjusts them (REQ-TST-006)."
  (tuned default-thresholds (config/alert-thresholds-overrides)))

(defonce tracker
  (sec/tracker {:thresholds thresholds
                :clock #(clock/now-ms)
                :alert! (fn [subject text] (mail/send! subject text))}))

(defn source-hash [ip] (sec/source-hash tracker ip))
(defn event-count [kind] (sec/event-count tracker kind))

(defn event!
  "Log a security event of `kind` (a key of `thresholds`) caused by `req`, count it, and alert the
  operator if the count passes its threshold."
  ([kind req] (sec/event! tracker kind req nil))
  ([kind req detail] (sec/event! tracker kind req detail)))

(defn wrap-security-events
  "Record the refusals the guards answer with: oversized request (413, 431). A rate-limit refusal is
  recorded by `landing.limits`, which knows the rule."
  [handler]
  (sec/wrap-security-events handler tracker))
