(ns landing.db
  "Connect to local database"
  (:require
   [auto-core.log :as core-log]
   [mount.core    :refer [defstate]]
   [next.jdbc     :as jdbc]))

(def db-name (System/getenv "MYSQL_ADDON_DB"))
(def db-host (System/getenv "MYSQL_ADDON_HOST"))
(def db-pwd (System/getenv "MYSQL_ADDON_PASSWORD"))
(def db-port (System/getenv "MYSQL_ADDON_PORT"))
(def db-user (System/getenv "MYSQL_ADDON_USER"))

(def url
  "`sslMode=REQUIRED`: the connection is encrypted or not made at all. Connector/J's default,
  `PREFERRED`, falls back to clear text when TLS fails, and the contact data would then cross the
  network in clear.

  `connectTimeout` (2 s) and `socketTimeout` (4 s) bound a call to the database: a request that
  writes to it ends within 6 seconds, before the contact page gives up waiting (8 s, REQ-LND-007)."
  (format
   "jdbc:mysql://%s-mysql.services.clever-cloud.com:%s/%s?sslMode=REQUIRED&connectTimeout=2000&socketTimeout=4000"
   db-name
   db-port
   db-name))

(def ds
  (jdbc/get-datasource {:jdbcUrl url
                        :user db-user
                        :password db-pwd}))

(defn query
  "The INSERT storing one contact-form submission, as a `next.jdbc` parameterized statement —
  `[sql & params]`. Every value is **bound**, never concatenated into the SQL: these fields come
  straight from a public form, and this database also holds the Agora accounts, so a quote escaping
  its value would reach far beyond the CONTACTS table."
  [company name firstname mail phone]
  ["INSERT INTO `CONTACTS`(`CREATION`, `COMPANY`, `NAME`, `FIRSTNAME`, `MAIL`, `PHONE`)
    VALUES (now(), ?, ?, ?, ?, ?)"
   company
   name
   firstname
   mail
   phone])

(defn execute-query
  [ds query]
  (with-open [connection (jdbc/get-connection ds)] (jdbc/execute! connection query)))

(def contacts-table
  "The table the contact form writes to, created when missing. Production has had it for years; an
  empty database (the la acceptance app) gets it at its first start. Columns follow the INSERT of
  `query`. A versioned schema, with migrations, is US-034."
  ["CREATE TABLE IF NOT EXISTS `CONTACTS` (
      `ID` BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
      `CREATION` DATETIME NOT NULL,
      `COMPANY` VARCHAR(255) NOT NULL,
      `NAME` VARCHAR(255) NOT NULL,
      `FIRSTNAME` VARCHAR(255) NOT NULL,
      `MAIL` VARCHAR(255) NOT NULL,
      `PHONE` VARCHAR(20) NOT NULL,
      KEY `CREATION_IDX` (`CREATION`))"])

(defstate schema
          :start
          (when db-name
            (try
              (execute-query ds contacts-table)
              (core-log/info "Database: CONTACTS table ready")
              :ready
              (catch Exception e
                (core-log/error-exception e "Database: the CONTACTS table could not be created")))))
