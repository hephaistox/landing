(ns landing.static-pages-test
  "Rules every static page (FR/EN pages, fragments) follows, checked on the files themselves.

  Every link that leaves the site says so (socle:REQ-TRC-006): an arrow (class `external`) and a text read by
  screen readers (`ext-note`), which also says when the link opens a new tab. Every page offers the printable mode (socle:REQ-IMP-001 to 003)."
  (:require
   [clojure.java.io :as io]
   [clojure.string  :as str]
   [clojure.test    :refer [deftest is testing]]))

(defn- pages
  []
  (->> (concat (file-seq (io/file "resources/public")) (file-seq (io/file "resources/fragments")))
       (filter #(re-find #"/(fr|en)/.*\.html$|\.(fr|en)\.html$" (.getPath %)))))

(defn- external?
  [_path href]
  (and (re-find #"^https?://" href) (not (str/starts-with? href "https://hephaistox.fr"))))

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

(deftest every-page-offers-the-display-mode-test
  (doseq [f (pages)
          :let [path (.getPath f)]
          :when (str/starts-with? path "resources/public/")
          :let [html (slurp f)]]
    (testing path
      (is (re-find #"<script src=\"/js/theme\.js\"" html) "loads the choice of the display mode")
      (is
       (re-find #"\sdata-lang=\"|<main\b|role=\"main\"" html)
       "has a place for it: the language links, else the start of the content (socle:REQ-AFF-001)"))))

(deftest a-video-is-reachable-without-javascript-test
  (doseq [f (pages)
          :let [html (slurp f)]
          [_ id] (re-seq
                  #"data-video-consent data-src=\"https://www\.youtube-nocookie\.com/embed/([\w-]+)"
                  html)]
    (is (str/includes? html (str "href=\"https://www.youtube.com/watch?v=" id "\""))
        (str (.getPath f) ": a plain link leads to the video the button loads (socle:REQ-SOB-001)"))
    (is
     (re-find (re-pattern
               (str "class=\"video-slot\" hidden data-video-consent data-src=\"[^\"]*/embed/" id))
              html)
     (str (.getPath f)
          ": hidden until its script shows it: without JavaScript its button would do nothing"))))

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
      (doseq [svg (re-seq #"<svg\b[^>]*>" html)]
        (is (re-find #"aria-hidden=\"true\"|aria-label=\"[^\"]+\"|aria-labelledby=\"[^\"]+\"" svg)
            (str svg " is hidden from screen readers, or has a name")))
      (doseq [nav (re-seq #"<nav\b[^>]*>" html)]
        (is (re-find #"aria-label=\"[^\"]+\"" nav)
            (str nav " has a name that tells it from the others")))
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

(deftest icon-fonts-never-replace-a-displayed-text-test
  (doseq [font ["solid" "brands"]]
    (is (re-find #"font-display: optional"
                 (slurp (str "resources/public/fontawesome/css/" font ".css")))
        (str font ": a font that comes late is not swapped in (socle:REQ-AFF-014)")))
  (doseq [f (pages)
          :let [path (.getPath f)]
          :when (str/starts-with? path "resources/public/")
          :let [html (slurp f)
                icons (map second (re-seq #"<i class=\"([^\"]*\bfa\b[^\"]*)\"" html))]
          [font used?] {"fa-brands-400" (some #(str/includes? % "fa-brands") icons)
                        "fa-solid-900" (some #(not (str/includes? % "fa-brands")) icons)}
          :when used?]
    (is (re-find (re-pattern
                  (str "<link href=\"[./]*fontawesome/webfonts/"
                       font
                       "\\.woff2\" rel=\"preload\" as=\"font\" type=\"font/woff2\" crossorigin>"))
                 html)
        (str path " preloads " font ", the font of its icons"))))

(deftest links-open-in-the-page-or-a-new-tab-test
  (doseq [f (pages)
          target (map second (re-seq #"\starget=\"([^\"]*)\"" (slurp f)))]
    (is (= "_blank" target)
        (str (.getPath f) ": the only target is a new tab, which the link announces"))))

(deftest font-sizes-follow-the-browser-test
  (doseq [css ["resources/public/css/custom.css"
               "resources/public/css/home.css"
               "resources/public/css/components.css"]]
    (is (not (re-find #"font-size:\s*[\d.]+px" (slurp css))) css)))
