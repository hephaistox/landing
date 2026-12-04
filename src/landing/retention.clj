(ns landing.retention
  "Contact-form submissions are erased three years after they were sent, as the privacy policy says
  (REQ-LEG-003). The purge runs at start, then once a day. Without a database (the la acceptance app,
  tests) there is nothing to purge and it does nothing."
  (:require
   [auto-core.log :as core-log]
   [landing.db    :as db]
   [mount.core    :refer [defstate]])
  (:import (java.util.concurrent Executors ScheduledExecutorService TimeUnit)))

(def purge-query
  "Erase the submissions older than three years."
  ["DELETE FROM `CONTACTS` WHERE `CREATION` < NOW() - INTERVAL 3 YEAR"])

(defn purge!
  "Run the purge once; log how many submissions were erased. Never throws: a failed purge is retried
  the next day."
  []
  (try (let [[{:next.jdbc/keys [update-count]}] (db/execute-query db/ds purge-query)]
         (core-log/info (str "Retention: " (or update-count 0) " contact submission(s) erased")))
       (catch Exception e (core-log/error-exception e "Retention: the purge failed"))))

(defstate purge-schedule
          :start (when db/db-name
                   (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                     (.scheduleAtFixedRate ^Runnable purge! 0 1 TimeUnit/DAYS)))
          :stop (some-> ^ScheduledExecutorService purge-schedule
                        .shutdownNow))
