(ns landing.endpoints.health
  "The site's real health (REQ-TST-007): `/ping` says the server answers, `/health` says whether the
  services it needs answer too — the database and the mail server. Deploy reads it on the la app before
  promoting a commit (REQ-CHD-007). Each service is `ok`, `failed`, or `not configured` (the la app has no
  mail server); only `failed` makes the answer 503. Nothing else is told: no host, no error text."
  (:require
   [auto-core.log  :as core-log]
   [clojure.string :as str]
   [landing.db     :as db]
   [landing.mail   :as mail]
   [next.jdbc      :as jdbc])
  (:import (java.net InetSocketAddress Socket)))

(def ^:private timeout-ms 2000)

(defn- check
  [service f]
  (try (f)
       :ok
       (catch Exception e
         (core-log/warn (str "health: " service " failed: " (ex-message e)))
         :failed)))

(defn database
  []
  (if (str/blank? db/db-name)
    :not-configured
    (check "database"
           #(with-open [c (jdbc/get-connection db/ds)] (jdbc/execute-one! c ["SELECT 1"])))))

(defn smtp
  "Whether the mail server accepts a connection. Sending a message would prove more, and fill the
  operator's mailbox: connecting is enough to tell it is reachable."
  []
  (let [{:keys [host port user]} mail/smtp-config]
    (if (str/blank? user)
      :not-configured
      (check "smtp"
             #(with-open [s (Socket.)]
                (.connect s (InetSocketAddress. ^String host (int port)) timeout-ms))))))

(defn report
  "`{:status 200|503 :services {…}}` for the services' states."
  [services]
  {:status (if (some #{:failed} (vals services)) 503 200)
   :services services})

(defn health-handler
  [_req]
  (let [{:keys [status services]} (report {:database (database)
                                           :smtp (smtp)})]
    {:status status
     :headers {"Content-Type" "application/json"
               "Cache-Control" "no-store"}
     :body (str "{"
                (str/join ","
                          (map (fn [[k v]]
                                 (format "\"%s\":\"%s\"" (name k) (str/replace (name v) "-" " ")))
                               (sort services)))
                "}")}))

(defn health-route
  [prefix]
  [prefix {:get {:handler health-handler}}])
