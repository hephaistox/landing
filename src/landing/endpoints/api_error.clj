(ns landing.endpoints.api-error
  "Exception middleware shared by the API routes (`/contact`, `/ping`, `/api`).

  A response says what was wrong with the request, never how the server is built: no schema, no
  value received, no Java class. reitit's default handlers send all three, so they are replaced
  here. The detail goes to the log only, and the log gets no value either (`without-message`)."
  (:require
   [auto-core.log                    :as core-log]
   [clojure.string                   :as str]
   [landing.language                 :as language]
   [landing.security                 :as security]
   [reitit.coercion                  :as coercion]
   [reitit.ring.middleware.exception :as exception]))

(defn without-message
  "`e` as the log may keep it (socle:REQ-JRN-004): its class and its stack trace, and those of its causes, but
  none of their messages. The message of a database or mail error may quote a value a visitor typed."
  ^Throwable [^Throwable e]
  (let [cause (some-> (.getCause e)
                      without-message)]
    (doto (RuntimeException. (.getName (class e)) cause) (.setStackTrace (.getStackTrace e)))))

(defn invalid-fields
  "Names of the request fields that failed coercion, sorted. A field name is part of the public
  contract, so it can be sent back for the page to point at the field."
  [e]
  (->> (ex-data e)
       :errors
       (keep (comp first :in))
       (map name)
       distinct
       sort
       vec))

(def ^:private field-labels
  {"fr" {"company" "Entreprise"
         "name" "Nom"
         "firstname" "Prénom"
         "mail" "E-mail"
         "phone" "Téléphone"
         "message" "Message"}
   "en" {"company" "Company"
         "name" "Last name"
         "firstname" "First name"
         "mail" "E-mail"
         "phone" "Phone"
         "message" "Message"}})

(defn- esc
  [s]
  (-> (str s)
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")))

(defn refusal-page
  "The page a browser without JavaScript gets when its form is refused (socle:REQ-SOB-001): the fields to
  correct, by their label, and the way back to the form, in `lang`. A field the form does not have is not
  named: the page it came from is out of date."
  [lang fields]
  (let [fr? (= "fr" lang)
        labels (keep (get field-labels lang) fields)]
    (str "<!doctype html><html lang=\""
         lang
         "\"><head><meta charset=\"utf-8\">"
         "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
         "<meta name=\"robots\" content=\"noindex\"><title>"
         (if fr? "Demande non envoyée — Hephaistox" "Request not sent — Hephaistox")
         "</title></head><body><main><h1>"
         (if fr? "Votre demande n'a pas été envoyée" "Your request was not sent")
         "</h1>"
         (if (seq labels)
           (str "<p>"
                (if fr? "Ces champs sont à corriger :" "These fields need correcting:")
                "</p><ul>"
                (apply str (map #(str "<li>" (esc %) "</li>") labels))
                "</ul>")
           (str "<p>"
                (if fr?
                  "Le formulaire a changé depuis l'affichage de la page."
                  "The form has changed since the page was displayed.")
                "</p>"))
         "<p><a href=\"/"
         lang
         "/articles/contacts.html\">"
         (if fr? "Revenir au formulaire de contact" "Back to the contact form")
         "</a></p></main></body></html>")))

(defn- wants-page?
  "Whether the request comes from a browser showing the answer as a page — a form posted without
  JavaScript — and not from the contact page's script, which reads the fields itself."
  [req]
  (str/includes? (str (get-in req [:headers "accept"])) "text/html"))

(defn- invalid-request
  [e req]
  (let [fields (invalid-fields e)]
    (security/event! :invalid-input req (str "fields " fields))
    (if (wants-page? req)
      {:status 400
       :headers {"Content-Type" "text/html; charset=utf-8"}
       :body (refusal-page (language/pick-lang req) fields)}
      {:status 400
       :headers {}
       :body {:message "invalid request"
              :fields fields}})))

(defn- internal-error
  [e {:keys [uri]}]
  (core-log/error-exception (without-message e) (str "Internal error on " uri))
  {:status 500
   :headers {}
   :body {:message "internal error"}})

(def handlers
  (merge exception/default-handlers
         {::exception/default internal-error
          ::coercion/request-coercion invalid-request
          ::coercion/response-coercion internal-error}))

(def exception-middleware
  "Drop-in replacement for `reitit.ring.middleware.exception/exception-middleware`."
  (exception/create-exception-middleware handlers))
