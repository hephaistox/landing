#!/usr/bin/env bb
;; `bb demos <version>`: replace the Monte-Carlo demonstrator under resources/public/demos/montecarlo by the
;; bundle auto-sim publishes for that version (socle REQ-SWB-020, REQ-DEM-001).
;;
;; auto-sim attaches the webjar to the GitHub release of the tag `demo-montecarlo-v<version>`: a public release
;; downloads without a token. The files of `public/demos/montecarlo/**` are copied as they are, the version is
;; written in ASSETS.md; commit the result. `bb demos path/to/demo-montecarlo-<version>.jar` takes a jar built
;; locally (`bb webjar <version>` in auto-sim) instead, to try a version before it is published.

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
  (socle REQ-CHD-011)."
  [arg tmp]
  (if (fs/exists? arg)
    arg
    (let [jar (str (fs/path tmp "demo.jar"))
          url (release-url arg)]
      (println "Downloading" url)
      (when-not (zero? (:exit (shell {:continue true}
                                     "curl" "-fsSL" "--retry" "5" "--retry-delay" "10" "-o" jar url)))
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

(defn copy! [jar]
  (fs/delete-tree target)
  (with-open [z (java.util.zip.ZipFile. (str jar))]
    (let [entries (filter (fn [^java.util.zip.ZipEntry e]
                            (and (not (.isDirectory e)) (str/starts-with? (.getName e) prefix)))
                          (enumeration-seq (.entries z)))]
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

(let [arg (first *command-line-args*)]
  (when-not arg
    (println "Usage: bb demos <version>   (or a local jar: bb demos path/to/demo-montecarlo-<version>.jar)")
    (System/exit 1))
  (let [tmp (fs/create-temp-dir)
        jar (fetch! arg tmp)
        version (or (jar-version jar) arg)
        n (copy! jar)]
    (note-version! version)
    (fs/delete-tree tmp)
    (println n "files copied in" target "- version" version "- check the page, then commit")))
