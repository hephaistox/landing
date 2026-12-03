(ns landing.db
  "Connect to local database"
  (:require
   [next.jdbc :as jdbc]))

(def db-name (System/getenv "MYSQL_ADDON_DB"))
(def db-host (System/getenv "MYSQL_ADDON_HOST"))
(def db-pwd (System/getenv "MYSQL_ADDON_PASSWORD"))
(def db-port (System/getenv "MYSQL_ADDON_PORT"))
(def db-user (System/getenv "MYSQL_ADDON_USER"))

(def url
  "`sslMode=REQUIRED`: the connection is encrypted or not made at all. Connector/J's default,
  `PREFERRED`, falls back to clear text when TLS fails, and the contact data would then cross the
  network in clear."
  (format "jdbc:mysql://%s-mysql.services.clever-cloud.com:%s/%s?sslMode=REQUIRED"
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
