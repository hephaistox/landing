(ns landing.availability
  "Disponibilité du site, mesurée de l'extérieur par la vigie (hephaistox/vigie) et publiée chaque jour
  dans le dépôt public hephaistox/vigie-mesures.

  Le serveur relit le bilan à son démarrage puis une fois par jour, et le garde dans un atome. Le handler
  de ressources (`landing.endpoints.resource`) l'injecte au service entre les marqueurs
  `<!-- BEGIN:AVAILABILITY -->` / `<!-- END:AVAILABILITY -->` de la page Performances (`about-site.html`),
  de sorte que la page se met à jour sans redéploiement. Tant que la première relecture n'a pas eu lieu
  (ou qu'elle échoue), la page garde son texte de repli : « pas encore publiée ».

  Le build n'y touche pas : il ne peut pas charger ce namespace, qui dépend de l'application (journal,
  mount, jsonista), absente du classpath de `clojure -T:build`."
  (:require
   [auto-core.log  :as core-log]
   [clojure.string :as str]
   [jsonista.core  :as json]
   [mount.core     :refer [defstate]])
  (:import (java.net URI)
           (java.net.http HttpClient HttpRequest HttpResponse$BodyHandlers)
           (java.time Duration)
           (java.util.concurrent Executors ScheduledExecutorService TimeUnit)))

(def availability-url
  "Où la vigie publie chaque jour la disponibilité du site qu'elle mesure de l'extérieur : un dépôt
  public, lu sans jeton."
  "https://raw.githubusercontent.com/hephaistox/vigie-mesures/main/availability.json")

(def ^:private mapper (json/object-mapper {:decode-key-fn true}))

(defn fetch
  "Le bilan de disponibilité (clés en mots-clés), ou nil quand il ne peut pas être lu : l'appelant
  continue sans."
  ([] (fetch availability-url))
  ([url]
   (try (let [resp (.send (-> (HttpClient/newBuilder)
                              (.connectTimeout (Duration/ofSeconds 5))
                              .build)
                          (-> (HttpRequest/newBuilder (URI. url))
                              (.timeout (Duration/ofSeconds 10))
                              (.header "User-Agent" "hephaistox-landing (availability)")
                              .build)
                          (HttpResponse$BodyHandlers/ofString))]
          (when (= 200 (.statusCode resp)) (json/read-value (.body resp) mapper)))
        (catch Exception e (core-log/warn (str "availability: not read: " (ex-message e))) nil))))

;; ********************************************************************************
;; Rendu (partagé entre le build et le runtime : une seule source de vérité)
;; ********************************************************************************

(def ^:private months
  {"fr" ["janvier"
         "février"
         "mars"
         "avril"
         "mai"
         "juin"
         "juillet"
         "août"
         "septembre"
         "octobre"
         "novembre"
         "décembre"]
   "en" ["January"
         "February"
         "March"
         "April"
         "May"
         "June"
         "July"
         "August"
         "September"
         "October"
         "November"
         "December"]})

(defn- day-text
  [lang iso]
  (let [[_ y m d] (re-find #"^(\d{4})-(\d{2})-(\d{2})" (str iso))
        month (get-in months [lang (dec (parse-long m))])]
    (if (= "fr" lang) (str (parse-long d) " " month " " y) (str month " " (parse-long d) ", " y))))

(defn availability-html
  "Le HTML de la disponibilité en `lang`, depuis le bilan `report` de la vigie (nil, ou rien de mesuré :
  dit explicitement)."
  [lang {:keys [from to availability down-minutes unknown-minutes]}]
  (let [pct (when availability
              (str/replace (format "%.2f" (* 100 (double availability)))
                           "."
                           (if (= "fr" lang) "," ".")))]
    (if (= "fr" lang)
      (if pct
        (str "<p>Disponibilité mesurée de l'extérieur, une fois par minute, du "
             (day-text lang from)
             " au "
             (day-text lang to)
             " : <b>"
             pct
             " %</b> ("
             down-minutes
             " minute(s) d'indisponibilité ; "
             unknown-minutes
             " minute(s) non mesurée(s), quand la sonde elle-même était arrêtée).</p>")
        "<p>La disponibilité, mesurée de l'extérieur une fois par minute, n'est pas encore publiée.</p>")
      (if pct
        (str "<p>Availability measured from outside, once a minute, from "
             (day-text lang from)
             " to "
             (day-text lang to)
             ": <b>"
             pct
             "%</b> ("
             down-minutes
             " minute(s) down; "
             unknown-minutes
             " minute(s) not measured, when the probe itself was stopped).</p>")
        "<p>The availability, measured from outside once a minute, is not published yet.</p>"))))

(def ^:private availability-markers
  #"(?s)(<!-- BEGIN:AVAILABILITY -->).*?(<!-- END:AVAILABILITY -->)")

(defn inject
  "Réécrit le bloc AVAILABILITY de `html` avec le fragment de `report` en `lang`, en gardant les
  marqueurs."
  [html lang report]
  (str/replace html
               availability-markers
               (str "$1\n" (str/re-quote-replacement (availability-html lang report)) "\n$2")))

;; ********************************************************************************
;; État runtime : relecture quotidienne
;; ********************************************************************************

(defonce ^:private report-state
  ;; `:report` le dernier bilan lu (nil tant qu'aucune lecture n'a réussi) ; `:version` incrémenté à
  ;; chaque relecture réussie, pour que le cache du handler de ressources sache qu'il doit regénérer ;
  ;; `:fetched-at` l'instant (ms epoch) de cette relecture, pour le `Last-Modified` de la page servie.
  (atom {:report nil
         :version 0
         :fetched-at nil}))

(defn current-report
  "Le dernier bilan relu au runtime, ou nil (la page garde alors son texte de repli)."
  []
  (:report @report-state))

(defn version
  "Numéro de version du bilan courant : change à chaque relecture réussie, sert de clé de cache."
  []
  (:version @report-state))

(defn fetched-at
  "L'instant (ms depuis l'epoch) de la dernière relecture réussie, ou nil. Sert de `Last-Modified` pour
  que la page Performances ne soit pas servie en 304 avec une mesure périmée après un rafraîchissement."
  []
  (:fetched-at @report-state))

(defn refresh!
  "Relit le bilan et le publie dans l'état si la lecture a réussi."
  []
  (when-let [report (fetch)]
    (swap! report-state (fn [s]
                          {:report report
                           :version (inc (:version s))
                           :fetched-at (System/currentTimeMillis)}))
    (core-log/info (str "availability: refreshed (" (:availability report) ")"))))

(defstate refresher
          :start (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                   ;; délai initial 0 : une première lecture dès le démarrage, puis une par jour
                   (.scheduleAtFixedRate ^Runnable #(try (refresh!) (catch Throwable _ nil))
                                         0
                                         1
                                         TimeUnit/DAYS))
          :stop (some-> ^ScheduledExecutorService refresher
                        .shutdownNow))
