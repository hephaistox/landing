(ns landing.stats
  "Anonymous counts of what the site serves (REQ-JRN-002, REQ-JRW-001, REQ-JRW-003, REQ-JRW-004).

  Each response adds to a few counters of the day, kept in memory and added to the `STATS` table every
  minute (`flush!`): no visitor identifier, no address, no cookie, nothing that tells two visits apart.

  | kind       | name                         | counts                                             |
  |------------|------------------------------|----------------------------------------------------|
  | `view`     | page                         | pages a person consulted (a 2xx on a page)         |
  | `bot`      | page or entry point          | requests from a robot (by its User-Agent)          |
  | `vigie`    | page or entry point          | requests from the vigie, the operator's monitor    |
  | `req`      | page or entry point          | every request, robots included                     |
  | `ms`       | page or entry point          | the time they took, in milliseconds (for averages) |
  | `status`   | page or entry point + status | responses by status code                           |
  | `referrer` | domain                       | pages consulted coming from another site           |
  | `js-error` | page + message               | errors the visitors' browsers reported             |

  A name is a page the site publishes, one of its entry points, or one of a few groups (`(fichiers)` for
  the other static files, `(inconnu)` for anything else): what a scanner asks for never becomes a name."
  (:require
   [auto-core.log     :as core-log]
   [clojure.string    :as str]
   [landing.clock     :as clock]
   [landing.db        :as db]
   [landing.published :as published]
   [mount.core        :refer [defstate]]
   [next.jdbc         :as jdbc])
  (:import (java.time Instant ZoneOffset)
           (java.util.concurrent Executors ScheduledExecutorService TimeUnit)))

(def entry-points
  "The entry points counted under their own name."
  #{"/" "/contact" "/ping" "/health" "/csp-report" "/js-error" "/stats" "/api"})

(def max-names
  "Distinct counters kept in memory between two flushes; beyond, a new one is counted as `(autres)`."
  5000)

(def ^:private bot-re
  #"(?i)bot|crawl|spider|slurp|scrape|fetch|monitor|curl|wget|python|java/|go-http|okhttp|axios|headless|lighthouse|preview|facebookexternalhit|embedly|whatsapp")

(defn bot?
  "Whether a User-Agent is a robot's: one that names itself so, or a tool rather than a browser. No
  User-Agent at all is a robot too."
  [user-agent]
  (or (str/blank? user-agent) (boolean (re-find bot-re user-agent))))

(defn page? [uri] (boolean (and uri (re-find #"\.html$" uri) (published/published? uri))))

(defn counted-name
  "The name `uri` is counted under."
  [uri]
  (cond
    (nil? uri) "(inconnu)"
    (page? uri) uri
    (contains? entry-points uri) uri
    (str/starts-with? uri "/api/") "/api"
    (str/starts-with? uri "/articles/") "/articles/*"
    (published/published? uri) "(fichiers)"
    :else "(inconnu)"))

(defn referrer-domain
  "The domain of `referer` when it is another site's, without `www.`; nil for the site itself or an
  unreadable value. Only the domain is kept: the rest of the address can say who the visitor is."
  [referer host]
  (when-let [[_ domain] (and referer (re-find #"^https?://([^/:?#]+)" referer))]
    (let [domain (str/replace (str/lower-case domain) #"^www\." "")
          own (some-> host
                      str/lower-case
                      (str/replace #":\d+$" "")
                      (str/replace #"^www\." ""))]
      (when (and (not= domain own) (re-matches #"[a-z0-9.-]{1,100}" domain)) domain))))

(defn day
  "The day of `ms`, in UTC, as `yyyy-mm-dd`."
  [ms]
  (str (.toLocalDate (.atOffset (Instant/ofEpochMilli ms) ZoneOffset/UTC))))

(defonce counts (atom {}))

(defn add!
  "Add `n` to the counter `[kind name]` of today."
  ([kind name] (add! kind name 1))
  ([kind name n]
   (let [k [(day (clock/now-ms)) kind (subs name 0 (min 255 (count name)))]]
     (swap! counts (fn [m]
                     (let [k (if (or (contains? m k) (< (count m) max-names))
                               k
                               (assoc k 2 "(autres)"))]
                       (update m k (fnil + 0) n)))))))

(defn record!
  "Count one response."
  [{:keys [uri headers]
    :as req}
   status
   ms]
  (let [name (counted-name uri)
        robot (bot? (get headers "user-agent"))]
    (add! "req" name)
    (add! "ms" name ms)
    (add! "status" (str name " " status))
    (cond
      (:landing/vigie req) (add! "vigie" name)
      robot (add! "bot" name)
      (and (page? uri) (<= 200 status 299)) (do (add! "view" name)
                                                (some->> (referrer-domain (get headers "referer")
                                                                          (get headers "host"))
                                                         (add! "referrer"))))))

(defn wrap-stats
  "Count every response but those of the reserved view itself."
  [handler]
  (fn [req]
    (let [start (System/nanoTime)
          resp (handler req)]
      (when-not (= "/stats" (:uri req))
        (try (record! req (or (:status resp) 404) (quot (- (System/nanoTime) start) 1000000))
             (catch Exception e (core-log/warn (str "stats: not counted: " (ex-message e))))))
      resp)))

;; ********************************************************************************
;; Stored counts
;; ********************************************************************************

(def upsert-sql
  "INSERT INTO `STATS`(`DAY`, `KIND`, `NAME`, `COUNT`) VALUES (?, ?, ?, ?)
   ON DUPLICATE KEY UPDATE `COUNT` = `COUNT` + VALUES(`COUNT`)")

(defn flush!
  "Add the counts kept in memory to the database, and forget them; put them back if the database does
  not answer, for the next flush. Without a database (development, tests) they stay in memory."
  []
  (when db/db-name
    (let [[taken _] (reset-vals! counts {})]
      (when (seq taken)
        (try (with-open [c (jdbc/get-connection db/ds)]
               (jdbc/execute-batch! c upsert-sql (mapv (fn [[[d k n] v]] [d k n v]) taken) {}))
             (catch Exception e
               (swap! counts #(merge-with + % taken))
               (core-log/warn (str "stats: not stored, kept for the next minute: "
                                   (ex-message e)))))))))

(defn stored
  "`{[day kind name] count}` from the database, the last `days` days."
  [days]
  (if db/db-name
    (try (->> (db/execute-query
               db/ds
               ["SELECT `DAY`, `KIND`, `NAME`, `COUNT` FROM `STATS` WHERE `DAY` >= ?"
                (day (- (clock/now-ms) (* (dec days) 24 3600 1000)))])
              (into {}
                    (map (fn [r] [[(str (:STATS/DAY r)) (:STATS/KIND r) (:STATS/NAME r)]
                                  (:STATS/COUNT r)]))))
         (catch Exception e (core-log/warn (str "stats: not read: " (ex-message e))) {}))
    {}))

(defn stored-count
  "The count of `[kind name]` the database holds for `day`, 0 when none or without a database."
  [day kind name]
  (if db/db-name
    (try (or (some-> (db/execute-query
                      db/ds
                      ["SELECT `COUNT` FROM `STATS` WHERE `DAY` = ? AND `KIND` = ? AND `NAME` = ?"
                       day
                       kind
                       name])
                     first
                     :STATS/COUNT)
             0)
         (catch Exception e (core-log/warn (str "stats: not read: " (ex-message e))) 0))
    0))

(defn all-counts
  "What the database holds for the last `days` days, plus what is still in memory."
  [days]
  (merge-with + (stored days) @counts))

(defstate flush-schedule
          :start (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                   (.scheduleAtFixedRate ^Runnable #(try (flush!) (catch Throwable _ nil))
                                         1
                                         1
                                         TimeUnit/MINUTES))
          :stop (do (some-> ^ScheduledExecutorService flush-schedule
                            .shutdownNow)
                    (flush!)))
