(ns landing.web-server
  (:require
   [auto-core.log                     :as core-log]
   [landing.config                    :as config]
   [landing.endpoints.api-error       :refer [without-message]]
   [landing.endpoints.default-handler :refer [exception-response]]
   [landing.handler]
   [landing.security                  :as security]
   [mount.core                        :refer [defstate]]
   [org.httpkit.server                :as http-kit]))

;; ********************************************************************************
;; Server
;; ********************************************************************************

;; Log uncaught exceptions in threads
(let [out *out*
      err *err*]
  (Thread/setDefaultUncaughtExceptionHandler (reify
                                              Thread$UncaughtExceptionHandler
                                                (uncaughtException [_ thread ex]
                                                  (binding [*out* out
                                                            *err* err]
                                                    (println "Uncaught exception on "
                                                             (.getName thread))
                                                    (println "exception :" ex)
                                                    (flush))))))

(def oversized-events
  "What http-kit tells when it refuses a request before the handler sees it: a body over the maximum
  (413), a request or header line over the maximum (414)."
  #{"httpkit.server.status.413" "httpkit.server.status.414"})

(defn server-event!
  "A request the server refused for its size is a security event (socle:REQ-SEC-013), without source nor
  address: the request was never read."
  [event]
  (when (oversized-events event) (security/event! :oversized-request nil (subs event 22))))

(defn start-server
  "Generate an http-kit web server, listening at port `http-port` and serving `handler`."
  [handler http-port]
  (core-log/info "Starting Webserver component")
  (println (str "Webserver started on `http://localhost:" http-port "`"))
  (try (http-kit/run-server handler
                            {:port http-port
                             ;; socle:REQ-SEC-006: a body over 1 MB, a header line over 8 KB are refused
                             :max-body (config/env-long "LANDING_MAX_BODY_BYTES" (* 1024 1024))
                             :max-line (config/env-long "LANDING_MAX_LINE_BYTES" 8192)
                             :event-logger server-event!
                             :join? false})
       (catch Exception e (core-log/error-exception e "Unable to start server"))))

(defn stop-server
  "Stop accepting connections, and give the requests in progress the longest a request may take
  (REQ-LND-007) to finish."
  [server]
  (server :timeout (landing.handler/request-timeout-ms))
  (core-log/info "Server stopped")
  server)

;; ******************************************************************************************
;; App
;; ******************************************************************************************

(defn app
  [http-req]
  (try
    ((landing.handler/handler) http-req)
    (catch Exception e
      (let
        [e-msg
         "While running app routes an exception has happened, look into :error to find more information"]
        (core-log/error-exception (without-message e) e-msg))
      (exception-response http-req e))
    (catch Error e
      (core-log/fatal-exception
       (without-message e)
       "While running app routes an error has happened, look into :error to find more information")
      (exception-response http-req e))))

(defn- resolve-port
  "Look up `LANDING_PORT` as an env var first, then JVM system property, else 8080."
  []
  (or (some-> (System/getenv "LANDING_PORT")
              Integer/parseInt)
      (some-> (System/getProperty "LANDING_PORT")
              Integer/parseInt)
      8080))

(defstate http-server
          :start (try (core-log/info "Starting http-server")
                      (start-server app (resolve-port))
                      (catch Throwable e
                        (core-log/fatal-exception e "Unexpected error during web server starting")))
          :stop (try (stop-server http-server)
                     (catch Throwable e
                       (core-log/fatal-exception e "Unexepected error when closing http-server"))))
