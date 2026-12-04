(ns landing.endpoints.api-error
  "Exception middleware shared by the API routes (`/contact`, `/api`).

  A response says what was wrong with the request, never how the server is built: no schema, no
  value received, no Java class. reitit's default handlers send all three, so they are replaced
  here. The detail goes to the log only."
  (:require
   [auto-core.log                    :as core-log]
   [landing.security                 :as security]
   [reitit.coercion                  :as coercion]
   [reitit.ring.middleware.exception :as exception]))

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

(defn- invalid-request
  [e req]
  (security/event! :invalid-input req (str "fields " (invalid-fields e)))
  {:status 400
   :headers {}
   :body {:message "invalid request"
          :fields (invalid-fields e)}})

(defn- internal-error
  [e {:keys [uri]}]
  (core-log/error-exception e (str "Internal error on " uri))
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
