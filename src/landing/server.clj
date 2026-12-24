(ns landing.server
  "Start the landing page backend."
  (:require
   [auto-core.log     :as core-log]
   [landing.availability]
   [landing.endpoints.contact]
   [landing.retention]
   [landing.startup   :as startup]
   [landing.vigie]
   [landing.web-server]
   [mount.core        :as mount]
   [mount.tools.graph :as mount-graph])
  (:gen-class))

(defn -main
  "Main entry point for production, running production handler"
  [& _args]
  (try (core-log/info "Start landing")
       (core-log/trace "Component dependencies: " (mount-graph/states-with-deps))
       ;; on a stop signal (a redeploy), finish the requests in progress before exiting (socle:REQ-CMP-002)
       (.addShutdownHook (Runtime/getRuntime)
                         (Thread. ^Runnable (fn [] (core-log/info "Stop landing") (mount/stop))))
       (startup/check!)
       (mount/start)
       (catch Throwable e
         ;; a server that cannot reach its database is not ready: exit, so the host keeps the running
         ;; version instead of switching to this one
         (core-log/fatal (str "Landing could not start: " (startup/reason e)))
         (System/exit 1))))

(comment
  ;; To start locally the webserver
  (-main {})
  ;
)
