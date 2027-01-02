(ns landing.stats
  "Anonymous counts of what the site serves (socle:REQ-JRN-002, socle:REQ-JRW-001, socle:REQ-JRW-003, socle:REQ-JRW-004,
  `auto-core.web.ops.stats`, which tells the kinds counted). Landing says what a name is — a page it publishes,
  one of its entry points, or one of a few groups: `(fichiers)` for the other static files, `(inconnu)` for
  anything else — and stores the counts in its `STATS` table, every minute."
  (:require
   [auto-core.log               :as core-log]
   [auto-core.web.domain.counts :as counts-rules]
   [auto-core.web.middleware    :refer [exception-trace]]
   [auto-core.web.ops.stats     :as st]
   [landing.clock               :as clock]
   [landing.config              :as config]
   [landing.db                  :as db]
   [landing.language            :as language]
   [landing.published           :as published]
   [landing.vigie-id            :as vigie-id]
   [mount.core                  :refer [defstate]]
   [next.jdbc                   :as jdbc])
  (:import (java.util.concurrent Executors ScheduledExecutorService TimeUnit)))

(def entry-points
  "The entry points counted under their own name."
  (into #{"/" "/contact" "/ping" "/health" "/csp-report" "/js-error" "/version" "/stats" "/vigie"
          "/api" "/preferences"}
        (map #(str "/" %))
        language/languages))

(def bot? counts-rules/bot?)
(def referrer-domain counts-rules/referrer-domain)
(def day counts-rules/day)

(defn page? [uri] (boolean (and uri (re-find #"\.html$" uri) (published/published? uri))))

(defn counted-name
  "The name `uri` is counted under."
  [uri]
  (cond
    (nil? uri) "(inconnu)"
    (page? uri) uri
    (contains? entry-points uri) uri
    (.startsWith ^String uri "/api/") "/api"
    (.startsWith ^String uri "/articles/") "/articles/*"
    (published/published? uri) "(fichiers)"
    :else "(inconnu)"))

(defonce counts (atom {}))

(defn add!
  "Add `n` to the counter `[kind name]` of today."
  ([kind name] (add! kind name 1))
  ([kind name n] (st/add! counts (clock/now-ms) kind name n)))

(defn record!
  "Count one response; the vigie's requests are those that carry its token (`landing.vigie-id`)."
  [req status ms]
  (st/record! counts
              (clock/now-ms)
              {:counted-name counted-name
               :page? page?
               :monitor? vigie-id/vigie-request?}
              req
              status
              ms))

(defn record-security!
  "Count a security event of `kind` caused by `req`: by kind, and by page or entry point (socle:REQ-JRN-012). The
  tracker of `landing.security` calls it for each event."
  [kind req]
  (st/record-security! counts (clock/now-ms) {:counted-name counted-name} kind req))

(defn wrap-stats
  "Count every response (socle:REQ-JRN-002): the reserved view's own and the rate limits' refusals too."
  [handler]
  (st/wrap-stats handler record! (constantly false)))

;; ********************************************************************************
;; Stored counts
;; ********************************************************************************

(def upsert-sql
  "INSERT INTO stats (day, kind, name, count) VALUES (?::date, ?, ?, ?)
   ON CONFLICT (day, kind, name) DO UPDATE SET count = stats.count + excluded.count")

(defn- store!
  [taken]
  (with-open [c (jdbc/get-connection db/ds)]
    (jdbc/execute-batch! c upsert-sql (mapv (fn [[[d k n] v]] [d k n v]) taken) {})))

(defn flush!
  "Add the counts kept in memory to the database, and forget them; put them back if the database does
  not answer, for the next flush. Without a database (development, tests) they stay in memory."
  []
  (when db/db-name (st/flush! counts store!)))

(defn stored
  "`{[day kind name] count}` from the database, the last `days` days."
  [days]
  (if db/db-name
    (try (->> (db/execute-query db/ds
                                ["SELECT day, kind, name, count FROM stats WHERE day >= ?::date"
                                 (day (- (clock/now-ms) (* (dec days) 24 3600 1000)))])
              (into {}
                    (map (fn [r] [[(str (:stats/day r)) (:stats/kind r) (:stats/name r)]
                                  (:stats/count r)]))))
         (catch Exception e (core-log/warn (str "stats: not read: " (exception-trace e))) {}))
    {}))

(defn stored-count
  "The count of `[kind name]` the database holds for `day`, 0 when none or without a database."
  [day kind name]
  (if db/db-name
    (try (or (some-> (db/execute-query
                      db/ds
                      ["SELECT count FROM stats WHERE day = ?::date AND kind = ? AND name = ?"
                       day
                       kind
                       name])
                     first
                     :stats/count)
             0)
         (catch Exception e (core-log/warn (str "stats: not read: " (exception-trace e))) 0))
    0))

(defn all-counts
  "What the database holds for the last `days` days, plus what is still in memory."
  [days]
  (merge-with + (stored days) @counts))

(defstate flush-schedule
          :start (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                   (.scheduleAtFixedRate ^Runnable #(try (flush!) (catch Throwable _ nil))
                                         (config/env-long "LANDING_STATS_FLUSH_S" 60)
                                         (config/env-long "LANDING_STATS_FLUSH_S" 60)
                                         TimeUnit/SECONDS))
          :stop (do (some-> ^ScheduledExecutorService flush-schedule
                            .shutdownNow)
                    (flush!)))
