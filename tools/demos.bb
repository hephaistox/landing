#!/usr/bin/env bb
;; `bb demos <version>`: replace the Monte-Carlo demonstrator under resources/public/demos/montecarlo by the
;; bundle auto-sim publishes for that version (socle:REQ-SWB-020, REQ-DEM-001).
;;
;; auto-sim attaches the webjar to the GitHub release of the tag `demo-montecarlo-v<version>`: a public release
;; downloads without a token. The files of `public/demos/montecarlo/**` are copied as they are, the version is
;; written in ASSETS.md; commit the result. `bb demos path/to/demo-montecarlo-<version>.jar` takes a jar built
;; locally (`bb webjar <version>` in auto-sim) instead, to try a version before it is published.
;; `bb demos latest` takes the last final version published, unless a later candidate is delivered, as `bb deps` does each week (socle:REQ-MAJ-001).
;; `bb demos --check`, in `bb gha`: writes nothing, fails when the files are not those of the release ASSETS.md names
;; (socle:REQ-LIV-007).

(ns demos
  (:require [babashka.fs :as fs]
            [babashka.process :refer [shell]]
            [clojure.string :as str]))

(def demo "montecarlo")
(def target (str "resources/public/demos/" demo))
(def prefix (str "public/demos/" demo "/"))

(defn release-url
  [version]
  (format "https://github.com/hephaistox/auto-sim/releases/download/demo-%s-v%s/demo-%s-%s.jar"
          demo version demo version))

(defn fetch!
  "The jar of `arg`: a local file as is, else the release asset of that version, downloaded with retries
  (socle:REQ-CHD-011)."
  [arg tmp]
  (if (fs/exists? arg)
    arg
    (let [jar (str (fs/path tmp "demo.jar"))
          url (release-url arg)]
      (println "Downloading" url)
      (when-not (zero? (:exit (shell {:continue true}
                                     "curl" "-fsSL" "--retry" "5" "--retry-delay" "10" "--retry-all-errors" "-o" jar url)))
        (println "No jar at" url "- is the version released, with its jar attached?")
        (System/exit 1))
      jar)))

(defn jar-version
  "The version named by the jar's pom.properties."
  [jar]
  (with-open [z (java.util.zip.ZipFile. (str jar))]
    (some (fn [^java.util.zip.ZipEntry e]
            (when (str/ends-with? (.getName e) "pom.properties")
              (second (re-find #"(?m)^version=(.+)$" (slurp (.getInputStream z e))))))
          (enumeration-seq (.entries z)))))

(defn demo-entries [^java.util.zip.ZipFile z]
  (filter (fn [^java.util.zip.ZipEntry e]
            (and (not (.isDirectory e)) (str/starts-with? (.getName e) prefix)))
          (enumeration-seq (.entries z))))

(defn copy! [jar]
  (fs/delete-tree target)
  (with-open [z (java.util.zip.ZipFile. (str jar))]
    (let [entries (demo-entries z)]
      (when (empty? entries)
        (println "The jar holds no" prefix) (System/exit 1))
      (doseq [^java.util.zip.ZipEntry e entries
              :let [to (fs/file "resources" (.getName e))]]
        (fs/create-dirs (fs/parent to))
        (with-open [in (.getInputStream z e)] (clojure.java.io/copy in to)))
      (count entries))))

(defn note-version! [version]
  (let [assets (slurp "ASSETS.md")
        updated (str/replace assets
                             #"(Démonstrateur Monte-Carlo d'auto-sim, version )[^ :]+"
                             (str "$1" version))]
    (when-not (re-find #"Démonstrateur Monte-Carlo d'auto-sim, version " assets)
      (println "ASSETS.md does not name the version: update it by hand"))
    (spit "ASSETS.md" updated)))

(def version-re #"Démonstrateur Monte-Carlo d'auto-sim, version ([^ :]+)")

(defn delivered-version [] (second (re-find version-re (slurp "ASSETS.md"))))

(defn version-key
  "What orders two versions: a candidate, `0.1.7-rc.1`, comes before its final version, `0.1.7`."
  [version]
  (let [[_ a b c rc] (re-matches #"(\d+)\.(\d+)\.(\d+)(?:-rc\.(\d+))?" (str version))]
    (when a (conj (mapv parse-long [a b c]) (if rc (parse-long rc) Long/MAX_VALUE)))))

(defn latest-version
  "The last version auto-sim published, read from the tags of its repository."
  []
  (->> (:out (shell {:out :string} "git" "ls-remote" "--tags" "https://github.com/hephaistox/auto-sim"
                    (str "demo-" demo "-v*")))
       (re-seq #"-v(\d+)\.(\d+)\.(\d+)\n")
       (map #(mapv parse-long (rest %)))
       sort
       last
       (str/join ".")))

(defn check!
  "Fails when a file differs from the one of the release, is missing, or comes from nowhere."
  []
  (let [tmp (fs/create-temp-dir)
        sha #(vec (.digest (java.security.MessageDigest/getInstance "SHA-256") %))
        released (with-open [z (java.util.zip.ZipFile. (str (fetch! (delivered-version) tmp)))]
                   (into {}
                         (for [^java.util.zip.ZipEntry e (demo-entries z)]
                           [(str "resources/" (.getName e)) (sha (.readAllBytes (.getInputStream z e)))])))
        delivered (into {}
                        (for [f (fs/glob target "**") :when (fs/regular-file? f)]
                          [(str f) (sha (fs/read-all-bytes f))]))
        wrong (sort (for [f (into (set (keys released)) (keys delivered))
                          :when (not= (released f) (delivered f))]
                      f))]
    (fs/delete-tree tmp)
    (if (seq wrong)
      (do (println "Not the files of the version" (delivered-version) "published by auto-sim:")
          (run! #(println " " %) wrong)
          (System/exit 1))
      (println (count delivered) "files, those of the version" (delivered-version) "published by auto-sim"))))

(defn update! [arg]
  (when-not arg
    (println "Usage: bb demos <version> | latest | --check   (or a local jar: bb demos path/to/demo-montecarlo-<version>.jar)")
    (System/exit 1))
  (let [tmp (fs/create-temp-dir)
        jar (fetch! arg tmp)
        version (or (jar-version jar) arg)
        n (copy! jar)]
    (note-version! version)
    (fs/delete-tree tmp)
    (println n "files copied in" target "- version" version "- check the page, then commit")))

(let [arg (first *command-line-args*)
      latest (when (= "latest" arg) (latest-version))]
  (cond
    (= "--check" arg) (check!)
    (and latest (>= (compare (version-key latest) (version-key (delivered-version))) 0) (not= latest (delivered-version)))
    (update! latest)
    latest (println "The demonstrator is up to date," (delivered-version) "- last final version published," latest)
    :else (update! arg)))
