(ns landing.endpoints.contact
  "Stores data from contacts"
  (:require
   [clojure.string                    :as str]
   [landing.clock                     :as clock]
   [landing.db                        :refer [ds execute-query query]]
   [landing.endpoints.api-error       :as api-error]
   [landing.language                  :as language]
   [landing.mail                      :as mail]
   [landing.security                  :as security]
   [muuntaja.core                     :as m]
   [reitit.coercion.malli             :as rcm]
   [reitit.ring.coercion              :as rcoercion]
   [reitit.ring.middleware.muuntaja   :as muuntaja]
   [reitit.ring.middleware.parameters :as parameters]
   [ring.middleware.keyword-params    :refer [wrap-keyword-params]]
   [ring.util.response                :as response]))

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
          "Anthony Caumond\nHephaistox — https://hephaistox.fr\n")}})

(def ^:private acknowledgment-interval-ms
  "An address receives at most one acknowledgment in this time: a form filled again and again with
  someone's address sends them one message, not a flood."
  (* 24 60 60 1000))

(defonce ^:private acknowledged (atom {}))

(defn claim-acknowledgment!
  "Whether `address` may receive an acknowledgment now, remembering it if so."
  ([address] (claim-acknowledgment! address (clock/now-ms)))
  ([address now]
   (let [k (str/lower-case address)
         [before after]
         (swap-vals!
          acknowledged
          (fn [m]
            (let [m (into {} (remove (fn [[_ t]] (> (- now t) acknowledgment-interval-ms)) m))]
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
  else in the visitor's language (REQ-LAN-001). Only a browser without JavaScript follows this redirect:
  the contact page's script shows its own confirmation."
  [lang req]
  (str "/" (or lang (language/pick-lang req)) "/articles/contact-validated.html"))

(def ^:private key-lifetime-ms
  "How long a submission key is remembered: far longer than the contact page's attempts (two, within
  about 17 seconds), so a retry of a request that did reach the server is recognised."
  (* 60 60 1000))

(defonce ^:private seen-keys (atom {}))

(defn claim-key!
  "Whether the submission `k` is new, remembering it if so. The contact page sends the same key with
  each attempt of one submission (REQ-CMP-007): an attempt whose earlier twin was stored is not stored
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

(defn store-contact!
  "Store one submission, once, then notify. The INSERT is not idempotent: it is not replayed here
  (REQ-EXP-006); the page's own retry, carrying the same key, is. The notification is sent only once
  the submission is stored (REQ-CMP-009), and only the notification is retried."
  [k fields]
  (when (claim-key! k)
    (try (execute-query ds
                        (apply query
                               ((juxt :company :name :firstname :mail :phone :message) fields)))
         (catch Exception e (release-key! k) (throw e)))
    (let [{:keys [company name firstname mail phone lang message]} fields]
      (future (send-acknowledgment mail (or lang "fr")))
      (future
       (send-email
        (format
         "Nouveau contact\nEntreprise: %s\nName: %s\nFirstname: %s\nMail: %s\nPhone: %s\n\nMessage:\n%s"
         company
         name
         firstname
         mail
         phone
         (if (str/blank? message) "(aucun)" message))
        mail)))))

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
      (do (store-contact! (or key (str (random-uuid))) fields)
          (response/redirect (confirmation-url lang req)))
      (do (security/event! :honeypot req) (response/bad-request "unexpected")))))

(def closed-coercion
  "Malli coercion that refuses a field the schema does not name (REQ-SEC-004), instead of dropping it
  silently as reitit does by default."
  (rcm/create (assoc rcm/default-options :strip-extra-keys false)))

(def form-schema
  "Every field bounded (REQ-SEC-006), and no other field accepted: the map is closed. 254 characters is
  the longest address SMTP carries."
  [:map {:closed true}
   [:company
    [:string {:min 1
              :max 100}]]
   [:name
    [:string {:min 1
              :max 100}]]
   [:firstname
    [:string {:min 1
              :max 100}]]
   [:mail [:and [:string {:max 254}] [:re #"^[^@\s]+@[^@\s]+\.[^@\s]+$"]]]
   ;; a French number, or any country's in international form (E.164: + and up to 15 digits): the site
   ;; is also read abroad (REQ-LND-003)
   [:phone [:re #"^(?:0[0-9]{9}|\+[1-9][0-9]{6,14})$"]]
   ;; optional: a visitor may only want to be called back
   [:message {:optional true}
    [:maybe [:string {:max 2000}]]]
   ;; the honeypot (REQ-SWB-017): a field no person sees nor fills. Its name and label mean nothing a
   ;; browser would autofill: the former one, « adress » labelled « Adresse », could be filled by an
   ;; address autofill and a real visitor refused. `adress` is still read from pages loaded before.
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

