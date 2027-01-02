(ns landing.endpoints.contact
  "Stores data from contacts"
  (:require
   [auto-core.log                     :as core-log]
   [clojure.string                    :as str]
   [landing.clock                     :as clock]
   [landing.config                    :as config]
   [landing.db                        :as    db
                                      :refer [ds execute-query query]]
   [landing.endpoints.api-error       :as api-error]
   [landing.language                  :as language]
   [landing.mail                      :as mail]
   [landing.security                  :as security]
   [mount.core                        :refer [defstate]]
   [muuntaja.core                     :as m]
   [reitit.coercion.malli             :as rcm]
   [reitit.ring.coercion              :as rcoercion]
   [reitit.ring.middleware.muuntaja   :as muuntaja]
   [reitit.ring.middleware.parameters :as parameters]
   [ring.middleware.keyword-params    :refer [wrap-keyword-params]]
   [ring.util.response                :as response])
  (:import (java.security MessageDigest SecureRandom)
           (java.util.concurrent Executors ScheduledExecutorService TimeUnit)))

(defn send-email
  "Notify the operator of a new contact (REQ-CTC-006); only this notification is retried (REQ-CTC-008).
  A reply goes to the visitor."
  ([body] (send-email body nil))
  ([body reply-to] (mail/send! "New contact" body reply-to)))

(def acknowledgments
  "The message a visitor receives once their request is stored, by language. Fixed text: nothing the form
  carries is copied into it, so the form cannot be used to send someone else a message of one's choosing."
  {"fr"
   {:subject "Votre demande de contact à Hephaistox"
    :body
    (str
     "Bonjour,\n\n" "Nous avons bien reçu votre demande de contact sur hephaistox.fr, et nous vous "
     "répondrons au plus vite. Pour compléter votre demande, répondez simplement à ce message.\n\n"
     "Si vous n'êtes pas à l'origine de cette demande, écrivez-nous en réponse : vos coordonnées "
     "seront effacées.\n\n" "Anthony Caumond\nHephaistox — https://hephaistox.fr\n")}
   "en" {:subject "Your contact request to Hephaistox"
         :body
         (str
          "Hello,\n\n"
          "We have received your contact request on hephaistox.fr, and will answer you as soon as "
          "possible. To add to your request, simply reply to this message.\n\n"
          "If you did not make this request, tell us in a reply: your details will be erased.\n\n"
          "Anthony Caumond\nHephaistox — https://hephaistox.fr\n")}
   "pl"
   {:subject "Twoje zgłoszenie kontaktowe do Hephaistox"
    :body
    (str
     "Dzień dobry,\n\n"
     "otrzymaliśmy Twoje zgłoszenie kontaktowe na hephaistox.fr i odpowiemy najszybciej, jak to "
     "możliwe. Aby uzupełnić zgłoszenie, wystarczy odpowiedzieć na tę wiadomość.\n\n"
     "Jeśli to zgłoszenie nie pochodzi od Ciebie, napisz nam o tym w odpowiedzi: usuniemy Twoje "
     "dane.\n\n" "Anthony Caumond\nHephaistox — https://hephaistox.fr\n")}})

(def ^:private acknowledgment-interval-ms
  "An address receives at most one acknowledgment in this time: a form filled again and again with
  someone's address sends them one message, not a flood. 24 hours, or `LANDING_ACK_INTERVAL_MIN`."
  (* 60000 (config/env-long "LANDING_ACK_INTERVAL_MIN" (* 24 60))))

(defonce ^:private acknowledged (atom {}))

(defonce ^:private acknowledged-salt
  (let [b (byte-array 16)]
    (.nextBytes (SecureRandom.) b)
    b))

(defn address-hash
  "A salted SHA-256 of `address`, case ignored: what the ceiling of the acknowledgments keeps of an
  address (socle:REQ-SEC-019), never the address itself. The salt dies with the process."
  [address]
  (let [d (MessageDigest/getInstance "SHA-256")]
    (.update d ^bytes acknowledged-salt)
    (.update d (.getBytes (str/lower-case address) "UTF-8"))
    (apply str (map #(format "%02x" %) (take 12 (.digest d))))))

(defn- without-expired
  "`hashes` without those whose interval is over at `now`."
  [hashes now]
  (into {} (remove (fn [[_ t]] (> (- now t) acknowledgment-interval-ms)) hashes)))

(defn forget-acknowledged!
  "Forget the hashes whose interval is over, even when no other request comes (socle:REQ-SEC-019)."
  ([] (forget-acknowledged! (clock/now-ms)))
  ([now] (swap! acknowledged without-expired now)))

(defstate acknowledged-purge
          :start (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                   (.scheduleAtFixedRate ^Runnable forget-acknowledged!
                                         (config/env-long "LANDING_ACK_PURGE_PERIOD_MIN" 60)
                                         (config/env-long "LANDING_ACK_PURGE_PERIOD_MIN" 60)
                                         TimeUnit/MINUTES))
          :stop (some-> ^ScheduledExecutorService acknowledged-purge
                        .shutdownNow))

(defn claim-acknowledgment!
  "Whether `address` may receive an acknowledgment now, remembering it — hashed — if so."
  ([address] (claim-acknowledgment! address (clock/now-ms)))
  ([address now]
   (let [k (address-hash address)
         [before after] (swap-vals! acknowledged
                                    (fn [m]
                                      (let [m (without-expired m now)]
                                        (if (contains? m k) m (assoc m k now)))))]
     (and (= now (get after k)) (not= now (get before k))))))

(defn send-acknowledgment
  "Tell the visitor at `address` that their request was received, in `lang`; a reply goes to the
  operator."
  [address lang]
  (when (claim-acknowledgment! address)
    (let [{:keys [subject body]} (get acknowledgments lang (get acknowledgments "fr"))]
      (mail/send-to! address subject body mail/operator))))

(defn confirmation-url
  "The confirmation page in the language of the page the form was sent from (its hidden `lang` field),
  else in the visitor's language (socle:REQ-LAN-001). Only a browser without JavaScript follows this redirect:
  the contact page's script shows its own confirmation."
  [lang req]
  (str "/" (or lang (language/pick-lang req)) "/articles/contact-validated.html"))

(def ^:private key-lifetime-ms
  "How long a submission key is remembered: far longer than the contact page's attempts (two, within
  about 17 seconds), so a retry of a request that did reach the server is recognised. One hour, or
  `LANDING_CONTACT_KEY_LIFETIME_MIN`."
  (* 60000 (config/env-long "LANDING_CONTACT_KEY_LIFETIME_MIN" 60)))

(defonce ^:private seen-keys (atom {}))

(defn claim-key!
  "Whether the submission `k` is new, remembering it if so. The contact page sends the same key with
  each attempt of one submission (socle:REQ-CMP-007): an attempt whose earlier twin was stored is not stored
  again. Keys older than `key-lifetime-ms` are forgotten on the way."
  ([k] (claim-key! k (clock/now-ms)))
  ([k now]
   (let [[before after] (swap-vals!
                         seen-keys
                         (fn [m]
                           (let [m (into {} (remove (fn [[_ t]] (> (- now t) key-lifetime-ms)) m))]
                             (if (contains? m k) m (assoc m k now)))))]
     ;; claimed by this call: the key now carries this call's time, which it did not before
     (and (= now (get after k)) (not= now (get before k))))))

(defn release-key!
  "Forget `k`: its submission was not stored, so the next attempt must store it."
  [k]
  (swap! seen-keys dissoc k))

(defn notification-body
  "The text of the notification of one submission."
  [{:keys [company name firstname mail phone message]}]
  (format
   "Nouveau contact\nEntreprise: %s\nName: %s\nFirstname: %s\nMail: %s\nPhone: %s\n\nMessage:\n%s"
   company
   name
   firstname
   mail
   phone
   (if (str/blank? message) "(aucun)" message)))

(def ^:private waiting-max
  "How many submissions wait for the database at most; beyond, the form is refused as before.
  `LANDING_CONTACT_WAITING_MAX`."
  (config/env-long "LANDING_CONTACT_WAITING_MAX" 100))

(defonce ^:private waiting
  ;; {key {:fields {…} :sent-ms t :notified bool}}: the submissions the database could not take
  (atom {}))

(defn- wait!
  "Keep the submission `fields`, sent at `sent-ms` under the key `k`, until the database answers. False
  when too many wait already."
  [k fields sent-ms]
  (contains? (swap! waiting (fn [m]
                              (if (< (count m) waiting-max)
                                (assoc m
                                       k
                                       {:fields fields
                                        :sent-ms sent-ms
                                        :notified false})
                                m)))
             k))

(defn- notified-while-waiting?
  "Whether the submission `k` still waits, then remembered as notified: it is marked in the database once
  stored there."
  [k]
  (contains? (swap! waiting (fn [m] (if (contains? m k) (assoc-in m [k :notified] true) m))) k))

(defn- mark-notified!
  [k]
  (try (execute-query ds (db/notified-query k))
       (catch Exception e
         (core-log/error (str "Contact: notified, not marked so: " (.getName (class e)))))))

(defn notify!
  "Notify the operator of the submission `fields` received under the key `k`, and mark it notified once the
  mail server took the message. Left unmarked otherwise, for `replay-notifications!`."
  [k fields]
  (when (and (send-email (notification-body fields) (:mail fields))
             (not (notified-while-waiting? k)))
    (mark-notified! k)))

(defn- store-or-wait!
  "Store the submission; when the database does not answer, keep it for `store-waiting!` (REQ-CTC-015).
  Throws when it is neither stored nor kept. Without a database configured (development), nothing would
  ever empty the queue: nothing is kept."
  [k fields]
  (let [sent-ms (clock/now-ms)]
    (try (execute-query
          ds
          (apply query (conj ((juxt :company :name :firstname :mail :phone :message) fields) k)))
         (catch Exception e
           (when-not (and db/db-name (db/unreachable? e) (wait! k fields sent-ms)) (throw e))
           (core-log/warn (str "Contact: database unreachable, submission kept in memory: "
                               (.getName (class e))))))))

(defn store-contact!
  "Take one submission, once, then notify. The INSERT is tried once here, within the time of a request; when
  the database does not answer, the submission waits in memory and is stored later (`store-waiting!`,
  REQ-LND-027). The notification leaves in both cases: it is the operator's reference (REQ-LND-014)."
  [k fields]
  (when (claim-key! k)
    (try (store-or-wait! k fields) (catch Exception e (release-key! k) (throw e)))
    (future (send-acknowledgment (:mail fields) (or (:lang fields) "fr")))
    (future (notify! k fields))))

(defn store-waiting!
  "Store the submissions that wait for the database, oldest first, stopping at the first failure: the next
  run tries again. Never throws."
  []
  (try (doseq [[k {:keys [fields sent-ms]}] (sort-by (comp :sent-ms val) @waiting)]
         (execute-query ds (db/late-query sent-ms fields k))
         ;; taken out only once stored; a notification that leaves from now on marks the row itself
         (let [[before _] (swap-vals! waiting dissoc k)]
           (when (get-in before [k :notified]) (mark-notified! k)))
         (core-log/info "Contact: a submission kept in memory is now stored"))
       (catch Exception e
         (core-log/warn (str "Contact: " (count @waiting)
                             " submission(s) still waiting for the database: " (.getName (class
                                                                                          e)))))))

(defstate waiting-storage
          :start
          (when db/db-name
            (let [period (config/env-long "LANDING_CONTACT_WAITING_PERIOD_S" 60)]
              (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                (.scheduleWithFixedDelay ^Runnable store-waiting! period period TimeUnit/SECONDS))))
          ;; a deploy stops this instance: one last try, for what waits is only in its memory
          :stop (when waiting-storage
                  (.shutdownNow ^ScheduledExecutorService waiting-storage)
                  (store-waiting!)))

(def ^:private replay-after-ms
  "A submission is notified again only this long after it was stored: the attempts of its first
  notification (about a minute and a half) are over. 10 minutes, or `LANDING_NOTIFY_REPLAY_AFTER_MIN`."
  (* 60000 (config/env-long "LANDING_NOTIFY_REPLAY_AFTER_MIN" 10)))

(defn replay-notifications!
  "Notify the operator of the submissions stored whose notification did not leave: the server was
  stopped before it did, or the mail server refused every attempt (socle:REQ-CMP-009). Run at start, then
  regularly. Two instances that run it together may each send it: a submission told twice, never
  untold. Without a database there is nothing to replay. Never throws."
  []
  (when db/db-name
    (try (doseq [row (execute-query ds (db/unnotified-query (- (clock/now-ms) replay-after-ms)))
                 :let [{:contacts/keys [submission_key company name firstname mail phone message]}
                       row]]
           (notify! submission_key
                    {:company company
                     :name name
                     :firstname firstname
                     :mail mail
                     :phone phone
                     :message message}))
         (catch Exception e
           (core-log/error (str "Contact: notifications not replayed: " (.getName (class e))))))))

(defstate notification-replay
          :start (when db/db-name
                   (doto ^ScheduledExecutorService (Executors/newSingleThreadScheduledExecutor)
                     (.scheduleAtFixedRate ^Runnable replay-notifications!
                                           1
                                           (config/env-long "LANDING_NOTIFY_REPLAY_PERIOD_MIN" 60)
                                           TimeUnit/MINUTES)))
          :stop (some-> ^ScheduledExecutorService notification-replay
                        .shutdownNow))

(defn content-key
  "The key of a submission that carries none — a form posted without JavaScript: drawn from what it
  says, so the same form posted twice within `key-lifetime-ms` is one submission (socle:REQ-CMP-007)."
  [fields]
  (str (java.util.UUID/nameUUIDFromBytes
        (.getBytes (pr-str ((juxt :company :name :firstname :mail :phone :message) fields))
                   "UTF-8"))))

(defn contact-handler
  "Handle a server side request for contact.

  Reads the **coerced** `:parameters :form`, not the raw `:params`: the route's malli schema is what
  bounds these fields (non-empty company/name/firstname, a well-formed mail, a French or international phone), and
  reading around it would store values nothing ever checked."
  [req]
  (let [{:keys [check_field adress lang key]
         :as fields}
        (get-in req [:parameters :form])]
    (if (and (str/blank? check_field) (str/blank? adress))
      (do (store-contact! (or key (content-key fields)) fields)
          (response/redirect (confirmation-url lang req)))
      (do (security/event! :honeypot req) (response/bad-request "unexpected")))))

(def closed-coercion
  "Malli coercion that refuses a field the schema does not name (socle:REQ-SEC-004), instead of dropping it
  silently as reitit does by default."
  (rcm/create (assoc rcm/default-options :strip-extra-keys false)))

(def field-max-chars
  "The longest company, name and first name: 100 characters, or `LANDING_FIELD_MAX_CHARS`."
  (config/env-long "LANDING_FIELD_MAX_CHARS" 100))

(def message-max-chars
  "The longest message: 2 000 characters, or `LANDING_MESSAGE_MAX_CHARS`."
  (config/env-long "LANDING_MESSAGE_MAX_CHARS" 2000))

(def form-schema
  "Every field bounded (socle:REQ-SEC-006), and no other field accepted: the map is closed. 254 characters is
  the longest address SMTP carries, and 15 digits the longest number E.164 allows: standards, not
  settings."
  [:map {:closed true}
   [:company
    [:string {:min 1
              :max field-max-chars}]]
   [:name
    [:string {:min 1
              :max field-max-chars}]]
   [:firstname
    [:string {:min 1
              :max field-max-chars}]]
   [:mail [:and [:string {:max 254}] [:re #"^[^@\s]+@[^@\s]+\.[^@\s]+$"]]]
   ;; a French number, or any country's in international form (E.164: + and up to 15 digits): the site
   ;; is also read abroad (REQ-LND-003)
   [:phone [:re #"^(?:0[0-9]{9}|\+[1-9][0-9]{6,14})$"]]
   ;; optional: a visitor may only want to be called back
   [:message {:optional true}
    [:maybe [:string {:max message-max-chars}]]]
   ;; the honeypot (socle:REQ-SWB-017): a field no person sees nor fills. Its name and label mean nothing a
   ;; browser would autofill. `adress` is the name a page kept open by a visitor may still send.
   [:check_field {:optional true}
    [:maybe [:string {:max 100}]]]
   [:adress {:optional true}
    [:maybe [:string {:max 100}]]]
   [:key {:optional true}
    [:re #"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$"]]
   [:lang {:optional true}
    (into [:enum] language/languages)]])

(defn contact-route
  "A post on this endpoint stores company, name firstname, mail and phone"
  [prefix]
  [prefix
   {:post {:coercion closed-coercion
           :description "Use by the contact form"
           :handler contact-handler
           :middleware [;; content-negotiation
                        parameters/parameters-middleware
                        muuntaja/format-negotiate-middleware
                        ;; encoding response body
                        muuntaja/format-response-middleware
                        ;; exception handling
                        api-error/exception-middleware
                        ;; decoding request body
                        muuntaja/format-request-middleware
                        rcoercion/coerce-response-middleware
                        rcoercion/coerce-request-middleware
                        wrap-keyword-params]
           :muuntaja m/instance
           :operationId "contactForm"
           :parameters {:form form-schema}
           :summary "Post contact data"
           :swagger {:tags #{:public-website}}}}])

