(ns landing.delivered-files-test
  "What the site publishes is what its pages use (socle:REQ-LIV-002), and each third-party file is one the
  updates follow (socle:REQ-MAJ-001). That `ASSETS.md` names each of them is checked by `bb resources`
  (socle:REQ-EXP-015)."
  (:require
   [clojure.java.io :as io]
   [clojure.set     :as set]
   [clojure.string  :as str]
   [clojure.test    :refer [deftest is]]
   [jsonista.core   :as json]))

(def ^:private public (io/file "resources/public"))

(defn- files [^java.io.File dir] (filter #(.isFile ^java.io.File %) (file-seq dir)))

(defn- path [^java.io.File f] (subs (.getPath f) (inc (count (.getPath ^java.io.File public)))))

(def fetched-by-address
  "Files no page cites because a robot or a browser asks for them at their own address."
  #{"robots.txt" "sitemap.xml" "favicon.ico" "ms50059387.txt"})

(deftest every-published-file-is-cited-test
  (let [texts (for [^java.io.File f (concat (files public) (files (io/file "src")))
                    :when (re-find #"\.(html|css|js|json|xml|txt|clj[cs]?)$" (.getName f))]
                [(.getPath f) (slurp f)])]
    (doseq [^java.io.File f (files public)
            :let [p (path f)]
            ;; a demonstrator's voice is named by its bundle at run time, never written out whole
            :when (not (or (str/ends-with? p ".html")
                           (fetched-by-address p)
                           (str/starts-with? p "demos/montecarlo/voice/")))]
      (is (some (fn [[from text]] (and (not= from (.getPath f)) (str/includes? text (.getName f))))
                texts)
          (str p
               " is published and nothing cites it: remove it, or keep its source under tools/")))))

(deftest the-icon-font-is-the-version-the-updates-follow-test
  (let [wanted (get-in (json/read-value (slurp "package.json"))
                       ["devDependencies" "@fortawesome/fontawesome-free"])
        delivered (second (re-find #"Font Awesome Free ([0-9.]+)"
                                   (slurp (io/file public "fontawesome/css/fontawesome.css"))))]
    (is (some? wanted) "package.json names Font Awesome, so Dependabot proposes its new versions")
    (is (= wanted delivered)
        (str "the icons delivered are Font Awesome "
             delivered
             ", package.json asks for "
             wanted
             ": run npm ci then tools/fa_subset.py (ASSETS.md)"))))

(deftest every-page-is-checked-for-accessibility-test
  ;; socle:REQ-ACC-001: the Audit runs axe-core on every published page, not on the main pages only
  (let [listed (set (get (json/read-value (slurp "audit.json")) "a11yPages"))]
    (doseq [^java.io.File f (files public)
            :let [p (path f)]
            :when (str/ends-with? p ".html")]
      (is (listed (str "/" p))
          (str "/" p " is published and audit.json's a11yPages does not list it")))))

(deftest the-icons-delivered-are-those-the-pages-use-test
  ;; socle:REQ-LIV-007: the reduced style sheets are committed, not built: they must follow the pages
  (let [icons (fn [re texts] (set (map second (mapcat #(re-seq re %) texts))))
        named (icons #"\bfa-([a-z0-9-]+)"
                     (for [^java.io.File f (concat (files public)
                                                   (files (io/file "tools/fragments")))
                           :when (re-find #"\.html$|/js/[^/]+\.js$" (.getPath f))
                           :when (not (str/includes? (.getPath f) "/demos/"))]
                       (slurp f)))
        ruled (fn [dir]
                (icons #"(?s)\.fa-([a-z0-9-]+)(?=(?:,\s*\.fa-[a-z0-9-]+)*\s*\{\s*--fa:)"
                       (for [css ["fontawesome" "brands" "solid"]]
                         (slurp (io/file dir (str css ".css"))))))
        source (ruled "node_modules/@fortawesome/fontawesome-free/css")
        delivered (ruled (io/file public "fontawesome/css"))]
    (is (seq delivered))
    (is (= (set/intersection named source) delivered)
        "the icons changed: run tools/fa_subset.py and deliver its files")))
