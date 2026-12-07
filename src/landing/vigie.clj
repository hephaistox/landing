(ns landing.vigie
  "Watching the vigie, the operator's own monitor that probes the site from outside (hephaistox/vigie).

  The vigie sends its heartbeat each minute: `POST /vigie`, carrying its token (`X-Vigie-Token`), with the
  state of its last round in the body. The site keeps the time and the body of the last one. Every minute
  it looks at their age: past `LANDING_VIGIE_SILENCE_MIN` minutes (5 by default) without one, the vigie no
  longer watches — its machine, its connection or the vigie itself is down — and the operator gets one
  mail, and one more when the heartbeat is back. The vigie only goes out: no port is open at its end.

  Watched only where `LANDING_VIGIE_WATCH` is `true` (production): the la app and development receive no
  heartbeat. A heartbeat without the token is refused (404) and counted as a security event."
  (:require
   [auto-core.log    :as core-log]
   [clojure.string   :as str]
   [landing.clock    :as clock]
   [landing.config   :as config]
   [landing.mail     :as mail]
   [landing.security :as security]
   [mount.core       :refer [defstate]])
  (:import (java.nio.charset StandardCharsets)
           (java.security MessageDigest)
           (java.time Instant ZoneId)
           (java.time.format DateTimeFormatter)
           (java.util.concurrent Executors ScheduledExecutorService TimeUnit)))
(defn vigie-request?
  "Whether `req` comes from the vigie: it carries `X-Vigie-Token` equal to `LANDING_VIGIE_TOKEN`, compared in
  constant time. Only the token says so — the vigie's User-Agent is copied by anyone. Without a token set,
  no request is the vigie's."
  [req]
  (let [expected (config/env-string "LANDING_VIGIE_TOKEN" nil)
        given (get-in req [:headers "x-vigie-token"])]
    (boolean (and expected
                  given
                  (MessageDigest/isEqual (.getBytes ^String given StandardCharsets/UTF_8)
                                         (.getBytes ^String expected StandardCharsets/UTF_8))))))

(def max-body-chars "The body of a heartbeat is one short line: beyond, it is cut." 200)

(defn silence-ms
  "How long without a heartbeat before the operator is alerted."
  []
  (* 60000 (config/env-long "LANDING_VIGIE_SILENCE_MIN" 5)))

(defonce last-beat
  ;; `:at` the time (ms) of the last heartbeat, or of the start of the watch before the first one: a
  ;; restarted site gives the vigie its full delay; `:body` what it said, one line
  (atom {:at nil
         :body nil}))

(defn- one-line
  [v]
  (let [s (str/trim (str/replace (str v) #"\s+" " "))] (subs s 0 (min max-body-chars (count s)))))

(defn heartbeat-handler
  "The vigie's heartbeat: kept, 204. Without the token, 404 as for any unknown address, and a security
  event."
  [req]
  (if (vigie-request? req)
    (let [body (some-> (:body req)
                       slurp)]
      (reset! last-beat {:at (clock/now-ms)
                         :body (one-line body)})
      {:status 204
       :headers {}})
    (do (security/event! :invalid-input req "pouls de la vigie sans jeton valide")
        {:status 404
         :headers {"Content-Type" "text/plain; charset=utf-8"}
         :body "Not found"})))

(defn heartbeat-route
  [prefix]
  [prefix {:post {:handler heartbeat-handler
                  :no-doc true}}])

(defn step
  "The new state (`{:alerted bool}`) once the vigie is found `silent?` or not, and the mail to send, if any:
  `:down` once when it falls silent, `:up` once when it is heard again."
  [{:keys [alerted]} silent?]
  (cond
    (and silent? (not alerted)) [{:alerted true} :down]
    (and (not silent?) alerted) [{:alerted false} :up]
    :else [{:alerted alerted} nil]))

(defonce state (atom {:alerted false}))

(defn- time-text
  [ms]
  (.format (DateTimeFormatter/ofPattern "d/MM/yyyy HH:mm")
           (.atZone (Instant/ofEpochMilli ms) (ZoneId/of "Europe/Paris"))))

(defn message
  "The mail of `event`, from the last heartbeat `beat`."
  [event {:keys [at body]} silence-ms]
  (case event
    :down ["La vigie ne donne plus de nouvelles"
           (str
            "Le site n'a reçu aucun pouls de la vigie depuis plus de "
            (quot silence-ms 60000)
            " minutes (dernier : "
            (if at (time-text at) "aucun")
            (when-not (str/blank? body) (str ", « " body " »"))
            ") : son ordinateur, sa connexion ou la vigie elle-même est arrêté. Le site n'est plus"
            " surveillé de l'extérieur.\n\n-- hephaistox.fr\n")]
    :up ["La vigie donne de nouveau des nouvelles"
         (str "Pouls reçu le "
              (time-text at)
              (when-not (str/blank? body) (str " : « " body " »"))
              ". La vigie surveille de nouveau le site.\n\n-- hephaistox.fr\n")]))

(defn check!
  "Look at the age of the last heartbeat at `now`, and mail the operator when the vigie falls silent or
  is heard again."
  [now]
  (let [beat @last-beat
        limit (silence-ms)
        silent? (< limit (- now (or (:at beat) now)))
        [st event] (step @state silent?)]
    (reset! state st)
    (when event
      (core-log/warn (str "vigie: " (name event)))
      (apply mail/send! (message event beat limit)))))

(defstate watch
          :start (when (= "true" (config/env-string "LANDING_VIGIE_WATCH" nil))
                   (swap! last-beat update :at #(or % (clock/now-ms)))
                   (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                     (.scheduleAtFixedRate ^Runnable
                                           #(try (check! (clock/now-ms)) (catch Throwable _ nil))
                                           1
                                           1
                                           TimeUnit/MINUTES)))
          :stop (some-> ^ScheduledExecutorService watch
                        .shutdownNow))
