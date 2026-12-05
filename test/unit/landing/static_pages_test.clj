(ns landing.static-pages-test
  "Rules every static page (FR/EN pages, fragments, agora2) follows, checked on the files themselves.

  Every link that leaves the site says so (REQ-TRC-006): an arrow (class `external`) and a text read by
  screen readers (`ext-note`), which also says when the link opens a new tab. In agora2, hephaistox.fr is
  another site too. Every page offers the printable mode (REQ-IMP-001 to 003)."
  (:require
   [clojure.java.io :as io]
   [clojure.string  :as str]
   [clojure.test    :refer [deftest is testing]]))

(defn- pages
  []
  (->> (concat (file-seq (io/file "resources/public")) (file-seq (io/file "resources/fragments")))
       (filter #(re-find #"/(fr|en)/.*\.html$|\.(fr|en)\.html$" (.getPath %)))))

(defn- external?
  [path href]
  (and (re-find #"^https?://" href)
       (or (str/includes? path "/agora2/") (not (str/starts-with? href "https://hephaistox.fr")))))

(deftest external-links-are-announced-test
  (doseq [f (pages)
          :let [path (.getPath f)]
          [_ attrs inner] (re-seq #"(?s)<a\b([^>]*)>(.*?)</a>" (slurp f))
          :let [href (second (re-find #"href=\"([^\"]*)\"" attrs))]
          :when (and href (external? path href))]
    (testing (str path " " href)
      (is (re-find #"\bclass=\"external\b" attrs) "has the arrow")
      (is (str/includes? inner "class=\"ext-note\"") "has the text for screen readers")
      (when (str/includes? attrs "target=\"_blank\"")
        (is (re-find #"nouvel onglet|new tab" inner) "says it opens a new tab"))
      (when-let [label (second (re-find #"aria-label=\"([^\"]*)\"" attrs))]
        (is (re-find #"site externe|external site" label)
            "the aria-label, read instead of the text, says it too")))))

(deftest every-page-has-the-printable-mode-test
  (doseq [f (pages)
          :let [path (.getPath f)]
          :when (str/starts-with? path "resources/public/")
          :let [html (slurp f)]]
    (testing path
      (is (re-find #"<link [^>]*href=\"[./]*css/print\.css\"" html) "loads the printable layout")
      (is (not (re-find #"print\.css\"[^>]*media=\"print\"" html))
          "on screen too, where the printable mode uses it")
      (is (re-find #"<script src=\"[./]*js/printable\.js\"" html) "offers the printable mode"))))

(deftest usable-with-a-keyboard-test
  (doseq [f (pages)
          :let [path (.getPath f)]
          :when (str/starts-with? path "resources/public/")
          :let [html (slurp f)]]
    (testing path
      (let [[_ target] (re-find #"<body[^>]*>\s*<a class=\"skip-link\" href=\"#([^\"]+)\"" html)]
        (is target "the first link of the page skips to the content")
        (is (str/includes? html (str "id=\"" target "\"")) "and that content exists"))
      (is (not (re-find #"<i [^>]*onclick" html)) "no control a keyboard cannot reach")
      (is (not (re-find #"<button[^>]*switchLang" html))
          "the language choice is a real link, which works without JavaScript")
      (is (not (re-find #"\son[a-z]+=\"" html)) "no inline handler: the CSP refuses them")
      (is (not (re-find #"<script(?![^>]*\bsrc=)(?![^>]*type=\"application/ld\+json\")[^>]*>" html))
          "no inline script: the CSP refuses it (a JSON-LD block is data, never run)")
      (is (not (re-find #"<[a-zA-Z][^<>]*\sstyle=\"" html))
          "no style attribute: the CSP refuses it")
      (is (not (re-find #"<style[\s>]" html)) "no style element: the CSP refuses it"))))

(defn- accessible-name
  "The name a screen reader announces for a link or button: its aria-label, else its text and the alt
  of its images — without the « external site » note, which says where the link goes, not what it is."
  [attrs inner]
  (or (second (re-find #"aria-label=\"([^\"]*)\"" attrs))
      (-> inner
          (str/replace #"<span class=\"ext-note\">[^<]*</span>" "")
          (str/replace #"<img [^>]*alt=\"([^\"]*)\"[^>]*>" " $1 ")
          (str/replace #"<[^>]*>" "")
          (str/replace "&nbsp;" " ")
          str/trim)))

(deftest exposed-to-screen-readers-test
  (doseq [f (pages)
          :let [path (.getPath f)]
          :when (str/starts-with? path "resources/public/")
          :let [html (slurp f)
                levels (map #(parse-long (second %)) (re-seq #"<h([1-6])\b" html))]]
    (testing path
      (is (= 1 (count (filter #{1} levels))) "one <h1>")
      (is (re-find #"<main\b|role=\"main\"" html) "a main region")
      (is (re-find #"<nav\b" html) "a navigation region")
      (is (every? (fn [[a b]] (<= b (inc a))) (partition 2 1 levels)) "no heading level skipped")
      (is (not (re-find #"<i class=\"(?:fa|icon)[^\"]*\"(?![^>]*aria-hidden)" html))
          "icons are hidden from screen readers, their meaning carried by text")
      (doseq [[_ tag attrs inner] (re-seq #"(?s)<(a|button)\b([^>]*)>(.*?)</\1>" html)]
        (is (not (str/blank? (accessible-name attrs inner))) (str "<" tag attrs "> has a name"))))))

(deftest stable-and-resizable-layout-test
  (doseq [f (pages)
          :let [path (.getPath f)]
          :when (str/starts-with? path "resources/public/")
          :let [html (slurp f)]]
    (testing path
      (is (not (re-find #"<footer[^>]*style=\"[^\"]*[^-]height:" html))
          "the footer grows with its content: nothing is cut at 320px or 200%")
      (doseq [img (re-seq #"<img [^>]*>" html)]
        (is (and (re-find #"\bwidth=\"\d+\"" img) (re-find #"\bheight=\"\d+\"" img))
            (str img " reserves its place before it loads"))))))

(deftest font-sizes-follow-the-browser-test
  (doseq [css ["resources/public/css/custom.css"
               "resources/public/css/home.css"
               "resources/public/css/components.css"
               "resources/public/agora2/css/agora.css"]]
    (is (not (re-find #"font-size:\s*[\d.]+px" (slurp css))) css)))
