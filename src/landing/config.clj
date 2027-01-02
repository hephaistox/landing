(ns landing.config
  "The settings the site reads from its environment (socle:REQ-TST-004, socle:REQ-TST-006): external services,
  limits, delays and number of attempts, so the la app and the tests set them without changing the
  code. Each has a default, the production value; a value that does not parse is logged and replaced
  by its default, never fatal.

  | Variable                           | Default           | What |
  |------------------------------------|-------------------|------|
  | `POSTGRESQL_ADDON_HOST`, `_PORT`…  | set by Clever     | the database, by its direct address when there is one (`landing.db`) |
  | `LANDING_DB_SCHEMA`                | none: refused     | the space of this environment in it: `landing-la`, `landing-prod` |
  | `SMTP_HOST`, `SMTP_PORT`           | ssl0.ovh.net 587  | the mail server (OVH, France), STARTTLS required |
  | `SMTP_USER`, `SMTP_PASSWORD`       | none: no e-mail   | its account |
  | `LANDING_OPERATOR_MAIL`            | the operator's    | who receives notifications and alerts (`landing.mail`) |
  | `LANDING_PORT`                     | 8080              | the port the server listens on |
  | `LANDING_CLOCK_OFFSET_MS`          | 0                 | moves the site's clock, on the la app without an SMTP account (`landing.clock`, `landing.startup`) |
  | `LANDING_REQUEST_TIMEOUT_MS`       | 7000              | a request is interrupted after it (`landing.handler`) |
  | `LANDING_MAX_BODY_BYTES`           | 1 MiB             | longest request body (`landing.web-server`) |
  | `LANDING_MAX_LINE_BYTES`           | 8192              | longest request or header line |
  | `LANDING_MAX_HEADERS_BYTES`        | 16 KiB            | all headers of a request (`landing.handler`) |
  | `LANDING_LIMITS_FACTOR`            | 1                 | multiplies every rate limit |
  | `LANDING_LIMITS`                   | none              | EDN, per rule: `{:contact {:max 5}}` (`landing.limits`) |
  | `LANDING_LIMITS_SLOW_RATIO`…       | auto-core's        | with `_PROOF_RATIO`, `_MAX_DELAY_MS`, `_PROOF_BITS`: slowing down and proof of work near a limit |
  | `LANDING_ALERT_THRESHOLDS`         | none              | EDN, per kind of security event: `{:honeypot {:max 5}}` (`landing.security`) |
  | `LANDING_ALERT_EVERY_MIN`          | 60                | minutes between two security alerts of a kind |
  | `LANDING_FIELD_MAX_CHARS`          | 100               | longest company, name, first name (`landing.endpoints.contact`) |
  | `LANDING_MESSAGE_MAX_CHARS`        | 2000              | longest message |
  | `LANDING_CONTACT_KEY_LIFETIME_MIN` | 60                | a submission key is remembered this long |
  | `LANDING_ACK_INTERVAL_MIN`         | 1440              | minutes between two acknowledgements to one address |
  | `LANDING_ACK_PURGE_PERIOD_MIN`     | 60                | how often the hashes of the addresses acknowledged are purged |
  | `LANDING_NOTIFY_REPLAY_AFTER_MIN`  | 10                | an unnotified submission is notified again after it |
  | `LANDING_NOTIFY_REPLAY_PERIOD_MIN` | 60                | how often they are looked for |
  | `LANDING_CONTACT_WAITING_MAX`      | 100               | submissions kept in memory while the database does not answer |
  | `LANDING_CONTACT_WAITING_PERIOD_S` | 60                | how often their storing is tried again |
  | `LANDING_CONTACT_TIMEOUT_MS`…      | 8000              | with `_RETRIES` (1), `_RETRY_DELAY_MS` (300): the contact page's attempts (`landing.page-settings`) |
  | `LANDING_PREFERENCES_DAYS`         | 365               | a chosen language or display mode is kept this long (`landing.preferences`) |
  | `LANDING_JS_ERRORS_PER_PAGE`       | 3                 | JavaScript errors a page reports |
  | `LANDING_CONTACT_RETENTION_YEARS`  | 3                 | years a contact request is kept (`landing.retention`) |
  | `LANDING_PURGE_PERIOD_MIN`         | 1440              | how often the purge runs |
  | `LANDING_API_DOCS`                 | none: no docs     | `true`: serve the API documentation, on the la app only (`landing.handler`) |
  | `LANDING_DB_CONNECT_TIMEOUT_S`     | 2                 | connecting to the database |
  | `LANDING_DB_SOCKET_TIMEOUT_S`      | 3                 | waiting for its answer |
  | `LANDING_MAIL_MAX_RETRIES`         | 5                 | attempts after a failed e-mail |
  | `LANDING_MAIL_RETRY_BASE_MS`       | 3000              | first delay between them, then doubled |
  | `LANDING_STATS_PASSWORD`           | none: no view     | password of the reserved view `/stats` |
  | `LANDING_STATS_FLUSH_S`            | 60                | the counts are added to the database this often |
  | `LANDING_CSP_REPORT_MAX_CHARS`     | 8192              | longest CSP report read |
  | `LANDING_JS_ERROR_MAX_CHARS`       | 2048              | longest JavaScript error report read |
  | `LANDING_JS_ERROR_MAX_PER_HOUR`    | 50                | JavaScript errors in the window before a mail (`landing.js-errors`) |
  | `LANDING_JS_ERROR_WINDOW_MIN`      | 60                | that window |
  | `LANDING_JS_ERROR_MAX_NEW`         | 10                | « new error » mails in that window at most |
  | `LANDING_VIGIE_TOKEN`              | none: no vigie    | secret the vigie sends (`X-Vigie-Token`), one per app |
  | `LANDING_VIGIE_WATCH`              | none: not watched | `true`: alert when the vigie's heartbeat stops (`landing.vigie`) |
  | `LANDING_VIGIE_SILENCE_MIN`        | 5                 | minutes without a heartbeat before that alert |
  | `LANDING_VIGIE_CHECK_S`            | 60                | how often the heartbeat's age is looked at |
  | `LANDING_AVAILABILITY_URL`         | vigie-mesures     | where the availability is read (`landing.availability`) |
  | `LANDING_AVAILABILITY_TARGET`      | 0.995             | the availability aimed at over a month |
  | `LANDING_AVAILABILITY_PERIOD_MIN`  | 1440              | how often it is read again |
  | `LANDING_AVAILABILITY_MAX_RETRIES` | 5                 | a failed reading is tried again, `_RETRY_BASE_MS` (60000) apart, doubled |
  | `LANDING_AVAILABILITY_TIMEOUT_MS`  | 10000             | reading it, with `_CONNECT_TIMEOUT_MS` (5000) to connect |"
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
