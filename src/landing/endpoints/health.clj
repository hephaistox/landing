(ns landing.endpoints.health
  "The site's real health (socle:REQ-TST-007, `auto-core.web.ops.health`): `/ping` says the server answers, `/health`
  says whether the services it needs answer too — the database and the mail server. Deploy reads it on the
  la app before promoting a commit (socle:REQ-CHD-007). A service
  without its settings (development) is `not configured`."
  (:require
   [auto-core.web.domain.health :as health-rules]
   [auto-core.web.ops.health    :as health]
   [clojure.string              :as str]
   [landing.db                  :as db]
   [landing.mail                :as mail]
   [next.jdbc                   :as jdbc]))

(def ^:private timeout-ms 2000)

(defn database
  []
  (if (str/blank? db/db-name)
    :not-configured
    (health/check "database"
                  #(with-open [c (jdbc/get-connection db/ds)] (jdbc/execute-one! c ["SELECT 1"])))))

(defn smtp
  "Whether the mail server accepts a connection."
  []
  (let [{:keys [host port user]} mail/smtp-config]
    (if (str/blank? user) :not-configured (health/reachable "smtp" host port timeout-ms))))

(def report health-rules/report)

(def ^:private handler
  (health/handler {:database #(database)
                   :smtp #(smtp)}))

(defn health-handler [req] (handler req))

(defn health-route
  [prefix]
  [prefix {:get {:handler health-handler}}])
