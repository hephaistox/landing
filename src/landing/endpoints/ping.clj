(ns landing.endpoints.ping
  "Simple ping endpoint returning pong"
  (:require
   [muuntaja.core                    :as m]
   [reitit.ring.middleware.exception :as exception]
   [reitit.ring.middleware.muuntaja  :as muuntaja]
   [ring.util.response               :as rr]))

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
                        ;; exception handling
                        exception/exception-middleware
                        ;; decoding request body
                        muuntaja/format-request-middleware]}])
