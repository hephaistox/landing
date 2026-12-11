(ns landing.endpoints.version
  "What runs here: the commit the jar was built from, and the two settings of the host that must never be
  those of production. Deploy reads it (REQ-CHD-007, REQ-CHD-013): on the la app, that it runs the commit
  it is about to promote; on production, that the API documentation is off and the clock is the system's.
  Nothing here is secret: the Performances page already names the commit."
  (:require
   [clojure.java.io :as io]
   [clojure.string  :as str]
   [env]
   [landing.clock   :as clock]))

(def commit
  "The commit this jar was built from (`build.clj` writes `commit.txt`); `unknown` in development."
  (or (some-> (io/resource "commit.txt")
              slurp
              str/trim
              not-empty)
      "unknown"))

(defn api-docs?
  "Whether the Swagger UI and OpenAPI docs are served: always in development, elsewhere only where
  `LANDING_API_DOCS` is `true` — the la app sets it, production does not (REQ-LND-006, REQ-LIV-004 of the
  socle: a development tool is not delivered to production)."
  [env api-docs-var]
  (or (= :dev env) (= "true" api-docs-var)))

(defn version
  []
  {:commit commit
   :api-docs (api-docs? env/env (System/getenv "LANDING_API_DOCS"))
   :clock (if (zero? clock/offset-ms) "system" "shifted")})

(defn version-handler
  [_req]
  (let [{:keys [commit api-docs clock]} (version)]
    {:status 200
     :headers {"Content-Type" "application/json"
               "Cache-Control" "no-store"}
     :body (format "{\"commit\":\"%s\",\"api-docs\":%s,\"clock\":\"%s\"}"
                   (re-find #"^[0-9a-z]{0,40}" commit)
                   (boolean api-docs)
                   clock)}))

(defn version-route
  [prefix]
  [prefix {:get {:handler version-handler
                 :no-doc true}}])
