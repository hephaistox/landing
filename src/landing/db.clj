(ns landing.db
  "The PostgreSQL database: its connection, its schema and the contact requests. One database serves the
  sites of Hephaistox; each environment of each has its own space in it, a PostgreSQL schema."
  (:require
   [auto-core.log  :as core-log]
   [clojure.string :as str]
   [landing.clock  :as clock]
   [landing.config :as config]
   [mount.core     :refer [defstate]]
   [next.jdbc      :as jdbc]))

(defn settings
  "The database Clever's add-on declares in `env`. Its direct address is taken when there is one: a proxy may
  give a connection, and the space it is in, to another client."
  ([] (settings (System/getenv)))
  ([env]
   (let [setting #(not-empty (get env %))
         direct (setting "POSTGRESQL_ADDON_DIRECT_HOST")]
     {:host (or direct (setting "POSTGRESQL_ADDON_HOST"))
      :port (setting (if direct "POSTGRESQL_ADDON_DIRECT_PORT" "POSTGRESQL_ADDON_PORT"))
      :database (setting "POSTGRESQL_ADDON_DB")
      :user (setting "POSTGRESQL_ADDON_USER")
      :password (setting "POSTGRESQL_ADDON_PASSWORD")
      :schema (setting "LANDING_DB_SCHEMA")})))

(def db-name
  "The database, nil when none is configured (development, tests)."
  (:database (settings)))

(defn jdbc-url
  "`sslmode=require`: the connection is encrypted or not made at all.

  `connectTimeout` (2 s) and `socketTimeout` (3 s) bound a call to the database: a request that
  writes to it ends within 5 seconds, 7 with the slow-down near a rate limit (2 s at most, all limiters
  together), where the server interrupts it anyway (`landing.handler/wrap-request-timeout`), before the
  contact page gives up waiting (8 s, REQ-LND-007). Both are settings (`landing.config`).

  `currentSchema`: every connection is in the space of this environment, the only place that names it."
  [{:keys [host port database schema]}]
  (format
   "jdbc:postgresql://%s:%s/%s?sslmode=require&currentSchema=%s&connectTimeout=%d&socketTimeout=%d&ApplicationName=landing"
   host
   port
   database
   schema
   (config/env-long "LANDING_DB_CONNECT_TIMEOUT_S" 2)
   (config/env-long "LANDING_DB_SOCKET_TIMEOUT_S" 3)))

(def ds
  (let [{:keys [user password]
         :as s}
        (settings)]
    (jdbc/get-datasource {:jdbcUrl (jdbc-url s)
                          :user user
                          :password password})))

(defn- storable
  "`s` without the character 0, the only one PostgreSQL refuses in a text."
  [s]
  (some-> s
          (str/replace "\u0000" "")))

(defn query
  "The INSERT storing one contact-form submission, as a `next.jdbc` parameterized statement —
  `[sql & params]`. Every value is **bound**, never concatenated into the SQL: these fields come
  straight from a public form, and this database is shared with another application's data, so a
  quote escaping its value would reach far beyond the contacts table. The date stored is the site's clock
  (`landing.clock`), not the database's.

  The row is stored as not yet notified (`notified` false) under its submission key `k`: the notification is
  sent next, and marks it (`notified-query`). A row left so — the server stopped first, or the mail
  server refused every attempt — is notified later (`unnotified-query`, socle:REQ-CMP-009)."
  ([company name firstname mail phone] (query company name firstname mail phone nil nil))
  ([company name firstname mail phone message]
   (query company name firstname mail phone message nil))
  ([company name firstname mail phone message k]
   ["INSERT INTO contacts (creation, company, name, firstname, mail, phone, message, notified,
                           submission_key)
    VALUES (?, ?, ?, ?, ?, ?, ?, false, ?)"
    (java.sql.Timestamp. (clock/now-ms))
    (storable company)
    (storable name)
    (storable firstname)
    (storable mail)
    phone
    (storable message)
    k]))

(defn late-query
  "The INSERT of a submission the database could not take when it was sent, at `sent-ms` (the site's
  clock): the date stored is that one. It stores nothing when the key `k` is already there: the attempt that
  failed may have reached the database, only its answer being lost."
  [sent-ms {:keys [company name firstname mail phone message]} k]
  ["INSERT INTO contacts (creation, company, name, firstname, mail, phone, message, notified,
                          submission_key)
    SELECT ?::timestamptz, ?, ?, ?, ?, ?, ?, false, ?
    WHERE NOT EXISTS (SELECT 1 FROM contacts WHERE submission_key = ?)"
   (java.sql.Timestamp. sent-ms)
   (storable company)
   (storable name)
   (storable firstname)
   (storable mail)
   phone
   (storable message)
   k
   k])

(defn- causes [e] (take-while some? (iterate ex-cause e)))

(defn encryption-refused?
  "Whether `e` says the database does not take an encrypted connection."
  [e]
  (boolean (some #(and (instance? java.sql.SQLException %)
                       (re-find #"(?i)\b(ssl|tls)\b" (str (ex-message %))))
                 (causes e))))

(defn unreachable?
  "Whether `e` says the database may answer a little later: it cannot be reached (SQLSTATE class 08), has no
  connection left (53), or is starting or stopping (57P). Any other error would come back, and so would a
  refusal to encrypt."
  [e]
  (and (instance? java.sql.SQLException e)
       (not (encryption-refused? e))
       (boolean (re-find #"^(08|53|57P)" (str (.getSQLState ^java.sql.SQLException e))))))

(defn notified-query
  "Mark as notified the submission stored under the key `k`."
  [k]
  ["UPDATE contacts SET notified = true WHERE submission_key = ? AND NOT notified" k])

(defn unnotified-query
  "The submissions stored before `before-ms` (the site's clock) whose notification did not leave."
  [before-ms]
  ["SELECT submission_key, company, name, firstname, mail, phone, message FROM contacts
    WHERE NOT notified AND submission_key IS NOT NULL AND creation < ? ORDER BY creation LIMIT 50"
   (java.sql.Timestamp. before-ms)])

(defn execute-query
  [ds query]
  (with-open [connection (jdbc/get-connection ds)] (jdbc/execute! connection query)))

(def migrations
  "The schema, as the ordered list of its changes (socle:REQ-CMP-003, socle:REQ-CMP-005). A migration is never
  edited once released: a change is a new one at the end. Each keeps the previous version of the server
  working, since both run side by side during a deploy: it adds, it never drops, renames or narrows
  (`migrations-test` refuses those words).

  1 creates the contact requests, `notified` telling whether the operator was told of one (socle:REQ-CMP-009)
  and `submission_key` the key it was sent under. 2 holds the anonymous counts of `landing.stats`, a total per
  day: no row says anything of a visitor."
  [{:id 1
    :description "Contact form submissions"
    :statements
    ["CREATE TABLE contacts (
      id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
      creation timestamptz NOT NULL,
      company text NOT NULL,
      name text NOT NULL,
      firstname text NOT NULL,
      mail text NOT NULL,
      phone text NOT NULL,
      message text,
      notified boolean NOT NULL,
      submission_key text)"
     "CREATE INDEX contacts_creation ON contacts (creation)"]}
   {:id 2
    :description "Anonymous daily counts (landing.stats)"
    :statements
    ["CREATE TABLE stats (
      day date NOT NULL,
      kind text NOT NULL,
      name text NOT NULL,
      count bigint NOT NULL,
      PRIMARY KEY (day, kind, name))"]}])

(defn pending
  "The migrations not yet applied, in order, given the ids of those that are."
  [applied-ids]
  (remove #(contains? (set applied-ids) (:id %)) (sort-by :id migrations)))

(defn check-schema!
  "Throws, naming the setting, unless `schema` is a space of landing: `landing-la`, `landing-prod`. The
  database is shared with other applications: a setting forgotten, or copied from one of them, would write
  among their tables."
  [schema]
  (when-not (re-matches #"landing-[a-z0-9-]{1,50}" (str schema))
    (let [refusal
          "LANDING_DB_SCHEMA must name the space of this environment: landing-la or landing-prod"]
      (throw (ex-info refusal {:refusal refusal})))))

(def ^:private migration-lock
  "Held while the schema changes: two servers may start at once. The locks are those of the whole database:
  each application has its own number."
  7241002)

(defn migrate!
  "Bring the space `schema` of the database at `ds`, created when it is not there, to the last version, in one
  transaction: every pending migration is applied, or none. Throws if one fails: the server must not start on
  a schema it does not know. Throws before touching a table when the connections are not in that space."
  [ds schema]
  (check-schema! schema)
  (jdbc/with-transaction
   [tx ds]
   (jdbc/execute! tx ["SELECT pg_advisory_xact_lock(?)" migration-lock])
   ;; its name is checked above: a statement takes no parameter there
   (jdbc/execute! tx [(str "CREATE SCHEMA IF NOT EXISTS \"" schema "\"")])
   (when (not= schema (:schema (jdbc/execute-one! tx ["SELECT current_schema() AS schema"])))
     (let [refusal "The connections are not in the space LANDING_DB_SCHEMA names"]
       (throw (ex-info refusal {:refusal refusal}))))
   (jdbc/execute!
    tx
    ["CREATE TABLE IF NOT EXISTS schema_version (
        id int PRIMARY KEY,
        description text NOT NULL,
        applied timestamptz NOT NULL DEFAULT now())"])
   (let [applied (map :schema_version/id (jdbc/execute! tx ["SELECT id FROM schema_version"]))]
     (doseq [{:keys [id description statements]} (pending applied)]
       (run! #(jdbc/execute! tx [%]) statements)
       (jdbc/execute! tx
                      ["INSERT INTO schema_version (id, description) VALUES (?, ?)" id description])
       (core-log/info (str "Database: migration " id " applied - " description)))))
  (core-log/info (str "Database: schema at version " (apply max (map :id migrations)))))

(defn- migrate-encrypted!
  "`migrate!`; a database that refuses to encrypt stops the start with the setting that names it
  (socle:REQ-TST-008)."
  [ds schema]
  (try (migrate! ds schema)
       (catch java.sql.SQLException e
         (throw
          (if (encryption-refused? e)
            (ex-info
             "The database refuses an encrypted connection"
             {:refusal
              "POSTGRESQL_ADDON_HOST names a database that refuses an encrypted connection (TLS)"}
             e)
            e)))))

(defstate schema
          ;; A failure stops the start: the server is declared ready only on a reachable database at the
          ;; right version (socle:REQ-CMP-002). Without a database configured (development), nothing to do.
          :start
          (when db-name (migrate-encrypted! ds (:schema (settings))) :ready))
