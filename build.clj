(ns build
  "Builds the standalone jar: `clojure -T:build uber`.

  The frontend must be released first (`npx shadow-cljs release app-admin`), so that
  `resources/public/js/compiled/app-admin.js` exists and gets bundled."
  (:require
   [clojure.java.io         :as io]
   [clojure.pprint          :as pprint]
   [clojure.string          :as str]
   [clojure.tools.build.api :as b])
  (:import (java.io File)
           (java.security MessageDigest)))

(def class-dir "target/classes")
(def uber-file "target/landing.jar")

(defn clean [_] (b/delete {:path "target"}))

;; ---------------------------------------------------------------------------
;; Asset fingerprinting
;; ---------------------------------------------------------------------------
;; A fingerprinted file is served `immutable` for a year (`landing.endpoints.resource`): its name
;; carries a hash of its content (`custom.css` -> `custom.34f0a84f.css`), so a changed file gets a
;; new URL and an unchanged one stays cached. Two passes:
;; 1. images, fonts and icons referenced by a page or by a CSS `url()` get a fingerprinted copy; the
;;    original stays, for the URLs other sites hold (`/favicon.ico`, `og:image`), served with a short
;;    cache. The pages and the CSS then point at the copies.
;; 2. CSS/JS referenced by a page are renamed — after pass 1, so a stylesheet's hash covers the
;;    names it cites — and the pages point at the new names.

(defn- sha8
  "First 8 hex chars of the SHA-256 of `data`."
  [^bytes data]
  (->> (.digest (MessageDigest/getInstance "SHA-256") data)
       (take 4)
       (map #(format "%02x" (bit-and % 0xff)))
       (apply str)))

(defn- fingerprinted-name
  "`custom.css` + hash -> `custom.<hash>.css`."
  [filename hash]
  (let [dot (str/last-index-of filename ".")]
    (str (subs filename 0 dot) "." hash (subs filename dot))))

(defn- rel-path
  "Path of `file` relative to `root`, with `/` separators."
  [^File root ^File file]
  (-> (.relativize (.toPath root) (.toPath file))
      str
      (str/replace File/separator "/")))

(def ^:private ref-re "A local `href`/`src` attribute value." #"(href|src)=\"([^\"#?:]+)\"")

(def ^:private base-re #"<base\s+href=\"([^\"]+)\"")

(defn- resolve-ref
  "Public path (`css/custom.css`) that `ref` points at, from a page at `page-path` (`fr/index.html`),
  honoring the page's `<base href>`."
  [html page-path ref]
  (let [base (or (second (re-find base-re html)) (str "/" page-path))
        url (.resolve (java.net.URI. (str "http://x" base)) ref)]
    (subs (.getPath url) 1)))

(defn- rewrite-page
  "Point every reference of `html` to a renamed asset at its fingerprinted name."
  [html page-path renames]
  (str/replace
   html
   ref-re
   (fn [[whole attr ref]]
     (if-let [to (get renames (resolve-ref html page-path ref))]
       (str attr
            "=\""
            (str/replace ref #"[^/]+$" (str/re-quote-replacement (last (str/split to #"/"))))
            "\"")
       whole))))

(def ^:private leaf-re
  "An image, font or icon: files that cite no other file."
  #"(?i)\.(png|jpe?g|gif|svg|webp|ico|woff2?|ttf|otf|eot)$")

(def ^:private css-url-re
  "A local `url(...)` of a stylesheet: the path, then any `?query` or `#fragment`."
  #"url\(\s*(['\"]?)([^'\")?#:]+)([^'\")]*)\1\s*\)")

(defn- resolve-from
  "Public path that `ref` points at, from the file at public path `from`."
  [from ref]
  (subs (.getPath (.resolve (java.net.URI. (str "http://x/" from)) ref)) 1))

(defn- fingerprint-leaves!
  "Give each image, font or icon under `public` that a page or a stylesheet references a
  fingerprinted copy, and point the stylesheets at the copies. Returns the rename map."
  [^File public files pages]
  (let [styles (into {}
                     (for [f files
                           :let [path (rel-path public f)]
                           :when (str/ends-with? path ".css")]
                       [path (slurp f)]))
        referenced
        (into (set
               (for [[page html] pages [_ _ ref] (re-seq ref-re html)] (resolve-ref html page ref)))
              (for [[css text] styles [_ _ ref] (re-seq css-url-re text)] (resolve-from css ref)))
        renames (into {}
                      (for [f files
                            :let [path (rel-path public f)]
                            :when (and (re-find leaf-re path) (referenced path))]
                        (let [to (str/replace path
                                              #"[^/]+$"
                                              (fingerprinted-name (.getName ^File f)
                                                                  (sha8
                                                                   (java.nio.file.Files/readAllBytes
                                                                    (.toPath ^File f)))))]
                          (io/copy f (io/file public to))
                          [path to])))]
    (doseq [[css text] styles
            :let [updated (str/replace text
                                       css-url-re
                                       (fn [[whole q ref suffix]]
                                         (if-let [to (get renames (resolve-from css ref))]
                                           (str "url("
                                                q
                                                (str/replace ref
                                                             #"[^/]+$"
                                                             (str/re-quote-replacement
                                                              (last (str/split to #"/"))))
                                                suffix
                                                q
                                                ")")
                                           whole)))]
            :when (not= text updated)]
      (spit (io/file public css) updated))
    renames))

(def ^:private manifest-script-re
  "The `<script id=\"cache-bust-manifest\">` placeholder of the admin page."
  #"(?s)(<script id=\"cache-bust-manifest\"[^>]*>).*?(</script>)")

(defn- json-map
  "`{\"a\" \"b\"}` as a JSON object. Keys and values are plain asset paths."
  [m]
  (str "{" (str/join "," (map (fn [[k v]] (str "\"" k "\":\"" v "\"")) (sort m))) "}"))

(defn- fingerprint-assets!
  "Fingerprint the images, fonts, icons, CSS and JS under `public-dir` that a page or a stylesheet
  references, and rewrite the pages. Returns the rename map
  `{\"css/custom.css\" \"css/custom.34f0a84f.css\"}`."
  [public-dir]
  (let [public (io/file public-dir)
        all-files #(filter (fn [^File f] (.isFile f)) (file-seq public))
        pages (into {}
                    (for [f (all-files)
                          :when (str/ends-with? (.getName ^File f) ".html")]
                      [(rel-path public f) (slurp f)]))
        leaves (fingerprint-leaves! public (all-files) pages)
        files (all-files)
        referenced
        (set (for [[page html] pages [_ _ ref] (re-seq ref-re html)] (resolve-ref html page ref)))
        renames (into {}
                      (for [f files
                            :let [path (rel-path public f)]
                            :when (and (re-find #"(?i)\.(css|js)$" path)
                                       (not (re-find #"\.[0-9a-f]{8}\.(css|js)$" path))
                                       (referenced path))]
                        (let [data (java.nio.file.Files/readAllBytes (.toPath ^File f))
                              to (str/replace path
                                              #"[^/]+$"
                                              (fingerprinted-name (.getName ^File f) (sha8 data)))]
                          (.renameTo ^File f (io/file public to))
                          [path to])))
        renames (merge leaves renames)]
    (doseq [[page html] pages
            :let [updated (cond-> (rewrite-page html page renames)
                            (str/ends-with? page "all-kind-of-checks.html")
                            (str/replace manifest-script-re
                                         (fn [[_ open close]]
                                           (str open (json-map renames) close))))]
            :when (not= html updated)]
      (spit (io/file public page) updated))
    renames))

;; ---------------------------------------------------------------------------
;; Jar
;; ---------------------------------------------------------------------------

(defn uber
  "Compile the server and pack it, with its dependencies and the static site, in `target/landing.jar`."
  [_]
  (clean nil)
  (let [basis (b/create-basis {:project "deps.edn"
                               :aliases [:env-prod]})]
    (b/copy-dir {:src-dirs ["src" "resources" "env/prod"]
                 :target-dir class-dir})
    (let [renames (fingerprint-assets! (str class-dir "/public"))]
      ;; asset paths also live in compiled data (`landing.pages.admin`); the w3c-validate handler
      ;; reads this map to find the fingerprinted URL
      (spit (io/file class-dir "cache_bust_manifest.edn") (with-out-str (pprint/pprint renames)))
      (println "Fingerprinted assets:" (count renames)))
    ;; the static files the server may serve, read by `landing.published`: landing's own public/,
    ;; never the public/ folder of a dependency
    (let [public (io/file class-dir "public")
          published (into (sorted-set)
                          (comp (filter #(.isFile ^File %)) (map #(str "/" (rel-path public %))))
                          (file-seq public))]
      (spit (io/file class-dir "published_files.edn") (with-out-str (pprint/pprint published)))
      (println "Published files:" (count published)))
    (b/compile-clj {:basis basis
                    :ns-compile '[landing.server]
                    :class-dir class-dir})
    (b/uber {:class-dir class-dir
             :uber-file uber-file
             :basis basis
             :main 'landing.server})
    (println "Jar built:" uber-file)))
