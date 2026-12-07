(ns landing.vigie
  "Watching the vigie, the operator's own monitor that probes the site from outside (hephaistox/vigie).

  The vigie rewrites a small file each minute, `ok <epoch seconds>`, served by its machine. Every
  `period-min` minutes the site reads it: a file missing, unreadable or older than `stale-s` means the
  vigie no longer watches — its machine, its connection or the vigie itself is down. After `failures-before-alert`
  such reads in a row the operator gets one mail, and one more when the vigie is back.

  `LANDING_VIGIE_URL` names the file; without it (development, tests, the la app) nothing is watched."
  (:require
   [auto-core.log  :as core-log]
   [clojure.string :as str]
   [landing.config :as config]
   [landing.mail   :as mail]
   [mount.core     :refer [defstate]])
  (:import (java.net URI)
           (java.nio.charset StandardCharsets)
           (java.security MessageDigest)
           (java.net.http HttpClient HttpRequest HttpResponse$BodyHandlers)
           (java.time Duration)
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

(def period-min 5)
(def stale-s (* 10 60))
(def failures-before-alert 3)

(defn fresh?
  "Whether the heartbeat `body`, read at `now-s`, is recent."
  [body now-s]
  (boolean (when-let [[_ t] (re-find #"^ok (\d+)" (str/trim (str body)))]
             (< (- now-s (parse-long t)) stale-s))))

(defn step
  "The new state (`{:failures n :alerted bool}`) after a read that went `ok?`, and the mail to send, if any:
  `:down` or `:up`."
  [{:keys [failures alerted]} ok?]
  (cond
    ok? [{:failures 0
          :alerted false}
         (when alerted :up)]
    (and (not alerted) (>= (inc failures) failures-before-alert)) [{:failures (inc failures)
                                                                    :alerted true}
                                                                   :down]
    :else [{:failures (inc failures)
            :alerted alerted}
           nil]))

(defn- read-heartbeat
  [url]
  (try (let [r (.send (-> (HttpClient/newBuilder)
                          (.connectTimeout (Duration/ofSeconds 10))
                          .build)
                      (-> (HttpRequest/newBuilder (URI. url))
                          (.timeout (Duration/ofSeconds 15))
                          (.header "User-Agent" "hephaistox-landing (monitor)")
                          .build)
                      (HttpResponse$BodyHandlers/ofString))]
         (and (= 200 (.statusCode r)) (fresh? (.body r) (quot (System/currentTimeMillis) 1000))))
       (catch Exception e (core-log/warn (str "vigie: not read: " (ex-message e))) false)))

(defonce state
  (atom {:failures 0
         :alerted false}))

(def messages
  {:down
   ["La vigie ne répond plus"
    (str
     "Le site n'a pas de nouvelles de la vigie depuis " (* period-min failures-before-alert)
     " minutes : son ordinateur, sa connexion ou la vigie elle-même est arrêté. Le site n'est plus"
     " surveillé de l'extérieur.\n\n-- hephaistox.fr\n")]
   :up ["La vigie répond de nouveau"
        "La vigie surveille de nouveau le site.\n\n-- hephaistox.fr\n"]})

(defn check!
  [url]
  (let [ok? (read-heartbeat url)
        [st event] (step @state ok?)]
    (reset! state st)
    (when event (core-log/warn (str "vigie: " (name event))) (apply mail/send! (messages event)))))

(defstate watch
          :start (when-let [url (config/env-string "LANDING_VIGIE_URL" nil)]
                   (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                     (.scheduleAtFixedRate ^Runnable #(try (check! url) (catch Throwable _ nil))
                                           period-min
                                           period-min
                                           TimeUnit/MINUTES)))
          :stop (some-> ^ScheduledExecutorService watch
                        .shutdownNow))
