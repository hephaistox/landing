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
   [auto-core.log  :as core-log]
   [clojure.edn    :as edn]
   [clojure.string :as str]))

(defn setting
  "The value of the environment variable `var` read by `parse`, else `default`. `env` is the variables
  map, the process's by default (tests)."
  ([var default parse] (setting (System/getenv) var default parse))
  ([env var default parse]
   (let [raw (get env var)]
     (if (str/blank? raw)
       default
       (try (parse raw)
            (catch Exception _
              (core-log/error (str var " does not parse, its default is used"))
              default))))))

(def ^:private parse-double* #(Double/parseDouble (str/trim %)))
(def ^:private parse-long* #(Long/parseLong (str/trim %)))

(defn env-string [var default] (setting var default str/trim))
(defn env-long [var default] (setting var default parse-long*))

(defn limits-factor [] (setting "LANDING_LIMITS_FACTOR" 1.0 parse-double*))

(defn limits-overrides
  "`{rule-name {:max n :window-ms m}}` read from `LANDING_LIMITS`."
  []
  (setting "LANDING_LIMITS"
           {}
           #(let [m (edn/read-string %)] (if (map? m) m (throw (ex-info "not a map" {}))))))

(defn tune-rules
  "`rules` with each rule's overrides applied, then every `:max` multiplied by `factor` (at least 1)."
  [rules factor overrides]
  (mapv (fn [{:keys [name]
              :as rule}]
          (let [rule (merge rule (select-keys (get overrides name) [:max :window-ms]))]
            (update rule :max #(max 1 (long (Math/round (* factor (double %))))))))
        rules))
