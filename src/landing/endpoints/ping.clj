(ns landing.endpoints.ping
  "Simple ping endpoint returning pong"
  (:require
   [landing.endpoints.api-error     :as api-error]
   [muuntaja.core                   :as m]
   [reitit.ring.middleware.muuntaja :as muuntaja]
   [ring.util.response              :as rr]))

(def ping-handler
  "Returns pong message"
  (fn [_http-request]
    (-> {:status 200
         :headers {}
         :body "pong"}
        (rr/content-type "text/plain"))))

(defn ping-route
  [prefix]
  [prefix {:get ping-handler
           :swagger {:tags #{:rest}}
           :summary "Simple endpoint returning pong"
           :muuntaja m/instance
           :middleware [;; content-negotiation
                        muuntaja/format-negotiate-middleware
                        ;; encoding response body
                        muuntaja/format-response-middleware
                        ;; exception handling: nothing of the server in the answer (socle:REQ-SEC-011)
                        api-error/exception-middleware
                        ;; decoding request body
                        muuntaja/format-request-middleware]}])
