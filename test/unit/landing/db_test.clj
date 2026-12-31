(ns landing.db-test
  "On a real PostgreSQL, started for the tests in a temporary directory: no Docker, no installation."
  (:require
   [clojure.string    :as str]
   [clojure.test      :refer [deftest is testing use-fixtures]]
   [landing.clock]
   [landing.db        :as sut]
   [landing.retention :as retention]
   [landing.stats     :as stats]
   [next.jdbc         :as jdbc])
  (:import (io.zonky.test.db.postgres.embedded EmbeddedPostgres)
           (org.postgresql.util PSQLException)))

(def ^:private schema "landing-test")

(def ^:dynamic *server* nil)
(def ^:dynamic *ds* nil)

(defn- in-schema
  "A datasource whose connections are in the space `schema`, as `sut/jdbc-url` makes them, but for the
  encryption this server does not offer."
  [schema]
  (jdbc/get-datasource {:jdbcUrl (str/replace (sut/jdbc-url {:host "localhost"
                                                             :port (.getPort ^EmbeddedPostgres
                                                                             *server*)
                                                             :database "postgres"
                                                             :schema schema})
                                              "sslmode=require"
                                              "sslmode=disable")
                        :user "postgres"
                        :password "postgres"}))

(use-fixtures :once
              (fn [tests]
                (with-open [server (EmbeddedPostgres/start)]
                  (binding [*server* server]
                    (binding [*ds* (in-schema schema)]
                      (sut/migrate! *ds* schema)
                      (tests))))))

(use-fixtures :each (fn [test] (jdbc/execute! *ds* ["TRUNCATE contacts, stats"]) (test)))

(def ^:private now-ms 1764936000000)
(def ^:private hour-ms 3600000)

(def ^:private fields
  {:company "O'Brien & Co"
   :name "D'Arcy"
   :firstname "Zoë"
   :mail "zoe@example.org"
   :phone "0601020304"
   :message nil})

(defn- contacts [] (jdbc/execute! *ds* ["SELECT * FROM contacts ORDER BY id"]))

(defn- store!
  [k]
  (with-redefs [landing.clock/now-ms (constantly now-ms)]
    (sut/execute-query *ds*
                       (sut/query "O'Brien & Co"
                                  "D'Arcy" "Zoë"
                                  "zoe@example.org" "0601020304"
                                  "Bonjour\u0000'); --" k))))

(deftest migrations-test
  (testing "numbered from 1, without gap or repeat"
    (is (= (range 1 (inc (count sut/migrations))) (map :id sut/migrations))))
  (testing
    "each keeps the previous version of the server working: it adds, never removes or narrows"
    (doseq [{:keys [id statements]} sut/migrations
            sql statements]
      (is (not (re-find #"(?i)\b(DROP|RENAME|TRUNCATE|DELETE|TYPE)\b" sql))
          (str "migration " id)))))

(deftest pending-migrations-test
  (is (= (map :id sut/migrations) (map :id (sut/pending []))) "an empty database gets them all")
  (is (empty? (sut/pending (map :id sut/migrations))) "an up-to-date one, none"))

(deftest each-environment-is-in-its-space-test
  (testing "the tables are in the space, none in the one every client falls in by default"
    (is (= #{"contacts" "stats" "schema_version"}
           (into #{}
                 (map :pg_tables/tablename)
                 (jdbc/execute! *ds*
                                ["SELECT tablename FROM pg_tables WHERE schemaname = ?" schema]))))
    (is (empty? (jdbc/execute! *ds*
                               ["SELECT tablename FROM pg_tables WHERE schemaname = 'public'"]))))
  (testing "run again, nothing is applied twice"
    (sut/migrate! *ds* schema)
    (is (= (count sut/migrations)
           (:n (jdbc/execute-one! *ds* ["SELECT count(*) AS n FROM schema_version"])))))
  (testing "two servers that start together on an empty space"
    (let [ds (in-schema "landing-two")]
      (run! deref (mapv (fn [_] (future (sut/migrate! ds "landing-two"))) (range 2)))
      (is (= (count sut/migrations)
             (:n (jdbc/execute-one! ds ["SELECT count(*) AS n FROM schema_version"]))))
      (store! "k1")
      (is (empty? (jdbc/execute! ds ["SELECT id FROM contacts"]))
          "what one space stores is not in the other")))
  (testing "connections that are elsewhere are refused"
    (is (re-find #"LANDING_DB_SCHEMA"
                 (try (sut/migrate! *ds* "landing-other")
                      ""
                      (catch clojure.lang.ExceptionInfo e (:refusal (ex-data e))))))))

(deftest a-space-that-is-not-landings-is-refused-test
  (doseq [name [nil "" "public" "la" "production" "agora-la" "landing-" "landing-a\"; --"]]
    (is (re-find #"LANDING_DB_SCHEMA"
                 (try (sut/check-schema! name)
                      ""
                      (catch clojure.lang.ExceptionInfo e (:refusal (ex-data e)))))
        (pr-str name)))
  (is (nil? (sut/check-schema! "landing-la")))
  (is (nil? (sut/check-schema! "landing-prod"))))

(deftest the-direct-address-is-taken-first-test
  (let [env {"POSTGRESQL_ADDON_HOST" "proxy"
             "POSTGRESQL_ADDON_PORT" "1"
             "POSTGRESQL_ADDON_DB" "db"}]
    (is (= ["proxy" "1"] ((juxt :host :port) (sut/settings env))))
    (is (= ["direct" "2"]
           ((juxt :host :port)
            (sut/settings (assoc env
                                 "POSTGRESQL_ADDON_DIRECT_HOST" "direct"
                                 "POSTGRESQL_ADDON_DIRECT_PORT" "2")))))))

(deftest a-contact-request-is-stored-then-notified-test
  (store! "k1")
  (let [[row & others] (contacts)]
    (is (empty? others))
    (is (= {:company "O'Brien & Co"
            :firstname "Zoë"
            :message "Bonjour'); --"
            :notified false
            :submission_key "k1"}
           (-> (update-keys row (comp keyword name))
               (select-keys [:company :firstname :message :notified :submission_key])))
        "bound, without the character PostgreSQL refuses")
    (is (= now-ms (.getTime ^java.sql.Timestamp (:contacts/creation row))) "the site's clock"))
  (testing "it waits for its notification, once old enough"
    (is (empty? (sut/execute-query *ds* (sut/unnotified-query now-ms))))
    (is (= ["k1"]
           (map :contacts/submission_key
                (sut/execute-query *ds* (sut/unnotified-query (inc now-ms)))))))
  (testing "marked, it waits no more"
    (sut/execute-query *ds* (sut/notified-query "k1"))
    (is (empty? (sut/execute-query *ds* (sut/unnotified-query (inc now-ms)))))))

(deftest a-late-request-is-stored-once-under-the-date-it-was-sent-test
  (dotimes [_ 2] (sut/execute-query *ds* (sut/late-query (- now-ms hour-ms) fields "k2")))
  (is (= [(- now-ms hour-ms)]
         (map #(.getTime ^java.sql.Timestamp (:contacts/creation %)) (contacts)))))

(deftest the-purge-erases-only-what-is-too-old-test
  (let [four-years-ago (- now-ms (* 4 365 24 hour-ms))]
    (sut/execute-query *ds* (sut/late-query four-years-ago fields "old"))
    (store! "new")
    (is (= 1
           (:next.jdbc/update-count (first (sut/execute-query *ds*
                                                              (retention/purge-query now-ms 3))))))
    (is (= ["new"] (map :contacts/submission_key (contacts))))))

(deftest the-counts-add-up-in-the-database-test
  (let [before @stats/counts]
    (try (with-redefs [sut/ds *ds*
                       sut/db-name "postgres"
                       landing.clock/now-ms (constantly now-ms)]
           (reset! stats/counts {})
           (dotimes [_ 2]
             (stats/add! "view" "/fr/index.html" 3)
             (stats/flush!))
           (is (empty? @stats/counts))
           (is (= 6 (stats/stored-count (stats/day now-ms) "view" "/fr/index.html")))
           (is (= {[(stats/day now-ms) "view" "/fr/index.html"] 6} (stats/stored 1)))
           (is (= 0 (stats/stored-count (stats/day now-ms) "view" "/none"))))
         (finally (reset! stats/counts before)))))

(deftest a-passing-failure-is-told-from-a-lasting-one-test
  (testing "a database that does not answer may answer later"
    (is (sut/unreachable? (try (jdbc/get-connection
                                "jdbc:postgresql://localhost:1/x?user=x&connectTimeout=1")
                               (catch PSQLException e e))))
    (is (sut/unreachable? (java.sql.SQLException. "too many clients" "53300")))
    (is (sut/unreachable? (java.sql.SQLException. "starting up" "57P03"))))
  (testing "a wrong statement will not"
    (is (not (sut/unreachable? (try (jdbc/execute! *ds* ["NOT SQL"]) (catch PSQLException e e))))))
  (testing "nor will a database without encryption, which is refused"
    (let [e (try (jdbc/get-connection (sut/jdbc-url {:host "localhost"
                                                     :port (.getPort ^EmbeddedPostgres *server*)
                                                     :database "postgres"
                                                     :schema schema})
                                      "postgres"
                                      "postgres")
                 (catch PSQLException e e))]
      (is (sut/encryption-refused? e))
      (is (not (sut/unreachable? e))))))
