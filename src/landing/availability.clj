(ns landing.availability
  "Disponibilité du site, mesurée de l'extérieur par la vigie (hephaistox/vigie) et publiée chaque jour
  dans le dépôt public hephaistox/vigie-mesures.

  Le serveur relit le bilan à son démarrage puis une fois par jour, et le garde dans un atome ; une lecture
  qui échoue est reprise, à intervalle croissant (socle:REQ-EXP-006). Le handler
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
   [landing.clock  :as clock]
   [landing.config :as config]
   [mount.core     :refer [defstate]])
  (:import (java.net URI)
           (java.net.http HttpClient HttpRequest HttpResponse$BodyHandlers)
           (java.time Duration)
           (java.util.concurrent Executors ScheduledExecutorService TimeUnit)))

(def availability-url
  "Où la vigie publie chaque jour la disponibilité du site qu'elle mesure de l'extérieur : un dépôt
  public, lu sans jeton. `LANDING_AVAILABILITY_URL` en donne une autre (socle:REQ-TST-004 : la ou un test y met
  une source simulée, ou en panne)."
  (config/env-string
   "LANDING_AVAILABILITY_URL"
   "https://raw.githubusercontent.com/hephaistox/vigie-mesures/main/availability.json"))

(def target
  "La disponibilité visée sur un mois (socle:REQ-EXP-003), réglable (socle:REQ-TST-006)."
  (config/env-double "LANDING_AVAILABILITY_TARGET" 0.995))

(def ^:private mapper (json/object-mapper {:decode-key-fn true}))

(defn- passing?
  "Si une réponse de statut `status` dit une cause passagère, que la même demande peut ne plus rencontrer : la
  source est surchargée ou en panne. Un 404, lui, se répéterait."
  [status]
  (or (contains? #{408 425 429} status) (<= 500 status)))

(defn fetch
  "Le bilan de disponibilité (clés en mots-clés), ou nil quand il ne peut pas être lu : l'appelant
  continue sans ; `:refused` quand le redemander ne servirait à rien."
  ([] (fetch availability-url))
  ([url]
   (try (let [resp (.send (-> (HttpClient/newBuilder)
                              (.connectTimeout
                               (Duration/ofMillis
                                (config/env-long "LANDING_AVAILABILITY_CONNECT_TIMEOUT_MS" 5000)))
                              .build)
                          (-> (HttpRequest/newBuilder (URI. url))
                              (.timeout (Duration/ofMillis
                                         (config/env-long "LANDING_AVAILABILITY_TIMEOUT_MS" 10000)))
                              (.header "User-Agent" "hephaistox-landing (availability)")
                              .build)
                          (HttpResponse$BodyHandlers/ofString))]
          (cond
            (= 200 (.statusCode resp)) (json/read-value (.body resp) mapper)
            (passing? (.statusCode resp)) nil
            :else (do (core-log/warn (str "availability: refused, HTTP " (.statusCode resp)))
                      :refused)))
        (catch Exception e
          (core-log/warn (str "availability: not read: " (.getName (class e))))
          nil))))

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
         "December"]
   ;; au génitif, comme dans une date
   "pl" ["stycznia"
         "lutego"
         "marca"
         "kwietnia"
         "maja"
         "czerwca"
         "lipca"
         "sierpnia"
         "września"
         "października"
         "listopada"
         "grudnia"]})

(def ^:private texts
  "Les phrases du bilan, par langue ; `%s` reçoit les valeurs, dans l'ordre où elles sont données au rendu."
  {"fr"
   {:date "%1$s %2$s %3$s"
    :decimal ","
    :percent " %"
    :measured-over ", mesuré sur %s du temps"
    :table "Disponibilité par jour"
    :head ["Jour" "Disponibilité" "Indisponible" "Mesure"]
    :complete "complète"
    :partial "partielle : "
    :missed (str
             "<p><b>Engagement non atteint</b> : l'objectif est de %s par mois. La vigie alerte "
             "l'exploitant à chaque interruption ; il en cherche la cause et la corrige.</p>")
    :met "<p>Objectif : %s par mois, atteint sur cette période.</p>"
    :unpublished
    (str "<p>La disponibilité, mesurée de l'extérieur une fois par minute, n'est pas encore "
         "publiée. Objectif : %s par mois.</p>")
    :measure (str "<p>Disponibilité mesurée de l'extérieur, une fois par minute, du %s au %s : %s "
                  "(%s minute(s) d'indisponibilité).</p>")
    :gap (str "<p>Mesure partielle : la vigie, qui surveille le site depuis l'extérieur, n'a pas "
              "tourné pendant %s minute(s). Ce temps n'est compté ni pour ni contre le site.</p>")}
   "en"
   {:date "%2$s %1$s, %3$s"
    :decimal "."
    :percent "%"
    :measured-over ", measured over %s of the time"
    :table "Availability per day"
    :head ["Day" "Availability" "Down" "Measurement"]
    :complete "complete"
    :partial "partial: "
    :missed (str "<p><b>Commitment not met</b>: the target is %s per month. The vigie alerts the "
                 "operator at each interruption; he looks for its cause and fixes it.</p>")
    :met "<p>Target: %s per month, met over this period.</p>"
    :unpublished (str
                  "<p>The availability, measured from outside once a minute, is not published yet. "
                  "Target: %s per month.</p>")
    :measure (str "<p>Availability measured from outside, once a minute, from %s to %s: %s "
                  "(%s minute(s) down).</p>")
    :gap (str "<p>Partial measurement: the vigie, which watches the site from outside, did not run "
              "for %s minute(s). That time counts neither for nor against the site.</p>")}
   "pl"
   {:date "%1$s %2$s %3$s"
    :decimal ","
    :percent "%"
    :measured-over ", zmierzona przez %s czasu"
    :table "Dostępność w poszczególnych dniach"
    :head ["Dzień" "Dostępność" "Niedostępność" "Pomiar"]
    :complete "pełny"
    :partial "częściowy: "
    :missed (str
             "<p><b>Zobowiązanie niedotrzymane</b>: cel to %s miesięcznie. System monitorujący "
             "powiadamia operatora o każdej przerwie; operator szuka jej przyczyny i ją usuwa.</p>")
    :met "<p>Cel: %s miesięcznie, osiągnięty w tym okresie.</p>"
    :unpublished (str
                  "<p>Dostępność serwisu, mierzona z zewnątrz raz na minutę, nie została jeszcze "
                  "opublikowana. Cel: %s miesięcznie.</p>")
    :measure (str "<p>Dostępność mierzona z zewnątrz, raz na minutę, od %s do %s: %s "
                  "(niedostępność: %s min).</p>")
    :gap (str "<p>Pomiar częściowy: system, który monitoruje stronę z zewnątrz, nie działał przez "
              "%s min. Ten czas nie jest liczony ani na korzyść, ani na niekorzyść strony.</p>")}})

(defn- text
  "La phrase `k` en `lang`, complétée de `args`."
  [lang k & args]
  (apply format (get-in texts [lang k]) args))

(defn- day-text
  [lang iso]
  (let [[_ y m d] (re-find #"^(\d{4})-(\d{2})-(\d{2})" (str iso))]
    (text lang :date (parse-long d) (get-in months [lang (dec (parse-long m))]) y)))

(def tolerance-min-per-day
  "Minutes non mesurées par jour tolérées pour dire la mesure complète : un redémarrage de la vigie ne fait
  pas basculer la journée en partiel."
  15)

(defn coverage
  "La part du temps de `days` jours que la vigie a mesurée, et si la mesure est complète (au plus
  `tolerance-min-per-day` minutes non mesurées par jour)."
  [up down days]
  (let [total (* 1440 days)
        measured (+ (or up 0) (or down 0))]
    {:ratio (if (pos? total) (/ (double measured) total) 0.0)
     :complete? (<= (- total measured) (* tolerance-min-per-day days))}))

(defn- pct-text
  [lang x]
  (let [{:keys [decimal percent]} (texts lang)]
    (str (str/replace (format "%.2f" (* 100 (double x))) "." decimal) percent)))

(defn- share-text
  "Une part du temps, arrondie à l'unité : « 62 % »."
  [lang x]
  (str (Math/round (* 100 (double x))) (get-in texts [lang :percent])))

(defn- qualified
  "Le pourcentage, toujours affiché ; en partiel, qualifié de la part du temps mesurée."
  [lang availability {:keys [ratio complete?]}]
  (str "<b>" (pct-text lang availability)
       "</b>" (when-not complete? (text lang :measured-over (share-text lang ratio)))))

(defn- days-table
  [lang days]
  (let [{:keys [table head complete partial]} (texts lang)]
    ;; a region that scrolls on a narrow screen: reachable from the keyboard, and named (socle:REQ-ACC-001)
    (str "<div class=\"measures\" tabindex=\"0\" role=\"region\" aria-label=\""
         table
         "\"><table>\n<thead><tr>"
         (str/join (map #(str "<th>" % "</th>") head))
         "</tr></thead>\n<tbody>\n"
         (str/join "\n"
                   (for [{:keys [day up down availability]} (reverse days)
                         :let [c (coverage up down 1)]]
                     (str "<tr><td>"
                          (day-text lang day)
                          "</td><td>"
                          (if availability (pct-text lang availability) "—")
                          "</td><td>"
                          (or down 0)
                          " min</td><td>"
                          (if (:complete? c) complete (str partial (share-text lang (:ratio c))))
                          "</td></tr>")))
         "\n</tbody></table></div>")))

(defn- target-text
  "L'objectif, et s'il est tenu sur la période mesurée (socle:REQ-PRF-004, socle:REQ-PRF-006) : une valeur sous
  l'objectif est dite engagement non atteint, avec ce qui est fait pour y remédier."
  [lang availability]
  (text lang (if (< availability target) :missed :met) (pct-text lang target)))

(defn availability-html
  "Le HTML de la disponibilité en `lang`, depuis le bilan `report` de la vigie (nil, ou rien de mesuré :
  dit explicitement). Le pourcentage est toujours affiché, avec l'objectif et s'il est tenu ; quand la
  vigie n'a pas mesuré tout le temps (au-delà de la tolérance), il est qualifié de la part mesurée, et le
  temps non mesuré est dit de la vigie, jamais du site."
  [lang {:keys [from to availability up-minutes down-minutes unknown-minutes days]}]
  (let [n-days (max 1 (count days))
        up (or up-minutes (- (* 1440 n-days) (or down-minutes 0) (or unknown-minutes 0)))
        c (coverage up down-minutes n-days)]
    (if-not availability
      (text lang :unpublished (pct-text lang target))
      (str (text lang
                 :measure
                 (day-text lang from)
                 (day-text lang to)
                 (qualified lang availability c)
                 down-minutes)
           (when-not (:complete? c) (text lang :gap unknown-minutes))
           (target-text lang availability)
           (when (seq days) (str "\n" (days-table lang days)))))))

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
  "Relit le bilan et le publie dans l'état si la lecture a réussi. Rend vrai, nil quand la lecture est à reprendre,
  `:refused` quand elle ne l'est pas."
  []
  (when-let [report (fetch)]
    (if (= :refused report)
      :refused
      (do (swap! report-state (fn [s]
                                {:report report
                                 :version (inc (:version s))
                                 :fetched-at (clock/now-ms)}))
          (core-log/info (str "availability: refreshed (" (:availability report) ")"))
          true))))

(defn refresh-with-retries!
  "`refresh!`, repris tant qu'il échoue pour une cause passagère : `retries` fois au plus, après une attente qui
  double à chaque fois à partir de `base-ms`, augmentée d'une part aléatoire de la moitié au plus
  (socle:REQ-EXP-006). Une panne passagère de la source au démarrage ne laisse pas la
  page un jour entier sans mesure. `sleep` attend un nombre de millisecondes (tests)."
  ([]
   (refresh-with-retries! (config/env-long "LANDING_AVAILABILITY_MAX_RETRIES" 5)
                          (config/env-long "LANDING_AVAILABILITY_RETRY_BASE_MS" 60000)
                          #(Thread/sleep (long %))))
  ([retries base-ms sleep]
   (loop [attempt 0]
     (or (refresh!)
         (when (< attempt retries)
           (let [wait (* base-ms (bit-shift-left 1 attempt))]
             (sleep (+ wait (long (rand (/ wait 2))))))
           (recur (inc attempt)))))))

(defstate refresher
          :start (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                   ;; délai initial 0 : une première lecture dès le démarrage, puis une par jour
                   (.scheduleAtFixedRate
                    ^Runnable #(try (refresh-with-retries!) (catch Throwable _ nil))
                    0
                    (config/env-long "LANDING_AVAILABILITY_PERIOD_MIN" (* 24 60))
                    TimeUnit/MINUTES))
          :stop (some-> ^ScheduledExecutorService refresher
                        .shutdownNow))
