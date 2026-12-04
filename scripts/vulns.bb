#!/usr/bin/env bb
;; `bb vulns`: fail when a dependency has a known vulnerability (REQ-SEC-014, REQ-CHD-003).
;;
;; - Clojure: every Maven dependency of the delivered jar (alias :env-prod, transitive) is looked up in
;;   OSV.dev, which gathers the GitHub, NVD and ecosystem advisories. Public, no token needed.
;; - npm: `npm audit`, over every package of package-lock.json.
;;
;; An advisory accepted after review goes in vulns-ignore.edn, with its reason: it is then reported,
;; not failed on.

(ns vulns
  (:require [babashka.http-client :as http]
            [babashka.process :refer [shell]]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.string :as str]))

(def ignored (edn/read-string (slurp "vulns-ignore.edn")))

(defn maven-deps
  "[[\"group:artifact\" version] ...] of the jar's dependencies."
  []
  (->> (:out (shell {:out :string} "clojure -X:deps list :aliases '[:env-prod]' :format :edn"))
       edn/read-string
       (keep (fn [[lib {:keys [mvn/version]}]]
               (when version
                 [(str (or (namespace lib) (name lib)) ":" (name lib)) version])))
       (sort-by first)))

(defn osv-ids
  "For each dependency, the ids of the advisories OSV.dev knows for its version."
  [deps]
  (let [resp (http/post "https://api.osv.dev/v1/querybatch"
                        {:headers {"Content-Type" "application/json"}
                         :body (json/generate-string
                                {:queries (for [[n v] deps]
                                            {:package {:ecosystem "Maven" :name n} :version v})})})]
    (map (fn [dep {:strs [vulns]}] [dep (mapv #(get % "id") vulns)])
         deps
         (get (json/parse-string (:body resp)) "results"))))

(defn summary
  [id]
  (-> (http/get (str "https://api.osv.dev/v1/vulns/" id)) :body json/parse-string (get "summary")))

(let [deps (maven-deps)
      found (for [[[n v] ids] (osv-ids deps) id ids] {:dep (str n " " v) :id id})
      {accepted true blocking false} (group-by #(contains? ignored (:id %)) found)]
  (println "Clojure:" (count deps) "Maven dependencies checked against OSV.dev")
  (doseq [{:keys [dep id]} accepted]
    (println "  accepted" id "in" dep "-" (get ignored id)))
  (doseq [{:keys [dep id]} blocking]
    (println "  VULNERABLE" id "in" dep "-" (summary id)))
  (println "npm:")
  (let [npm (shell {:continue true} "npm audit")]
    (when (or (seq blocking) (not (zero? (:exit npm))))
      (println "Known vulnerabilities: update the dependency, or accept the advisory in vulns-ignore.edn")
      (System/exit 1))))
(println "No known vulnerability")
