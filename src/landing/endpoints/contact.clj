(ns landing.endpoints.contact
  "Stores data from contacts"
  (:require
   [auto-core.log                     :as core-log]
   [auto-web.middleware.rate-limit    :refer [make-rate-limiter stop-rate-limit]]
   [clojure.string                    :as str]
   [landing.db                        :refer [ds execute-query query]]
   [landing.endpoints.api-error       :as api-error]
   [landing.language                  :as language]
   [mount.core                        :refer [defstate]]
   [muuntaja.core                     :as m]
   [postal.core                       :as postal]
   [reitit.coercion.malli             :refer [coercion]]
   [reitit.ring.coercion              :as rcoercion]
   [reitit.ring.middleware.muuntaja   :as muuntaja]
   [reitit.ring.middleware.parameters :as parameters]
   [ring.middleware.keyword-params    :refer [wrap-keyword-params]]
   [ring.util.response                :as response]
   [safely.core                       :refer [safely]]))

(defstate rate-limiter
          :start (make-rate-limiter {:limit 2
                                     :window-ms 6000
                                     :name "landing.endpoints.contact"
                                     :cleanup-interval-ms 60000})
          :stop (stop-rate-limit rate-limiter))

(def ^:private gmail-user
  "The Gmail account the notification is sent from, paired with `GMAIL_APP_PASSWORD`. Read from the
  environment, not written here: an address in the source is one more identity handed over with the
  code, and the account name is half of a credential."
  (System/getenv "GMAIL_USER"))

(def gmail-config
  {:host "smtp.gmail.com"
   :port 587
   :user gmail-user
   :pass (System/getenv "GMAIL_APP_PASSWORD")
   :tls true})              ;; Gmail requires TLS

(defn send-email
  "Notify us of a new contact. Without `GMAIL_USER` there is nothing to authenticate as: we log and
  give up rather than retry five times against a nil account — the submission itself is already
  stored in the database, which is the durable record."
  [body]
  (if (str/blank? gmail-user)
    (core-log/error "GMAIL_USER is not set — the contact notification was not sent")
    (safely (postal/send-message gmail-config
                                 {:from gmail-user
                                  :to "anthony@hephaistox.fr"
                                  :subject "New contact"
                                  :body body})
            :on-error
            :failed? #(not= 0 (:code %))
            :max-retries 5
            :retry-delay [:random-exp-backoff :base 3000 :+/- 0.50])))

(defn confirmation-url
  "The confirmation page in the language of the page the form was sent from (its hidden `lang` field),
  else in the visitor's language (REQ-LAN-001). Only a browser without JavaScript follows this redirect:
  the contact page's script shows its own confirmation."
  [lang req]
  (str "/" (or lang (language/pick-lang req)) "/articles/contact-validated.html"))

(defn contact-handler
  "Handle a server side request for contact.

  Reads the **coerced** `:parameters :form`, not the raw `:params`: the route's malli schema is what
  bounds these fields (non-empty company/name/firstname, a well-formed mail, a French phone), and
  reading around it would store values nothing ever checked."
  [req]
  (let [{:keys [company name firstname mail phone adress lang]} (get-in req [:parameters :form])]
    (if (= "" adress)
      (do (future
           (send-email
            (format
             "Nouveau contact\nEntreprise: %s: \nName: %s\nFirstname: %s\nMail: %s\nPhone: %s"
             company
             name
             firstname
             mail
             phone)))
          (safely (->> (query company name firstname mail phone)
                       (execute-query ds))
                  :on-error
                  :max-retries 5
                  :retry-delay [:random-exp-backoff :base 3000 :+/- 0.50])
          (response/redirect (confirmation-url lang req)))
      (response/bad-request "unexpected"))))

(defn contact-route
  "A post on this endpoint stores company, name firstname, mail and phone"
  [prefix]
  [prefix
   {:post {:coercion coercion
           :description "Use by the contact form"
           :handler contact-handler
           :middleware [(:middleware-fn rate-limiter)
                        ;; content-negotiation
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
           :parameters {:form [:map
                               [:company [:string {:min 1}]]
                               [:name [:string {:min 1}]]
                               [:firstname [:string {:min 1}]]
                               [:mail [:re #"^[^@\s]+@[^@\s]+\.[^@\s]+$"]]
                               [:phone [:re #"^(?:0|\+33)[0-9]{9}$"]]
                               [:adress [:maybe :string]]
                               [:lang {:optional true}
                                (into [:enum] language/languages)]]}
           :summary "Post contact data"
           :swagger {:tags #{:public-website}}}}])

