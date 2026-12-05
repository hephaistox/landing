(ns landing.mail
  "E-mails to the operator: the notification of a contact, a security alert."
  (:require
   [auto-core.log  :as core-log]
   [clojure.string :as str]
   [landing.config :as config]
   [postal.core    :as postal]
   [safely.core    :refer [safely]]))

(def smtp-config
  "The mail server and the account mail is sent from (`landing.config`): OVH's, in France (REQ-EXP-001).
  Read from the environment, not written here: an address in the source is one more identity handed over
  with the code, and the account name is half of a credential. Always TLS (STARTTLS on 587)."
  {:host (config/env-string "SMTP_HOST" "ssl0.ovh.net")
   :port (config/env-long "SMTP_PORT" 587)
   :user (config/env-string "SMTP_USER" nil)
   :pass (config/env-string "SMTP_PASSWORD" nil)
   :tls true})

(def ^:private smtp-user (:user smtp-config))

(def operator "anthony@hephaistox.fr")

(defn send!
  "Send `body` to the operator under `subject`, retried (5 times by default). Without an SMTP account and
  its password there is nothing to authenticate as: log that nothing was sent, and give up."
  [subject body]
  (if (or (str/blank? smtp-user) (str/blank? (:pass smtp-config)))
    (core-log/error
     (str "SMTP_USER or SMTP_PASSWORD is not set — the e-mail « " subject " » was not sent"))
    (safely
     (postal/send-message smtp-config
                          {:from smtp-user
                           :to operator
                           :subject subject
                           :body body})
     :on-error
     :failed? #(not= 0 (:code %))
     :max-retries (config/env-long "LANDING_MAIL_MAX_RETRIES" 5)
     :retry-delay
     [:random-exp-backoff :base (config/env-long "LANDING_MAIL_RETRY_BASE_MS" 3000) :+/- 0.50])))
