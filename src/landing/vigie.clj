(ns landing.vigie
  "Watching the vigie, the operator's own monitor that probes the site from outside (hephaistox/vigie;
  socle:REQ-EXP-010, socle:REQ-EXP-011, `auto-core.web.ops.vigie`).

  Its heartbeat comes each minute to `POST /vigie`, with its token (`LANDING_VIGIE_TOKEN`). Past
  `LANDING_VIGIE_SILENCE_MIN` minutes (5 by default) without one, the operator gets one mail, and one more
  when it is back. Watched only where `LANDING_VIGIE_WATCH` is `true` (production): the la app and
  development receive no heartbeat. A heartbeat without the token is refused (404) and counted as a
  security event."
  (:require
   [auto-core.web.domain.vigie        :as vigie]
   [auto-core.web.ops.vigie           :as v]
   [landing.clock                     :as clock]
   [landing.config                    :as config]
   [landing.endpoints.default-handler :as default-handler]
   [landing.mail                      :as mail]
   [landing.security                  :as security]
   [landing.vigie-id                  :as vigie-id]
   [mount.core                        :refer [defstate]])
  (:import (java.util.concurrent Executors ScheduledExecutorService TimeUnit)))

(def ^:private token vigie-id/token)

(def vigie-request? "Whether a request carries the vigie's token." vigie-id/vigie-request?)

(defn silence-ms
  "How long without a heartbeat before the operator is alerted."
  []
  (* 60000 (config/env-long "LANDING_VIGIE_SILENCE_MIN" 5)))

(defonce last-beat
  ;; `:at` the time (ms) of the last heartbeat, or of the start of the watch before the first one: a
  ;; restarted site gives the vigie its full delay; `:body` what it said, one line
  (atom {:at nil
         :body nil}))

(defonce state (atom {:alerted false}))

(def ^:private heartbeat
  (v/heartbeat-handler {:token #(token)
                        :clock #(clock/now-ms)
                        :last-beat last-beat
                        :not-found #(default-handler/not-found %)
                        :on-invalid
                        #(security/event! :invalid-input % "pouls de la vigie sans jeton valide")}))

(defn heartbeat-handler [req] (heartbeat req))

(defn heartbeat-route
  [prefix]
  [prefix {:post {:handler heartbeat-handler
                  :no-doc true}}])

(defn step [st silent?] (vigie/step st silent?))

(defn check!
  "Look at the age of the last heartbeat at `now`, and mail the operator when the vigie falls silent or
  is heard again."
  [now]
  (v/check! now
            {:last-beat last-beat
             :state state
             :silence-ms (silence-ms)
             :alert! (fn [subject text] (mail/send! subject text))
             :zone "Europe/Paris"
             :signature "hephaistox.fr"}))

(defstate watch
          :start (when (= "true" (config/env-string "LANDING_VIGIE_WATCH" nil))
                   (swap! last-beat update :at #(or % (clock/now-ms)))
                   (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                     (.scheduleAtFixedRate ^Runnable
                                           #(try (check! (clock/now-ms)) (catch Throwable _ nil))
                                           (config/env-long "LANDING_VIGIE_CHECK_S" 60)
                                           (config/env-long "LANDING_VIGIE_CHECK_S" 60)
                                           TimeUnit/SECONDS)))
          :stop (some-> ^ScheduledExecutorService watch
                        .shutdownNow))
