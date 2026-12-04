(ns landing.endpoints.csp-report
  "Where browsers send the violations of the Content-Security-Policy (REQ-JRW-002 of the socle).

  Each report is logged, once parsed and trimmed, and counted. The report is written by the browser
  but its content can be forged by anyone: only a few named fields are kept, cut short and on a single
  line, so a report cannot write arbitrary text into the log."
  (:require
   [auto-web.middleware.rate-limit :refer [make-rate-limiter stop-rate-limit]]
   [clojure.string                 :as str]
   [jsonista.core                  :as json]
   [landing.security               :as security]
   [mount.core                     :refer [defstate]]))

(defstate rate-limiter
          :start (make-rate-limiter {:limit 20
                                     :window-ms 60000
                                     :name "landing.endpoints.csp-report"
                                     :cleanup-interval-ms 60000})
          :stop (stop-rate-limit rate-limiter))

(def max-report-chars
  "A report is a few hundred characters: anything beyond this is not read."
  (* 8 1024))

(defonce violations (atom 0))

(defn- subs* [s start end] (subs s start (min end (count s))))

(defn- clean
  [v]
  (some-> v
          str
          (str/replace #"[\r\n\t]+" " ")
          (subs* 0 200)))

(defn reports
  "The violations a body carries, as maps of a few trimmed fields: the legacy `report-uri` format
  (`{\"csp-report\": {...}}`) and the Reporting API one (`[{\"type\": \"csp-violation\", \"body\": {...}}]`).
  Nil when the body is not one of them."
  [body]
  (let [data (try (json/read-value body) (catch Exception _ nil))
        one (fn [m]
              (when (map? m)
                {:directive (clean (or (get m "effective-directive")
                                       (get m "effectiveDirective")
                                       (get m "violated-directive")))
                 :blocked (clean (or (get m "blocked-uri") (get m "blockedURL")))
                 :page (clean (or (get m "document-uri") (get m "documentURL")))}))]
    (cond
      (and (map? data) (get data "csp-report")) [(one (get data "csp-report"))]
      (sequential? data) (->> data
                              (filter #(= "csp-violation" (get % "type")))
                              (keep #(one (get % "body")))
                              seq)
      :else nil)))

(defn csp-report-handler
  [req]
  (let [body (some-> (:body req)
                     slurp)
        found (when (and body (<= (count body) max-report-chars)) (reports body))]
    (doseq [{:keys [directive blocked page]} found]
      (security/event! :csp-violation
                       req
                       (format "#%d directive: %s blocked: %s page: %s"
                               (swap! violations inc)
                               directive
                               blocked
                               page)))
    {:status (if found 204 400)
     :headers {}}))

(defn csp-report-route
  [prefix]
  [prefix {:post {:handler csp-report-handler
                  :middleware [(:middleware-fn rate-limiter)]
                  :no-doc true}}])
