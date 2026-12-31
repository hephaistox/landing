#!/usr/bin/env bb
;; Fragment injection for the static site.
;;
;; `update-website`: for each page in resources/public/{fr,en,pl}, replace
;; the content between BEGIN/END markers with the matching fragment from
;; tools/fragments/, substituting {LANG_ROOT} based on the page's
;; depth from the language root. In the menu, the link to the page itself
;; gets aria-current="page".
;;
;; `update-website --check`, in `bb gha`: writes nothing, fails when a page does not hold the current fragments
;; (socle:REQ-LIV-007).

(ns fragments
  (:require [babashka.fs :as fs]
            [clojure.string :as str]))

(def public-root "resources/public")
(def frag-root   "tools/fragments")

(def langs ["fr" "en" "pl"])

(def fragments-spec
  {"HEADER" {}
   "ARTICLE-HEADER" {}
   "FOOTER" {}
   "LEFT-MENU" {}})

(defn page-depth
  "How many directories deep `page` lives under <public-root>/<lang>/."
  [public-rel]
  (let [parts (str/split public-rel #"/")]
    (- (count parts) 2)))

(defn lang-root-prefix [depth]
  (apply str (repeat depth "../")))

(defn substitute-lang-root [s prefix]
  (str/replace s "{LANG_ROOT}" prefix))

(defn replace-between-markers
  "Replace content between <!-- BEGIN:NAME --> and <!-- END:NAME --> in `s`
  with `replacement`. Markers are kept. If markers are absent, returns `s`."
  [s frag-name replacement]
  (let [pat (re-pattern (str "(?s)(<!-- BEGIN:" frag-name " -->\\n?).*?(<!-- END:" frag-name " -->)"))
        repl (java.util.regex.Matcher/quoteReplacement
              (str replacement (when-not (str/ends-with? replacement "\n") "\n")))]
    (str/replace s pat (str "$1" repl "$2"))))

(defn same-but-spaces?
  "Whether two texts differ only by their spaces and line breaks: `bb format` lays a fragment out as deep as the page
  holds it."
  [a b]
  (let [bare #(str/replace % #"\s+" "")]
    (= (bare a) (bare b))))

(defn mark-current
  "The menu `frag` with the link to `page-path`, the page holding it, told as the current one, to the eye and to screen
  readers."
  [frag page-path]
  (let [dir (fs/parent page-path)
        page (fs/normalize (fs/absolutize page-path))]
    (str/replace frag
                 #"(<a\b[^>]*\shref=\"([^\"#:]+)\")"
                 (fn [[whole _ href]]
                   (if (= page (fs/normalize (fs/absolutize (fs/path dir href))))
                     (str whole " aria-current=\"page\"")
                     whole)))))

(defn updated-page
  "The content of `page-path` with the current fragments."
  [page-path lang]
  (let [content (slurp (str page-path))
        rel    (str (fs/relativize public-root page-path))
        depth  (page-depth rel)
        prefix (lang-root-prefix depth)]
    (loop [content content
           [[name _] & rest] (seq fragments-spec)]
      (if name
        (let [frag-file (fs/path frag-root (str (str/lower-case name) "." lang ".html"))]
          (if (fs/exists? frag-file)
            (let [frag (cond-> (substitute-lang-root (slurp (str frag-file)) prefix)
                         (= "LEFT-MENU" name) (mark-current page-path))]
              (recur (replace-between-markers content name frag) rest))
            (recur content rest)))
        content))))

(defn stale-pages
  "The pages whose fragments are not the current ones, each with its content once updated."
  []
  (for [lang langs
        page (fs/glob (fs/path public-root lang) "**.html")
        :let [content (updated-page page lang)]
        :when (not (same-but-spaces? content (slurp (str page))))]
    [(str page) content]))

(defn update-website! []
  (println "update-website: injecting fragments…")
  (doseq [[page content] (stale-pages)]
    (spit page content)
    (println "  updated" page)))

(defn check! []
  (if-let [stale (seq (map first (stale-pages)))]
    (do (println "Pages without the current fragments, run bb update-website:")
        (run! #(println " " %) stale)
        (System/exit 1))
    (println "Every page holds the current fragments")))

(if (= ["--check"] *command-line-args*) (check!) (update-website!))
