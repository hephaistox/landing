(ns landing.mail
  "E-mails to the operator: the notification of a contact, a security alert."
  (:require
   [auto-core.log  :as core-log]
   [clojure.string :as str]
   [postal.core    :as postal]
   [safely.core    :refer [safely]]))

(def ^:private gmail-user
  "The Gmail account mail is sent from, paired with `GMAIL_APP_PASSWORD`. Read from the environment,
  not written here: an address in the source is one more identity handed over with the code, and
  the account name is half of a credential."
  (System/getenv "GMAIL_USER"))

(def gmail-config
  {:host "smtp.gmail.com"
   :port 587
   :user gmail-user
   :pass (System/getenv "GMAIL_APP_PASSWORD")
   :tls true})              ;; Gmail requires TLS

(def operator "anthony@hephaistox.fr")

(defn send!
  "Send `body` to the operator under `subject`, retried up to 5 times. Without `GMAIL_USER` there is
  nothing to authenticate as (the la app): log that nothing was sent, and give up."
  [subject body]
  (if (str/blank? gmail-user)
    (core-log/error (str "GMAIL_USER is not set — the e-mail « " subject " » was not sent"))
    (safely (postal/send-message gmail-config
                                 {:from gmail-user
                                  :to operator
                                  :subject subject
                                  :body body})
            :on-error
            :failed? #(not= 0 (:code %))
            :max-retries 5
            :retry-delay [:random-exp-backoff :base 3000 :+/- 0.50])))
