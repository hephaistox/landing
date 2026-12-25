(ns landing.endpoints.api-error
  "Exception middleware shared by the API routes (`/contact`, `/ping`, `/api`).

  A response says what was wrong with the request, never how the server is built: no schema, no
  value received, no Java class. reitit's default handlers send all three, so they are replaced
  here. The detail goes to the log only, and the log gets no value either (`auto-core.web.middleware/exception-trace`)."
  (:require
   [auto-core.log                     :as core-log]
   [auto-core.web.middleware          :refer [exception-trace]]
   [clojure.string                    :as str]
   [landing.endpoints.default-handler :refer [error-page wants-page?]]
   [landing.language                  :as language]
   [landing.security                  :as security]
   [reitit.coercion                   :as coercion]
   [reitit.ring.middleware.exception  :as exception]))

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

(def ^:private fields-shown
  "Each field of the form, by language: its label, and what is wrong and expected, in the words of the contact
  page's script (`js/contact-form.js`, FIELD_ERRORS)."
  {"fr" {"company" ["Entreprise" "Indiquez le nom de votre entreprise."]
         "name" ["Nom" "Indiquez votre nom."]
         "firstname" ["Prénom" "Indiquez votre prénom."]
         "mail" ["E-mail" "Indiquez une adresse e-mail valide, par exemple nom@exemple.fr."]
         "phone"
         ["Téléphone"
          "Indiquez 0 et 9 chiffres, ou + suivi de l'indicatif du pays et du numéro, sans espace."]
         "message" ["Message" "Votre message est trop long : 2000 caractères au plus."]}
   "en" {"company" ["Company" "Enter the name of your company."]
         "name" ["Last name" "Enter your last name."]
         "firstname" ["First name" "Enter your first name."]
         "mail" ["E-mail" "Enter a valid email address, for example name@example.com."]
         "phone" ["Phone"
                  "Enter 0 and 9 digits, or + with your country code and number, without spaces."]
         "message" ["Message" "Your message is too long: 2,000 characters at most."]}})

(defn refusal-page
  "The page a browser without JavaScript gets when its form is refused (socle:REQ-SOB-001): each field to correct,
  by its label, with what is expected (socle:REQ-ACC-010), and the way back to the form, in `lang`. A field the
  form does not have is not named: the page it came from is out of date."
  [lang fields]
  (let [fr? (= "fr" lang)
        shown (keep (get fields-shown lang) fields)]
    (str "<!doctype html><html lang=\""
         lang
         "\"><head><meta charset=\"utf-8\">"
         "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
         "<meta name=\"robots\" content=\"noindex\"><title>"
         (if fr? "Demande non envoyée — Hephaistox" "Request not sent — Hephaistox")
         "</title></head><body><main><h1>"
         (if fr? "Votre demande n'a pas été envoyée" "Your request was not sent")
         "</h1>"
         (if (seq shown)
           (str "<p>"
                (if fr? "Ces champs sont à corriger :" "These fields need correcting:")
                "</p><ul>"
                (str/join (for [[label correction] shown]
                            (str "<li><b>" label (if fr? " :" ":") "</b> " correction "</li>")))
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
  "The site's error page for a browser that shows the answer (socle:REQ-LAN-007), a short JSON for a script."
  [e
   {:keys [uri]
    :as req}]
  (core-log/error (str "Internal error on " uri ": " (exception-trace e)))
  (if (wants-page? req)
    (error-page req 500)
    {:status 500
     :headers {}
     :body {:message "internal error"}}))

(def handlers
  (merge exception/default-handlers
         {::exception/default internal-error
          ::coercion/request-coercion invalid-request
          ::coercion/response-coercion internal-error}))

(def exception-middleware
  "Drop-in replacement for `reitit.ring.middleware.exception/exception-middleware`."
  (exception/create-exception-middleware handlers))
