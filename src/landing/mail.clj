(ns landing.mail
  "E-mails: to the operator, the notification of a contact and the security alerts; to a visitor, the
  acknowledgment of their contact request."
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

(defn send-to!
  "Send `body` to `to` under `subject`, retried (5 times by default); `reply-to`, optional, is where an
  answer goes. Without an SMTP account and its password there is nothing to authenticate as: log that
  nothing was sent, and give up."
  ([to subject body] (send-to! to subject body nil))
  ([to subject body reply-to]
   (if (or (str/blank? smtp-user) (str/blank? (:pass smtp-config)))
     (core-log/error
      (str "SMTP_USER or SMTP_PASSWORD is not set — the e-mail « " subject " » was not sent"))
     (safely
      (postal/send-message smtp-config
                           (cond-> {:from (str "Hephaistox <" smtp-user ">")
                                    :to to
                                    :subject subject
                                    :body body}
                             reply-to (assoc :reply-to reply-to)))
      :on-error
      :failed? #(not= 0 (:code %))
      :max-retries (config/env-long "LANDING_MAIL_MAX_RETRIES" 5)
      :retry-delay
      [:random-exp-backoff :base (config/env-long "LANDING_MAIL_RETRY_BASE_MS" 3000) :+/- 0.50]))))

(defn send!
  "Send `body` to the operator under `subject` (`send-to!`)."
  ([subject body] (send-to! operator subject body nil))
  ([subject body reply-to] (send-to! operator subject body reply-to)))
