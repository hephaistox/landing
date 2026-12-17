(ns landing.endpoints.version
  "What runs here: the commit the jar was built from, the two settings of the host that must never be
  those of production, and whether the production values the public repository does not hold are set at
  the host (socle:REQ-SEC-021). Deploy reads it (socle:REQ-CHD-007, socle:REQ-CHD-013): on the la app, that it runs the
  commit it is about to promote; on production, that the API documentation is off, the clock is the
  system's, the rate limits and security thresholds are set, and then that it runs the commit promoted.
  Nothing here is secret: the Performances page already names the commit, and of the limits only their
  being set is told, never a value."
  (:require
   [clojure.java.io :as io]
   [clojure.string  :as str]
   [env]
   [landing.clock   :as clock]
   [landing.config  :as config]))

(def commit
  "The commit this jar was built from (`build.clj` writes `commit.txt`); `unknown` in development."
  (or (some-> (io/resource "commit.txt")
              slurp
              str/trim
              not-empty)
      "unknown"))

(defn api-docs?
  "Whether the Swagger UI and OpenAPI docs are served: always in development, elsewhere only where
  `LANDING_API_DOCS` is `true` — the la app sets it, production does not (REQ-LND-006, socle:REQ-LIV-004 of the
  socle: a development tool is not delivered to production)."
  [env api-docs-var]
  (or (= :dev env) (= "true" api-docs-var)))

(defn- set-or-default [m] (if (seq m) "set" "default"))

(defn version
  []
  {:commit commit
   :api-docs (api-docs? env/env (System/getenv "LANDING_API_DOCS"))
   :clock (if (zero? clock/offset-ms) "system" "shifted")
   :limits (set-or-default (config/limits-overrides))
   :alert-thresholds (set-or-default (config/alert-thresholds-overrides))})

(defn version-handler
  [_req]
  (let [{:keys [commit api-docs clock limits alert-thresholds]} (version)]
    {:status 200
     :headers {"Content-Type" "application/json"
               "Cache-Control" "no-store"}
     :body
     (format
      "{\"commit\":\"%s\",\"api-docs\":%s,\"clock\":\"%s\",\"limits\":\"%s\",\"alert-thresholds\":\"%s\"}"
      (re-find #"^[0-9a-z]{0,40}" commit)
      (boolean api-docs)
      clock
      limits
      alert-thresholds)}))

(defn version-route
  [prefix]
  [prefix {:get {:handler version-handler
                 :no-doc true}}])
