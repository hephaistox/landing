(ns landing.security
  "Security events: logged as one structured line each (REQ-SEC-013), counted, and alerted on by e-mail
  past a threshold (REQ-JRN-011).

  The source of an event is logged hashed, never in clear (REQ-SEC-019): enough to tell one source
  from many, not to name it. The salt is drawn at start and kept in memory only, so a hash is
  meaningless outside this run of the server."
  (:require
   [auto-core.log  :as core-log]
   [clojure.string :as str]
   [landing.clock  :as clock]
   [landing.mail   :as mail])
  (:import (java.security MessageDigest SecureRandom)))

(def thresholds
  "Events of a kind over `window-ms` beyond which the operator is alerted (REQ-LND-010). Set well above
  what visitors and ordinary robots cause: an alert means an attack, not noise."
  {:rate-limit {:max 200
                :window-ms (* 10 60 1000)}
   :invalid-input {:max 100
                   :window-ms (* 10 60 1000)}
   :honeypot {:max 20
              :window-ms (* 10 60 1000)}
   :cross-site-write {:max 20
                      :window-ms (* 10 60 1000)}
   :oversized-request {:max 50
                       :window-ms (* 10 60 1000)}
   :csp-violation {:max 100
                   :window-ms (* 10 60 1000)}
   ;; a wrong password on the reserved view of the counts: the operator mistypes it once or twice
   :stats-auth {:max 10
                :window-ms (* 10 60 1000)}})

(def alert-every-ms
  "At most one alert of a kind in this time: an attack lasting an hour sends one e-mail, not hundreds."
  (* 60 60 1000))

(defonce ^:private salt
  (let [b (byte-array 16)]
    (.nextBytes (SecureRandom.) b)
    b))

(defn source-hash
  "A short hash of the request's source address."
  [ip]
  (let [d (MessageDigest/getInstance "SHA-256")]
    (.update d ^bytes salt)
    (.update d (.getBytes (str ip) "UTF-8"))
    (->> (.digest d)
         (take 6)
         (map #(format "%02x" %))
         (apply str))))

(defonce ^:private state
  (atom {:events {}
         :alerted {}}))

(defn event-count
  "Events of `kind` still within its window."
  [kind]
  (count (get-in @state [:events kind])))

(defn record
  "`state` with an event of `kind` at `now`, from the hashed `source`, about `detail` (the rule or the
  entry point): older events than the kind's window are dropped. Kept in memory only, for the alert to tell
  which rule is aimed at and whether one source or many. Pure."
  ([st kind now] (record st kind now nil nil))
  ([st kind now source detail]
   (let [{:keys [window-ms]} (thresholds kind)]
     (update-in st
                [:events kind]
                (fn [es]
                  (conj (into [] (filter #(< (- now (:t %)) window-ms)) es)
                        {:t now
                         :source source
                         :detail detail}))))))

(defn alert?
  "Whether `state` calls for an alert of `kind` at `now`: past the threshold, and none sent recently."
  [st kind now]
  (let [{:keys [max]} (thresholds kind)
        last-alert (get-in st [:alerted kind])]
    (and (< max (count (get-in st [:events kind])))
         (or (nil? last-alert) (<= alert-every-ms (- now last-alert))))))

(defn message
  "The alert's text for `events` of `kind`: the rule of the alert and the count measured, the events by
  rule or entry point, and how concentrated their sources are — counted from the hashes, never naming a
  source (REQ-SEC-013, REQ-SEC-019)."
  [kind events]
  (let [{:keys [max window-ms]} (thresholds kind)
        n (count events)
        by-detail (->> events
                       (map #(or (:detail %) "(sans précision)"))
                       frequencies
                       (sort-by (comp - val)))
        by-source (sort-by - (vals (frequencies (map :source events))))
        top (or (first by-source) 0)
        others (rest by-source)]
    (str
     n
     " événements de sécurité « "
     (name kind)
     " » en "
     (quot window-ms 60000)
     " minutes (seuil : "
     max
     ").\n\nPar règle ou point d'entrée :\n"
     (apply str (for [[d c] (take 10 by-detail)] (str "  - " d " : " c "\n")))
     (when (< 10 (count by-detail)) (str "  - … et " (- (count by-detail) 10) " autres\n"))
     "\nSources : "
     (if (= 1 (count by-source))
       (str "toutes d'une même source.")
       (str top
            " des "
            n
            " d'une même source ; les "
            (reduce + others)
            " autres réparties sur "
            (count others)
            " source(s)."))
     "\n\nAucune source n'est nommée : elles ne sont comptées que par empreinte, oubliée au redémarrage.\n")))

(defn- one-line [v] (let [s (str/replace (str v) #"[\r\n\t]+" " ")] (subs s 0 (min 200 (count s)))))

(defn event!
  "Log a security event of `kind` (a key of `thresholds`) caused by `req`, count it, and alert the
  operator if the count passes its threshold. `detail`, optional, is cut to one short line."
  ([kind req] (event! kind req nil))
  ([kind req detail]
   (let [now (clock/now-ms)
         source (source-hash (:remote-addr req))
         [_ after] (swap-vals! state
                               record
                               kind
                               now
                               source
                               (some-> detail
                                       one-line))]
     (core-log/warn (str "security-event kind="
                         (name kind)
                         " source="
                         source
                         " method="
                         (some-> (:request-method req)
                                 name)
                         " uri="
                         (one-line (:uri req))
                         (when detail (str " detail=" (one-line detail)))))
     (when (alert? after kind now)
       (swap! state assoc-in [:alerted kind] now)
       (let [events (get-in after [:events kind])]
         (core-log/error (str "security-alert kind=" (name kind) " count=" (count events)))
         (future (mail/send! (str "Alerte de sécurité : " (name kind)) (message kind events))))))))

(defn wrap-security-events
  "Record the refusals the guards answer with: oversized request (413, 431). A rate-limit refusal is
  recorded by `landing.limits`, which knows the rule."
  [handler]
  (fn [req]
    (let [resp (handler req)]
      (case (:status resp)
        (413 431) (event! :oversized-request req)
        nil)
      resp)))
