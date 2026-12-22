#!/usr/bin/env bb
;; `bb vulns`: fail when a dependency has a known vulnerability (socle:REQ-SEC-014, socle:REQ-CHD-003).
;;
;; - Clojure: every Maven dependency, transitive, of the delivered jar (alias :env-prod), of every other alias
;;   of deps.edn (build, tests, ClojureScript, tools) and of the bb tooling of bb.edn (socle:REQ-MAJ-004), is looked
;;   up in OSV.dev. A vulnerability in the jar fails; one in a tool, never delivered, is reported as a warning,
;;   to be fixed by the next upgrade. OSV.dev which gathers the GitHub, NVD and ecosystem advisories. Public, no token needed. A refused
;;   or failed request is tried again, 5 times in all, 5 s more apart each time (socle:REQ-CHD-011).
;; - npm: `npm audit`, over every package of package-lock.json.
;; - GitHub actions: Dependabot's security updates, which propose a fixed version to la.
;;
;; An advisory accepted after review goes in vulns-ignore.edn, with its reason: it is then reported,
;; not failed on.

(ns vulns
  (:require [babashka.http-client :as http]
            [babashka.process :refer [shell]]
            [cheshire.core :as json]
            [clojure.edn :as edn]
            [clojure.walk :as walk]
            [clojure.string :as str]))

(def ignored (edn/read-string (slurp "vulns-ignore.edn")))

(def tool-aliases
  "The aliases of deps.edn whose dependencies are checked besides the jar's (:env-prod), each on its own."
  [:build :test-clj :clj-test-runner :cljs-deps :antq])

(defn- listed
  "{lib version} of the Maven dependencies `clojure -X:deps list` gives with `args`, in `dir`."
  [dir & args]
  (->> (:out (shell {:out :string :dir dir} (str/join " " (concat ["clojure -X:deps list"] args [":format :edn"]))))
       edn/read-string
       (keep (fn [[lib {:keys [mvn/version]}]] (when version [lib version])))))

(defn bb-deps
  "The Maven dependencies of the bb tooling (bb.edn), resolved in a folder of their own: a local dependency
  (after `bb local`) is given by its absolute path."
  []
  (let [dir (str (java.nio.file.Files/createTempDirectory "vulns-bb" (make-array java.nio.file.attribute.FileAttribute 0)))
        deps (walk/postwalk (fn [x]
                              (if (and (map? x) (:local/root x))
                                (update x :local/root #(str (.getCanonicalFile (java.io.File. ^String %))))
                                x))
                            (edn/read-string (:out (shell {:out :string} "bb print-deps --format deps"))))]
    (spit (str dir "/deps.edn") (pr-str deps))
    (listed dir)))

(defn- named [deps] (set (map (fn [[lib version]] [(str (or (namespace lib) (name lib)) ":" (name lib)) version]) deps)))

(defn maven-deps
  "{:jar #{[\"group:artifact\" version] ...}, :tools #{...}}: the jar's dependencies, and those of the other
  aliases and of bb.edn that the jar does not have."
  []
  (let [jar (named (listed "." ":aliases '[:env-prod]'"))
        tools (named (concat (mapcat #(listed "." (str ":aliases '[" % "]'")) tool-aliases) (bb-deps)))]
    {:jar jar :tools (apply disj tools jar)}))

(defn- with-retries
  "`(f)`, tried again on an exception or a status other than 200, 5 times in all."
  [f]
  (loop [attempt 1]
    (let [r (try (f) (catch Exception e {:status nil :error (ex-message e)}))]
      (if (or (= 200 (:status r)) (= 5 attempt))
        (if (= 200 (:status r)) r (throw (ex-info "OSV.dev did not answer" (select-keys r [:status :error]))))
        (do (Thread/sleep (* 5000 attempt)) (recur (inc attempt)))))))

(defn osv-ids
  "For each dependency, the ids of the advisories OSV.dev knows for its version."
  [deps]
  (let [resp (with-retries
              #(http/post "https://api.osv.dev/v1/querybatch"
                          {:throw false
                           :headers {"Content-Type" "application/json"}
                           :body (json/generate-string
                                  {:queries (for [[n v] deps]
                                              {:package {:ecosystem "Maven" :name n} :version v})})}))]
    (map (fn [dep {:strs [vulns]}] [dep (mapv #(get % "id") vulns)])
         deps
         (get (json/parse-string (:body resp)) "results"))))

(defn summary
  [id]
  (-> (with-retries #(http/get (str "https://api.osv.dev/v1/vulns/" id) {:throw false}))
      :body
      json/parse-string
      (get "summary")))

(let [{:keys [jar tools]} (maven-deps)
      jar? (set (map (fn [[n v]] (str n " " v)) jar))
      deps (sort-by first (concat jar tools))
      found (for [[[n v] ids] (osv-ids deps) id ids] {:dep (str n " " v) :id id})
      {accepted true unaccepted false} (group-by #(contains? ignored (:id %)) found)
      {blocking true in-tools false} (group-by #(boolean (jar? (:dep %))) unaccepted)]
  (println "Clojure:" (count jar) "dependencies of the jar and" (count tools) "of the tools checked against OSV.dev")
  (doseq [{:keys [dep id]} accepted]
    (println "  accepted" id "in" dep "-" (get ignored id)))
  (doseq [{:keys [dep id]} in-tools]
    (println (str "::warning::" id " in " dep ", a tool's (not delivered): " (summary id))))
  (doseq [{:keys [dep id]} blocking]
    (println "  VULNERABLE" id "in" dep "-" (summary id)))
  (println "npm:")
  (let [npm (shell {:continue true} "npm audit")]
    (when (or (seq blocking) (not (zero? (:exit npm))))
      (println "Known vulnerabilities: update the dependency, or accept the advisory in vulns-ignore.edn")
      (System/exit 1))))
(println "No known vulnerability")
