(ns landing.js-errors
  "The operator is told of the JavaScript errors the visitors' browsers report (REQ-LND-016), by e-mail:

  - a **new error** — a page + message not yet seen today (UTC) — sends one mail, so at most one per error and
    per day; one already counted today in the database (before a restart) is not new;
  - **many errors** — more than `LANDING_JS_ERROR_MAX_PER_HOUR` (50 by default) within an hour — send one mail,
    at most one an hour.

  A mail gives the page, the message and the count, nothing about the visitors. An error reported by a robot
  (a headless browser: the Audit, a scanner) or by the vigie is counted, never alerted on."
  (:require
   [auto-core.log  :as core-log]
   [landing.clock  :as clock]
   [landing.config :as config]
   [landing.mail   :as mail]
   [landing.stats  :as stats]))

(def window-ms "The span of the « many errors » count." (* 60 60 1000))

(def max-new-per-hour
  "« New error » mails in an hour at most: a flood of distinct messages (a broken release, someone posting to
  `/js-error`) is told by the « many errors » mail, not by hundreds."
  10)

(defn max-per-hour [] (config/env-long "LANDING_JS_ERROR_MAX_PER_HOUR" 50))

(defonce state
  ;; `:seen` #{[day error]} mailed or found already counted, today only; `:times` of the errors of the last
  ;; hour; `:new-times` of the « new error » mails of the last hour; `:alerted` of the last « many errors » one
  (atom {:seen #{}
         :times []
         :new-times []
         :alerted nil}))

(defn seen?
  "Whether `error` at `now` was already seen today in `st`."
  [st error now]
  (contains? (:seen st) [(stats/day now) error]))

(defn step
  "The new state once `error` (page — message) is reported at `now`, and the mails it calls for: `[:new error]`
  when it was not seen today, not `counted-today` by the database, and fewer than `max-new-per-hour` such mails
  went this hour; `[:many n]` when the hour holds more than `max` errors and none was sent this hour. Pure."
  [{:keys [seen times new-times alerted]} error now max counted-today]
  (let [today (stats/day now)
        recent #(into [] (filter (fn [t] (< (- now t) window-ms))) %)
        times (conj (recent times) now)
        new-times (recent new-times)
        new? (and (not (contains? seen [today error]))
                  (not counted-today)
                  (< (count new-times) max-new-per-hour))
        many? (and (< max (count times)) (or (nil? alerted) (<= window-ms (- now alerted))))]
    [{:seen (if (< (count seen) stats/max-names)
              (into #{[today error]} (filter #(= today (first %))) seen)
              seen)
      :times times
      :new-times (cond-> new-times
                   new? (conj now))
      :alerted (if many? now alerted)}
     (cond-> []
       new? (conj [:new error])
       many? (conj [:many (count times)]))]))

(defn message
  "Subject and body of the mail `[kind n]`, for the error `error`."
  [[kind n] error]
  (case kind
    :new
    ["Nouvelle erreur JavaScript sur le site"
     (str
      "Une erreur JavaScript jamais vue aujourd'hui a été remontée par un navigateur :\n\n  " error
      "\n\n(page — message). Les suivantes du même jour ne sont plus signalées ; elles sont comptées"
      " dans la vue réservée /stats, tableau « Erreurs JavaScript ».\n\n-- hephaistox.fr\n")]
    :many
    ["Erreurs JavaScript nombreuses sur le site"
     (str
      n
      " erreurs JavaScript remontées en une heure (seuil : " (max-per-hour)
      "), la dernière :\n\n  " error
      "\n\nLe détail par page et par message est dans la vue réservée /stats, tableau"
      " « Erreurs JavaScript ». Plus de mail de ce genre pendant une heure.\n\n-- hephaistox.fr\n")]))

(defn- counted-today?
  "Whether the database already counts `error` today: the server restarted since it was seen."
  [error now]
  (pos? (stats/stored-count (stats/day now) "js-error" error)))

(defn reported!
  "`error` (page — message) was reported by `req`: mail the operator if it calls for it. The database is asked
  once per error and per run, outside the state's update."
  [req error]
  (when-not (or (:landing/vigie req) (stats/bot? (get-in req [:headers "user-agent"])))
    (let [now (clock/now-ms)
          counted (and (not (seen? @state error now)) (counted-today? error now))
          mails (volatile! nil)]
      (swap! state (fn [st]
                     (let [[st' ms] (step st error now (max-per-hour) counted)]
                       (vreset! mails ms)
                       st')))
      (doseq [m @mails]
        (core-log/warn (str "js-error alert " (name (first m))))
        (future (apply mail/send! (message m error)))))))
