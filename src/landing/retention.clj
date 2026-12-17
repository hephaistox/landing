(ns landing.retention
  "Contact-form submissions are erased three years after they were sent, as the privacy policy says
  (socle:REQ-LEG-003, REQ-CTC-011). The purge runs at start, then once a day (`LANDING_PURGE_PERIOD_MIN`). The date is the site's clock
  (`landing.clock`, socle:REQ-TST-005) and the duration a setting (`LANDING_CONTACT_RETENTION_YEARS`, socle:REQ-TST-006). Without a database (development,
  tests) there is nothing to purge and it does nothing."
  (:require
   [auto-core.log  :as core-log]
   [landing.clock  :as clock]
   [landing.config :as config]
   [landing.db     :as db]
   [mount.core     :refer [defstate]])
  (:import (java.time Instant ZoneOffset)
           (java.util.concurrent Executors ScheduledExecutorService TimeUnit)))

(defn retention-years [] (config/env-long "LANDING_CONTACT_RETENTION_YEARS" 3))

(defn purge-query
  "Erase the submissions sent more than `years` before `now-ms`: the limit is computed from the site's
  clock, which also dates each submission (`landing.db/query`)."
  ([] (purge-query (clock/now-ms) (retention-years)))
  ([now-ms years]
   ["DELETE FROM `CONTACTS` WHERE `CREATION` < ?"
    (-> (Instant/ofEpochMilli now-ms)
        (.atZone ZoneOffset/UTC)
        (.minusYears years)
        .toInstant
        .toEpochMilli
        (java.sql.Timestamp.))]))

(defn purge!
  "Run the purge once; log how many submissions were erased. Never throws: a failed purge is retried
  the next day."
  []
  (try (let [[{:next.jdbc/keys [update-count]}] (db/execute-query db/ds (purge-query))]
         (core-log/info (str "Retention: " (or update-count 0) " contact submission(s) erased")))
       (catch Exception e
         (core-log/error (str "Retention: the purge failed: " (.getName (class e)))))))

(defstate purge-schedule
          :start (when db/db-name
                   (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                     (.scheduleAtFixedRate ^Runnable purge!
                                           0
                                           (config/env-long "LANDING_PURGE_PERIOD_MIN" (* 24 60))
                                           TimeUnit/MINUTES)))
          :stop (some-> ^ScheduledExecutorService purge-schedule
                        .shutdownNow))
