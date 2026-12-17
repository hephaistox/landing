(ns build
  "Builds the standalone jar: `clojure -T:build uber`."
  (:require
   [clojure.data.json       :as json]
   [clojure.edn             :as edn]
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

(def kept-originals
  "Files a browser asks for at their own address, whatever the pages cite."
  #{"favicon.ico" "apple-touch-icon.png"})

(defn- drop-unnamed-originals!
  "Delete the original of each fingerprinted image, font or icon that no published text still names: the
  pages cite its copy, and the original would be delivered for nothing (socle:REQ-LIV-002). One that an
  absolute address still names (`og:image`, the manifest, the sitemap) or that browsers ask for by
  themselves (`kept-originals`) stays."
  [^File public leaves]
  (let [texts (for [^File f (file-seq public)
                    :when (and (.isFile f) (re-find #"\.(html|css|js|json|xml|txt)$" (.getName f)))]
                (slurp f))]
    (doseq
      [[original copy] leaves
       :let [named? (fn [path] (some #(str/includes? % path) texts))]
       :when (and (not= original copy) (not (kept-originals original)) (not (named? original)))]
      (io/delete-file (io/file public original)))))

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
            :let [updated (rewrite-page html page renames)]
            :when (not= html updated)]
      (spit (io/file public page) updated))
    (drop-unnamed-originals! public leaves)
    renames))

;; ---------------------------------------------------------------------------
;; Demonstrators (webjars of auto-sim)
;; ---------------------------------------------------------------------------
;; A demonstrator is built by auto-sim, which publishes it on GitHub Packages as a jar of resources under
;; `public/demos/<name>` (auto-sim#47). The landing builds no JavaScript of auto-sim: it copies those files
;; into its own `public/` before the fingerprinting, so they are published, and cached, as its other assets.
;; The jars are declared in the `:demos` alias of deps.edn, at a pinned version; only this build resolves
;; it, with the GitHub Packages repository below. GitHub asks for a token even for a public package: the
;; server `github` of `~/.m2/settings.xml` gives it (EXPLOITATION.md).

(def demos-repos
  "Where auto-sim publishes its webjars."
  {"github" {:url "https://maven.pkg.github.com/hephaistox/auto-sim"}})

(defn- demos-basis
  "The basis of the webjars of the `:demos` alias alone: no other dependency, no other repository."
  []
  (b/create-basis {:root nil
                   :user nil
                   :project {:deps (get-in (edn/read-string (slurp "deps.edn"))
                                           [:aliases :demos :extra-deps])
                             :mvn/repos demos-repos}}))

(defn copy-demos!
  "Copy the `public/demos/**` files of each webjar of the `:demos` alias under `target-dir`. Returns the
  number of files copied."
  [target-dir]
  (let [basis (demos-basis)
        jars (for [[_ {:keys [paths]}] (:libs basis) p paths :when (str/ends-with? p ".jar")] p)]
    (reduce +
            (for [jar jars]
              (with-open [z (java.util.zip.ZipFile. ^String jar)]
                (count (for [^java.util.zip.ZipEntry e (enumeration-seq (.entries z))
                             :when (and (not (.isDirectory e))
                                        (str/starts-with? (.getName e) "public/demos/"))]
                         (let [to (io/file target-dir (.getName e))]
                           (io/make-parents to)
                           (with-open [in (.getInputStream z e)] (io/copy in to))
                           to))))))))

(defn demos
  "The demonstrators for the development server: `clojure -T:build demos` copies them under
  `target/demos/public/demos`, which the `:env-dev` alias puts on the classpath (`landing.published`)."
  [_]
  (b/delete {:path "target/demos"})
  (println "Demonstrators copied:" (copy-demos! "target/demos") "files in target/demos"))

;; ---------------------------------------------------------------------------
;; Jar
;; ---------------------------------------------------------------------------

;; ---------------------------------------------------------------------------
;; Jar contents check (socle:REQ-CHD-003)
;; ---------------------------------------------------------------------------

(def jar-must-contain
  "Entries without which the jar does not run or serves nothing."
  ["landing/server__init.class"
   "published_files.edn"
   "commit.txt"
   "public/fr/index.html"
   "public/en/index.html"
   "log4j2.properties"])

(def jar-must-match
  "Entries the jar must hold under a name of their own: the demonstrators' bundles, fingerprinted."
  {"the Monte-Carlo demonstrator" #"^public/demos/montecarlo/js/montecarlo\.[0-9a-f]{8}\.js$"})

(def unused-libraries
  "Libraries the dependencies would bring and no namespace of the server asks for (socle:REQ-LIV-003): an HTTP
  client, websockets, development middleware (code reloading, stack traces in pages), the browser side
  and the other schema libraries of the router (not `reitit/spec` nor `reitit/interceptor`, which
  are part of reitit-core), test and pretty-printing tools. They are excluded in
  `deps.edn`; one that comes back, through a new dependency, stops the build."
  #"^(clj_http|org/apache/http|taoensso/sente|ns_tracker|clj_stacktrace|ring/middleware/(reload|stacktrace|lint)|reitit/(frontend|dev|coercion/(spec|schema)|http|interceptor/sieppari)|spec_tools|schema|lambdaisland/deep_diff|expound|puget|fipp|clojure/test/check|clojure/tools/namespace|leiningen)(/|\.clj)")

(def jar-must-not-contain
  "Patterns of entries the jar must never carry: landing's sources, the fragments its pages are built
  from, ClojureScript and its compiler, linter configuration, source maps, Finder files, office
  documents, the Java sources, protocol files and READMEs libraries ship, a test, an unused library."
  {"a source of landing" #"^(landing|env)/.*\.clj[sc]?$"
   "a build fragment" #"^fragments/"
   "ClojureScript" #"\.cljs$|^cljs/core\.|^goog/|^com/google/javascript/"
   "linter configuration" #"clj-kondo\.exports/"
   "a source map" #"\.map$"
   "a Finder file" #"(^|/)\.DS_Store$"
   "an office document" #"\.(docx?|xlsx?|pptx?|odt)$"
   "a Java source" #"\.java$"
   "a protocol file" #"\.proto$"
   "a library's documentation" #"(?i)(^|/)(README|CONTRIBUTING|CHANGELOG|CHANGES)(\.[a-z]+)?$"
   "a test" #"_test\.clj[sc]?$"
   "an unused library" unused-libraries})

(defn jar-problems
  "What is wrong with a jar whose entry names are `entries`: missing entries, forbidden ones."
  [entries]
  (let [present (set entries)]
    (concat
     (for [e jar-must-contain :when (not (present e))] (str "missing: " e))
     (for [[what re] jar-must-match
           :when (not (some #(re-find re %) entries))]
       (str "missing: " what))
     (for [[what re] jar-must-not-contain e entries :when (re-find re e)] (str what ": " e)))))

(defn check-jar!
  "Fail the build when the jar's contents are not what may be delivered: Clever Cloud then does not
  deploy it."
  [jar]
  (let [entries (with-open [z (java.util.zip.ZipFile. ^String jar)]
                  (mapv #(.getName ^java.util.zip.ZipEntry %) (enumeration-seq (.entries z))))
        problems (jar-problems entries)]
    (when (seq problems)
      (run! println (take 20 problems))
      (throw (ex-info (str "The jar holds what it must not, or lacks what it needs: "
                           (count problems)
                           " problem(s)")
                      {:problems (vec (take 20 problems))})))
    (println "Jar contents checked:" (count entries) "entries")))

;; ********************************************************************************
;; Measures of the version, shown on the Performances page (socle:REQ-CHD-006, socle:REQ-PRF-004)
;; ********************************************************************************

(def measures-url
  "Where the Audit workflow publishes the report of each commit of la: the `measures` branch of this public
  repository, read without a token."
  "https://raw.githubusercontent.com/hephaistox/landing/refs/heads/measures/audit-%s.json")

(defn- build-commit
  "The commit being built: Clever Cloud gives it as `COMMIT_ID`; elsewhere, git's."
  []
  (or (not-empty (System/getenv "COMMIT_ID"))
      (try (str/trim (:out (b/process {:command-args ["git" "rev-parse" "HEAD"]
                                       :out :capture})))
           (catch Exception _ nil))))

(defn- fetch-measures
  "The audit report of `commit`, or nil when it is not published (yet): the build goes on without it. A
  refusal that may pass (429, 5xx, a network error) is tried again, 3 times in all, 5 then 10 s apart
  (socle:REQ-CHD-011); a report that does not exist (404) is not."
  [commit]
  (loop [attempt 1]
    (let [result (try (let [c (doto ^java.net.HttpURLConnection
                                    (.openConnection (java.net.URL. (format measures-url commit)))
                                (.setConnectTimeout 5000)
                                (.setReadTimeout 10000)
                                (.setInstanceFollowRedirects true))
                            status (.getResponseCode c)]
                        (cond
                          (= 200 status) (json/read-str (slurp (.getInputStream c)) :key-fn keyword)
                          (or (= 429 status) (<= 500 status)) ::retry
                          :else nil))
                      (catch Exception e
                        (println "Measures of" commit "not read:" (ex-message e))
                        ::retry))]
      (if (and (= ::retry result) (< attempt 3))
        (do (Thread/sleep (long (* attempt 5000))) (recur (inc attempt)))
        (when-not (= ::retry result) result)))))

(def ^:private page-names
  {"fr" {"index" "Accueil"
         "rivalis" "Conseil aux TPE"
         "projets" "Projets informatiques"
         "realisations" "Réalisations"
         "contacts" "Contact"
         "about-site" "Performances"}
   "en" {"index" "Home"
         "rivalis" "Small business coaching"
         "projets" "IT projects"
         "realisations" "Achievements"
         "contacts" "Contact"
         "about-site" "Performance"}})

(def ^:private texts
  {"fr"
   {:intro
    "Mesures de la version en ligne (commit %s), prises le %s par la chaîne de déploiement, sur chaque page principale en mode clair et en mode sombre."
    :head ["Page"
           "Poids (seuil %s Ko)"
           "JavaScript (seuil %s Ko)"
           "EcoIndex (seuil %s)"
           "Code utile, CSS / JavaScript (seuil %s %%)"
           "Défauts d'accessibilité, clair / sombre (seuil 0)"]
    :all-pages
    "Contrôle d'accessibilité de toutes les pages du site (%s), en mode clair et en mode sombre, à %s pixels de large : %s défaut(s)."
    :missing
    "Les mesures de cette version ne sont pas encore publiées : la chaîne de déploiement les ajoute à la version suivante."
    :months ["janvier"
             "février"
             "mars"
             "avril"
             "mai"
             "juin"
             "juillet"
             "août"
             "septembre"
             "octobre"
             "novembre"
             "décembre"]}
   "en"
   {:intro
    "Measures of the version online (commit %s), taken on %s by the deployment chain, on each main page in light and dark mode."
    :head ["Page"
           "Weight (threshold %s KB)"
           "JavaScript (threshold %s KB)"
           "EcoIndex (threshold %s)"
           "Code used, CSS / JavaScript (threshold %s%%)"
           "Accessibility defects, light / dark (threshold 0)"]
    :all-pages
    "Accessibility check of every page of the site (%s), in light and dark mode, %s pixels wide: %s defect(s)."
    :missing
    "The measures of this version are not published yet: the deployment chain adds them to the next version."
    :months ["January"
             "February"
             "March"
             "April"
             "May"
             "June"
             "July"
             "August"
             "September"
             "October"
             "November"
             "December"]}})

(defn- day-text
  [lang iso]
  (let [[_ y m d] (re-find #"^(\d{4})-(\d{2})-(\d{2})" iso)
        month (get-in texts [lang :months (dec (parse-long m))])]
    (if (= "fr" lang) (str (parse-long d) " " month " " y) (str month " " (parse-long d) ", " y))))

(defn measures-html
  "The HTML of the measures in `lang`, from the audit `report` (nil: not published)."
  [lang commit report]
  (let [{:keys [intro head missing all-pages]} (texts lang)]
    (if-not report
      (str "<p>" missing "</p>")
      (let [{:keys [pageKb jsKb ecoindex usedCodePct]} (:thresholds report)
            by-page (group-by :page (:results report))
            rows (for [page (distinct (map :page (:results report)))
                       :let [results (by-page page)]
                       :when (str/starts-with? page (str "/" lang "/"))
                       :let [slug (second (re-find #"/([a-z-]+)\.html$" page))
                             light (first (filter #(= "light" (:mode %)) results))
                             dark (first (filter #(= "dark" (:mode %)) results))
                             s (:sobriety light)]]
                   (str "<tr><td>"
                        (get-in page-names [lang slug] slug)
                        "</td>"
                        "<td>"
                        (:kb s)
                        "</td><td>"
                        (:jsKb s)
                        "</td>"
                        "<td>"
                        (get-in s [:ecoindex :grade])
                        " ("
                        (get-in s [:ecoindex :score])
                        ")</td>"
                        "<td>"
                        (if-let [{:keys [total css js]} (:usedCode s)]
                          (str total (if (= "fr" lang) " % (" "% (") css " / " js ")")
                          "–")
                        "</td><td>"
                        (get-in light [:accessibility :defects])
                        " / "
                        (get-in dark [:accessibility :defects])
                        "</td></tr>"))]
        (str "<p>"
             (format intro (subs commit 0 7) (day-text lang (:date report)))
             "</p>\n"
             ;; a region that scrolls on a narrow screen: reachable from the keyboard, and named
             "<div class=\"measures\" tabindex=\"0\" role=\"region\" aria-label=\""
             (if (= "fr" lang) "Mesures par page" "Measures per page")
             "\"><table>\n<thead><tr>" (str/join (map
                                                  #(str "<th scope=\"col\">" (format %1 %2) "</th>")
                                                  head
                                                  ["" pageKb jsKb ecoindex (or usedCodePct 70) ""]))
             "</tr></thead>\n<tbody>\n" (str/join "\n" rows)
             "\n</tbody></table></div>"
             (when-let [{:keys [pages widths results]} (:accessibility report)]
               (when (pos? (or pages 0))
                 (str "\n<p>"
                      (format all-pages
                              pages
                              (str/join (if (= "fr" lang) " et " " and ") widths)
                              ;; the main pages at their first width are measured above, not again
                              (reduce +
                                      (map #(get-in % [:accessibility :defects] 0)
                                           (concat results (:results report)))))
                      "</p>"))))))))

(defn- inject-measures!
  "Write the measures of this commit between the MEASURES markers of the Performances pages, in
  `class-dir` only: the source pages keep the markers."
  []
  (let [commit (build-commit)
        report (when commit (fetch-measures commit))]
    (println "Measures of" commit ":" (if report "found" "not published"))
    (doseq [lang ["fr" "en"]
            :let [f (io/file class-dir "public" lang "articles" "about-site.html")]
            :when (.exists f)]
      (spit f
            (str/replace (slurp f)
                         #"(?s)(<!-- BEGIN:MEASURES -->).*?(<!-- END:MEASURES -->)"
                         (str "$1\n"
                              (str/re-quote-replacement (measures-html lang (or commit "") report))
                              "\n$2"))))))

(defn uber
  "Compile the server and pack it, with its dependencies and the static site, in `target/landing.jar`."
  [_]
  (clean nil)
  (let [basis (b/create-basis {:project "deps.edn"
                               :aliases [:env-prod]})]
    ;; resources only: the code is AOT-compiled below, its sources are not delivered (socle:REQ-LIV-001),
    ;; nor the fragments `bb update-website` builds the pages from
    (b/copy-dir {:src-dirs ["resources"]
                 :target-dir class-dir})
    (b/delete {:path (str class-dir "/fragments")})
    ;; the demonstrators of auto-sim, published and fingerprinted as landing's own files
    (println "Demonstrators copied:" (copy-demos! class-dir) "files")
    ;; the commit this jar is, which `/version` tells (socle:REQ-CHD-007)
    (spit (io/file class-dir "commit.txt") (or (build-commit) "unknown"))
    (inject-measures!)
    (let [renames (fingerprint-assets! (str class-dir "/public"))]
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
             :main 'landing.server
             ;; of no use to a JVM server (socle:REQ-LIV-001, socle:REQ-LIV-003): the ClojureScript side of
             ;; libraries, linter configuration they ship, source maps, Finder files, Java sources,
             ;; protocol files and the libraries' own documentation
             :exclude [".*\\.cljs$"
                       ".*clj-kondo\\.exports/.*"
                       "(?i)(^|.*/)\\.DS_Store$"
                       ".*\\.map$"
                       ".*\\.java$"
                       ".*\\.proto$"
                       "(?i)(^|.*/)(README|CONTRIBUTING|CHANGELOG|CHANGES)(\\.[a-z]+)?$"]})
    (check-jar! uber-file)
    (println "Jar built:" uber-file)))
