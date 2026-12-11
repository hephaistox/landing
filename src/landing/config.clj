(ns landing.config
  "The settings the site reads from its environment (REQ-TST-004, REQ-TST-006): external services,
  limits, delays and number of attempts, so the la app and the tests set them without changing the
  code. Each has a default, the production value; a value that does not parse is logged and replaced
  by its default, never fatal.

  | Variable                       | Default            | What                                         |
  |--------------------------------|--------------------|----------------------------------------------|
  | `MYSQL_ADDON_HOST`, `_PORT`…   | set by Clever      | the database                                 |
  | `SMTP_HOST`, `SMTP_PORT`       | ssl0.ovh.net 587   | the mail server (OVH, France), TLS           |
  | `SMTP_USER`, `SMTP_PASSWORD`   | none: no e-mail    | its account                                  |
  | `LANDING_LIMITS_FACTOR`        | 1                  | multiplies every rate limit                  |
  | `LANDING_LIMITS`               | none               | EDN, per rule: `{:contact {:max 5}}`          |
  | `LANDING_ALERT_THRESHOLDS`     | none               | EDN, per kind of security event: `{:honeypot {:max 5}}` (`landing.security`) |
  | `LANDING_CONTACT_RETENTION_YEARS`| 3                | years a contact request is kept (`landing.retention`) |
  | `LANDING_API_DOCS`             | none: no docs      | `true`: serve the API documentation, on the la app only (`landing.handler`) |
  | `LANDING_DB_CONNECT_TIMEOUT_MS`| 2000               | connecting to the database                   |
  | `LANDING_DB_SOCKET_TIMEOUT_MS` | 3000               | waiting for its answer                       |
  | `LANDING_MAIL_MAX_RETRIES`     | 5                  | attempts after a failed e-mail               |
  | `LANDING_MAIL_RETRY_BASE_MS`   | 3000               | first delay between them, then doubled       |
  | `LANDING_STATS_PASSWORD`       | none: no view      | password of the reserved view `/stats`       |
  | `LANDING_VIGIE_TOKEN`          | none: no vigie     | secret the vigie sends (`X-Vigie-Token`)     |
  | `LANDING_VIGIE_WATCH`          | none: not watched  | `true`: alert when the vigie's heartbeat stops (`landing.vigie`) |
  | `LANDING_VIGIE_SILENCE_MIN`    | 5                  | minutes without a heartbeat before that alert |
  | `LANDING_JS_ERROR_MAX_PER_HOUR`| 50                 | JavaScript errors in an hour before a mail (`landing.js-errors`) |"
  (:require
   [auto-core.env-var :as settings]
   [clojure.string    :as str]))

(def setting
  "The value of an environment variable, else its default (`auto-core.env-var/setting`)."
  settings/setting)

(defn env-string [var default] (settings/setting var default str/trim))
(defn env-long [var default] (settings/setting var default settings/parse-long*))
(defn env-double [var default] (settings/setting var default settings/parse-double*))

(defn limits-factor [] (settings/setting "LANDING_LIMITS_FACTOR" 1.0 settings/parse-double*))

(defn limits-overrides
  "`{rule-name {:max n :window-ms m}}` read from `LANDING_LIMITS`."
  []
  (settings/setting "LANDING_LIMITS" {} settings/parse-edn-map))

(defn alert-thresholds-overrides
  "`{kind {:max n :window-ms m}}` read from `LANDING_ALERT_THRESHOLDS`."
  []
  (settings/setting "LANDING_ALERT_THRESHOLDS" {} settings/parse-edn-map))
