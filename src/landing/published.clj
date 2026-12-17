(ns landing.published
  "The static files the site publishes, and only those (socle:REQ-SWB-014).

  The resource handler would otherwise serve any `public/**` found on the classpath, including the
  `public/` folder of a dependency. In the jar, the list is fixed at build time from landing's own
  `public/` (after fingerprinting) and read from `published_files.edn`. In development there is no such
  file: a URI is published when it names a file under landing's own `resources/public`, or under
  `target/demos/public`, where `clojure -T:build demos` copies the demonstrators of auto-sim (`build.clj`)."
  (:require
   [clojure.edn     :as edn]
   [clojure.java.io :as io]
   [clojure.string  :as str])
  (:import (java.io File)))

(def ^:private manifest
  (some-> (io/resource "published_files.edn")
          slurp
          edn/read-string
          set))

(def ^:private dev-roots [(io/file "resources/public") (io/file "target/demos/public")])

(defn- in-dev-root?
  "Whether `uri` names a file under one of `dev-roots`; a URI that is no path of the site (`//host`)
  names none."
  [uri]
  (boolean (some (fn [^File dev-root]
                   (try (let [f (io/file dev-root (subs uri 1))
                              root (.getCanonicalPath dev-root)]
                          (and (.isFile f)
                               (str/starts-with? (.getCanonicalPath f) (str root File/separator))))
                        (catch Exception _ false)))
                 dev-roots)))

(defn published?
  "Does the site publish the file at `uri`?"
  [uri]
  (boolean (and (string? uri)
                (str/starts-with? uri "/")
                (if manifest (contains? manifest uri) (in-dev-root? uri)))))
