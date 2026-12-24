(ns landing.db
  "Connect to local database"
  (:require
   [auto-core.log  :as core-log]
   [clojure.string :as str]
   [landing.clock  :as clock]
   [landing.config :as config]
   [mount.core     :refer [defstate]]
   [next.jdbc      :as jdbc]))

(def db-name (System/getenv "MYSQL_ADDON_DB"))
(def db-host (System/getenv "MYSQL_ADDON_HOST"))
(def db-pwd (System/getenv "MYSQL_ADDON_PASSWORD"))
(def db-port (System/getenv "MYSQL_ADDON_PORT"))
(def db-user (System/getenv "MYSQL_ADDON_USER"))

(def url
  "`sslMode=REQUIRED`: the connection is encrypted or not made at all. Connector/J's default,
  `PREFERRED`, falls back to clear text when TLS fails, and the contact data would then cross the
  network in clear.

  `connectTimeout` (2 s) and `socketTimeout` (3 s) bound a call to the database: a request that
  writes to it ends within 5 seconds, 7 with the slow-down near a rate limit (2 s at most, all limiters
  together), where the server interrupts it anyway (`landing.handler/wrap-request-timeout`), before the
  contact page gives up waiting (8 s, REQ-LND-007). Both are settings (`landing.config`).

  The host is `MYSQL_ADDON_HOST`, which Clever sets; without it, the name Clever gives its add-ons."
  (format "jdbc:mysql://%s:%s/%s?sslMode=REQUIRED&connectTimeout=%d&socketTimeout=%d"
          (or db-host (str db-name "-mysql.services.clever-cloud.com"))
          db-port
          db-name
          (config/env-long "LANDING_DB_CONNECT_TIMEOUT_MS" 2000)
          (config/env-long "LANDING_DB_SOCKET_TIMEOUT_MS" 3000)))

(def ds
  (jdbc/get-datasource {:jdbcUrl url
                        :user db-user
                        :password db-pwd}))

(defn query
  "The INSERT storing one contact-form submission, as a `next.jdbc` parameterized statement —
  `[sql & params]`. Every value is **bound**, never concatenated into the SQL: these fields come
  straight from a public form, and this database is shared with another application's data, so a
  quote escaping its value would reach far beyond the CONTACTS table. The date stored is the site's clock
  (`landing.clock`), not the database's.

  The row is stored as not yet notified (`NOTIFIED` 0) under its submission key `k`: the notification is
  sent next, and marks it (`notified-query`). A row left at 0 — the server stopped first, or the mail
  server refused every attempt — is notified later (`unnotified-query`, socle:REQ-CMP-009)."
  ([company name firstname mail phone] (query company name firstname mail phone nil nil))
  ([company name firstname mail phone message]
   (query company name firstname mail phone message nil))
  ([company name firstname mail phone message k]
   ["INSERT INTO `CONTACTS`(`CREATION`, `COMPANY`, `NAME`, `FIRSTNAME`, `MAIL`, `PHONE`, `MESSAGE`,
                           `NOTIFIED`, `SUBMISSION_KEY`)
    VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?)"
    (java.sql.Timestamp. (clock/now-ms))
    company
    name
    firstname
    mail
    phone
    message
    k]))

(defn late-query
  "The INSERT of a submission the database could not take when it was sent, at `sent-ms` (the site's
  clock): the date stored is that one. It stores nothing when the key `k` is already there: the attempt that
  failed may have reached the database, only its answer being lost."
  [sent-ms {:keys [company name firstname mail phone message]} k]
  ["INSERT INTO `CONTACTS`(`CREATION`, `COMPANY`, `NAME`, `FIRSTNAME`, `MAIL`, `PHONE`, `MESSAGE`,
                           `NOTIFIED`, `SUBMISSION_KEY`)
    SELECT ?, ?, ?, ?, ?, ?, ?, 0, ? FROM DUAL
    WHERE NOT EXISTS (SELECT 1 FROM `CONTACTS` WHERE `SUBMISSION_KEY` = ?)"
   (java.sql.Timestamp. sent-ms)
   company
   name
   firstname
   mail
   phone
   message
   k
   k])

(defn unreachable?
  "Whether `e` says the database does not answer (SQLSTATE class 08, connection exception): the same
  statement may pass later. Any other error would come back."
  [e]
  (and (instance? java.sql.SQLException e)
       (str/starts-with? (str (.getSQLState ^java.sql.SQLException e)) "08")))

(defn notified-query
  "Mark as notified the submission stored under the key `k`."
  [k]
  ["UPDATE `CONTACTS` SET `NOTIFIED` = 1 WHERE `SUBMISSION_KEY` = ? AND `NOTIFIED` = 0" k])

(defn unnotified-query
  "The submissions stored before `before-ms` (the site's clock) whose notification did not leave."
  [before-ms]
  ["SELECT `SUBMISSION_KEY`, `COMPANY`, `NAME`, `FIRSTNAME`, `MAIL`, `PHONE`, `MESSAGE` FROM `CONTACTS`
    WHERE `NOTIFIED` = 0 AND `SUBMISSION_KEY` IS NOT NULL AND `CREATION` < ? ORDER BY `CREATION` LIMIT 50"
   (java.sql.Timestamp. before-ms)])

(defn execute-query
  [ds query]
  (with-open [connection (jdbc/get-connection ds)] (jdbc/execute! connection query)))

(def migrations
  "The schema, as the ordered list of its changes (socle:REQ-CMP-003, socle:REQ-CMP-005). A migration is never
  edited once released: a change is a new one at the end. Each must

   - keep the previous version of the server working, since both run side by side during a deploy:
     it adds, it never drops, renames or narrows (`migrations-test` refuses those words);
   - be safe to run twice (`IF NOT EXISTS`), since two instances may start at once.

  1 creates the contact table. Production has had it for years, so there it does nothing; an empty
  database (the la app) gets it. 2 holds the anonymous counts of `landing.stats`, a total per day: no row
  says anything of a visitor. 3 adds the message a visitor may write; it may be empty, so the previous
  version, which does not write it, keeps working. 4 and 5 let a notification that did not leave be sent
  later (socle:REQ-CMP-009): whether a submission was notified, 1 by default so the rows of the previous version,
  which notifies without marking, are never notified twice; and the key it was sent under."
  [{:id 1
    :description "Contact form submissions"
    :sql
    "CREATE TABLE IF NOT EXISTS `CONTACTS` (
      `ID` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
      `CREATION` DATETIME NOT NULL,
      `COMPANY` VARCHAR(255) NOT NULL,
      `NAME` VARCHAR(255) NOT NULL,
      `FIRSTNAME` VARCHAR(255) NOT NULL,
      `MAIL` VARCHAR(255) NOT NULL,
      `PHONE` VARCHAR(20) NOT NULL,
      KEY `CREATION_IDX` (`CREATION`))"}
   {:id 2
    :description "Anonymous daily counts (landing.stats)"
    :sql
    "CREATE TABLE IF NOT EXISTS `STATS` (
      `DAY` DATE NOT NULL,
      `KIND` VARCHAR(16) NOT NULL,
      `NAME` VARCHAR(255) NOT NULL,
      `COUNT` BIGINT NOT NULL,
      PRIMARY KEY (`DAY`, `KIND`, `NAME`))"}
   {:id 3
    :description "The visitor's message in a contact submission"
    :sql "ALTER TABLE `CONTACTS` ADD COLUMN `MESSAGE` TEXT NULL"
    ;; MySQL has no `ADD COLUMN IF NOT EXISTS`: a second run is told the column exists (1060), which
    ;; is what it wanted
    :already-done-codes #{1060}}
   {:id 4
    :description "Whether the operator was notified of a contact submission"
    :sql "ALTER TABLE `CONTACTS` ADD COLUMN `NOTIFIED` TINYINT NOT NULL DEFAULT 1"
    :already-done-codes #{1060}}
   {:id 5
    :description "The key a contact submission was sent under"
    :sql "ALTER TABLE `CONTACTS` ADD COLUMN `SUBMISSION_KEY` CHAR(36) NULL"
    :already-done-codes #{1060}}])

(def ^:private version-table
  ["CREATE TABLE IF NOT EXISTS `SCHEMA_VERSION` (
      `ID` INT NOT NULL PRIMARY KEY,
      `DESCRIPTION` VARCHAR(255) NOT NULL,
      `APPLIED` DATETIME NOT NULL)"])

(defn pending
  "The migrations not yet applied, in order, given the ids of those that are."
  [applied-ids]
  (remove #(contains? (set applied-ids) (:id %)) (sort-by :id migrations)))

(defn migrate!
  "Bring the database at `ds` to the last version, applying each pending migration in order and
  recording it. Throws if one fails: the server must not start on a schema it does not know."
  [ds]
  (with-open [c (jdbc/get-connection ds)]
    (jdbc/execute! c version-table)
    (let [applied (map :SCHEMA_VERSION/ID (jdbc/execute! c ["SELECT `ID` FROM `SCHEMA_VERSION`"]))]
      (doseq [{:keys [id description sql already-done-codes]} (pending applied)]
        (try (jdbc/execute! c [sql])
             (catch java.sql.SQLException e
               (when-not (contains? already-done-codes (.getErrorCode e)) (throw e))))
        (jdbc/execute!
         c
         ["INSERT IGNORE INTO `SCHEMA_VERSION`(`ID`, `DESCRIPTION`, `APPLIED`) VALUES (?, ?, now())"
          id
          description])
        (core-log/info (str "Database: migration " id " applied - " description)))
      (core-log/info (str "Database: schema at version " (apply max (map :id migrations)))))))

(defn encryption-refused?
  "Whether `e` says the database does not take an encrypted connection."
  [e]
  (boolean (some #(and (instance? java.sql.SQLException %)
                       (re-find #"(?i)\b(ssl|tls)\b" (str (ex-message %))))
                 (take-while some? (iterate ex-cause e)))))

(defn- migrate-encrypted!
  "`migrate!`; a database that refuses to encrypt stops the start with the setting that names it
  (socle:REQ-TST-008)."
  [ds]
  (try (migrate! ds)
       (catch java.sql.SQLException e
         (throw (if (encryption-refused? e)
                  (ex-info
                   "The database refuses an encrypted connection"
                   {:refusal
                    "MYSQL_ADDON_HOST names a database that refuses an encrypted connection (TLS)"}
                   e)
                  e)))))

(defstate schema
          ;; A failure stops the start: the server is declared ready only on a reachable database at the
          ;; right version (socle:REQ-CMP-002). Without a database configured (development), nothing to do.
          :start
          (when db-name (migrate-encrypted! ds) :ready))
