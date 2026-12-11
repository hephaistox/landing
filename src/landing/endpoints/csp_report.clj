(ns landing.endpoints.csp-report
  "Where browsers send the violations of the Content-Security-Policy (REQ-JRW-002 of the socle).

  A report is written by the browser but anyone can forge one. It is read against a closed schema
  (REQ-SEC-004): a field the formats do not have, or of another type, refuses the whole report. What is
  kept of it for the log is not its content (REQ-JRN-004): the name of the directive, the site of what was
  blocked and the path of the page, each cut to a closed list of characters."
  (:require
   [clojure.string   :as str]
   [jsonista.core    :as json]
   [landing.config   :as config]
   [landing.security :as security]
   [malli.core       :as m]))

(def max-report-chars
  "A report is a few hundred characters: anything beyond this is not read (`LANDING_CSP_REPORT_MAX_CHARS`)."
  (config/env-long "LANDING_CSP_REPORT_MAX_CHARS" (* 8 1024)))

(defonce violations (atom 0))

(def ^:private text
  [:maybe [:string {:max 4096}]])
(def ^:private number [:maybe :int])

(def report-uri-schema
  "The `report-uri` format, `{\"csp-report\": {...}}`: the fields of CSP level 2 and 3, and no other."
  [:map {:closed true}
   ["csp-report"
    [:map {:closed true}
     ["document-uri" {:optional true} text]
     ["referrer" {:optional true} text]
     ["blocked-uri" {:optional true} text]
     ["effective-directive" {:optional true} text]
     ["violated-directive" {:optional true} text]
     ["original-policy" {:optional true} text]
     ["disposition" {:optional true} text]
     ["status-code" {:optional true} number]
     ["script-sample" {:optional true} text]
     ["source-file" {:optional true} text]
     ["line-number" {:optional true} number]
     ["column-number" {:optional true} number]]]])

(def reporting-api-schema
  "The Reporting API format: a list of reports, those of type `csp-violation` carrying the body below."
  [:sequential {:min 1
                :max 20}
   [:map {:closed true}
    ["type" :string]
    ["age" {:optional true} number]
    ["url" {:optional true} text]
    ["user_agent" {:optional true} text]
    ["body"
     [:map {:closed true}
      ["documentURL" {:optional true} text]
      ["referrer" {:optional true} text]
      ["blockedURL" {:optional true} text]
      ["effectiveDirective" {:optional true} text]
      ["originalPolicy" {:optional true} text]
      ["sourceFile" {:optional true} text]
      ["sample" {:optional true} text]
      ["disposition" {:optional true} text]
      ["statusCode" {:optional true} number]
      ["lineNumber" {:optional true} number]
      ["columnNumber" {:optional true} number]]]]])

(defn directive
  "The name of a directive, `script-src-elem`, as the policy writes them; nil for anything else."
  [v]
  (some->> v
           str
           (re-find #"^[a-z]+(?:-[a-z]+){0,3}")))

(defn blocked-site
  "What was blocked, as the kind of thing (`inline`, `eval`, `data`…) or the site it came from (scheme and
  host), never its whole address: a path or a parameter may carry anything."
  [v]
  (let [s (str/lower-case (str v))]
    (or (re-matches #"[a-z-]{1,30}" s)
        (re-find #"^[a-z][a-z0-9+.-]{0,15}://[a-z0-9.-]{1,100}" s)
        (some->> (re-find #"^([a-z][a-z0-9+.-]{0,15}):" s)
                 second))))

(defn page-path
  "The path of the page a report names, without its parameters, when it is made of the characters the
  site's own addresses use; nil otherwise."
  [v]
  (some->> v
           str
           (re-find #"^(?:[a-z]+://[^/?#]*)?(/[A-Za-z0-9._/-]{0,100})(?:[?#].*)?$")
           second))

(defn- kept
  [m]
  (let [v {:directive (directive (or (get m "effective-directive")
                                     (get m "effectiveDirective")
                                     (get m "violated-directive")))
           :blocked (blocked-site (or (get m "blocked-uri") (get m "blockedURL")))
           :page (page-path (or (get m "document-uri") (get m "documentURL")))}]
    ;; a report that names no directive says nothing: it is not one
    (when (:directive v) v)))

(defn reports
  "The violations a body carries, each as `{:directive :blocked :page}`: the `report-uri` format or the
  Reporting API one. Nil when the body is neither, carries a field they do not have, or names no
  directive."
  [body]
  (let [data (try (json/read-value body) (catch Exception _ nil))]
    (cond
      (m/validate report-uri-schema data) (some-> (kept (get data "csp-report"))
                                                  vector)
      (m/validate reporting-api-schema data) (->> data
                                                  (filter #(= "csp-violation" (get % "type")))
                                                  (keep #(kept (get % "body")))
                                                  seq)
      :else nil)))

(defn csp-report-handler
  [req]
  (let [body (some-> (:body req)
                     slurp)
        found (when (and body (<= (count body) max-report-chars)) (reports body))]
    (if found
      (doseq [{:keys [directive blocked page]} found]
        (swap! violations inc)
        (security/event! :csp-violation req (str directive " " (or blocked "?") " " (or page "?"))))
      (security/event! :invalid-input req "csp-report"))
    {:status (if found 204 400)
     :headers {}}))

(defn csp-report-route
  [prefix]
  [prefix {:post {:handler csp-report-handler
                  :middleware []
                  :no-doc true}}])
