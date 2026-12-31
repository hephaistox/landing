(ns landing.static-pages-test
  "Rules every static page (pages of each language, fragments) follows, checked on the files themselves.

  Every link that leaves the site says so (socle:REQ-TRC-006): an arrow (class `external`) and a text read by
  screen readers (`ext-note`), which also says when the link opens a new tab. Every page offers the printable mode (socle:REQ-IMP-001 to 003)."
  (:require
   [clojure.java.io  :as io]
   [clojure.string   :as str]
   [clojure.test     :refer [deftest is testing]]
   [landing.language :as language]))

(defn- pages
  []
  (->> (concat (file-seq (io/file "resources/public")) (file-seq (io/file "tools/fragments")))
       (filter #(re-find #"/(fr|en|pl)/.*\.html$|\.(fr|en|pl)\.html$" (.getPath %)))))

(defn- external?
  [_path href]
  (and (re-find #"^https?://" href) (not (str/starts-with? href "https://hephaistox.fr"))))

(deftest every-language-has-the-same-pages-test
  ;; REQ-LND-003
  (let [names (fn [lang]
                (let [dir (io/file "resources/public" lang)]
                  (->> (file-seq dir)
                       (filter #(str/ends-with? (.getName %) ".html"))
                       (map #(str (.relativize (.toPath dir) (.toPath %))))
                       set)))]
    (doseq [lang language/languages] (is (= (names language/default-lang) (names lang)) lang))))

(deftest a-page-names-its-languages-test
  ;; socle:REQ-LAN-003: each language of a page has its address and tells the others
  (doseq [lang language/languages
          f (file-seq (io/file "resources/public" lang))
          :when (str/ends-with? (.getName f) ".html")
          :let [html (slurp f)
                page (subs (.getPath f) (count (str "resources/public/" lang)))]]
    (testing (.getPath f)
      (is (str/includes? html (str "<html lang=\"" lang "\">")))
      (when-let [locale (second (re-find #"og:locale\" content=\"([^\"]*)" html))]
        (is (= (language/og-locale lang) locale)))
      (doseq [other language/languages]
        (is (str/includes?
             html
             (str "hreflang=\"" other "\" href=\"https://hephaistox.fr/" other page "\"")))))))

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
        (is (re-find #"nouvel onglet|new tab|nowa karta" inner) "says it opens a new tab"))
      (when-let [label (second (re-find #"aria-label=\"([^\"]*)\"" attrs))]
        (is (re-find #"site externe|external site|strona zewnętrzna" label)
            "the aria-label, read instead of the text, says it too")))))

(deftest every-page-has-the-printable-mode-test
  (doseq [f (pages)
          :let [path (.getPath f)]
          :when (str/starts-with? path "resources/public/")
          :let [html (slurp f)]]
    (testing path
      (is (re-find #"<link [^>]*href=\"[./]*css/print\.css\"[^>]* media=\"print\" data-printable>"
                   html)
          "loads the printable layout, for the printer until the script applies it to the screen")
      (is (re-find #"<button [^>]*data-print-exit hidden>" html) "has the button that leaves it")
      (is (re-find #"<button [^>]*data-print hidden>" html) "has the button that shows it")
      (is (re-find #"<script src=\"[./]*js/printable\.js\"" html) "offers the printable mode"))))

(deftest every-page-offers-the-display-mode-test
  (doseq [f (pages)
          :let [path (.getPath f)]
          :when (str/starts-with? path "resources/public/")
          :let [html (slurp f)]]
    (testing path
      (is
       (= 1 (count (re-seq #"<!-- PREFERENCES -->" html)))
       "has the place of the lists, display mode and language (socle:REQ-AFF-001, socle:REQ-LAN-009)")
      (is (str/includes? html "<script src=\"/js/preferences.js\"") "applies a choice at once"))))

(deftest every-page-has-the-menu-test
  ;; socle:REQ-COD-003: one header and one menu, the fragments, on every page; the home and error pages have the
  ;; header bar instead
  (doseq [f (pages)
          :let [path (.getPath f)]
          :when (str/includes? path "/articles/")
          :let [html (slurp f)]]
    (testing path
      (is (str/includes? html "BEGIN:ARTICLE-HEADER") "the common header")
      (is (str/includes? html "id=\"menu-sidebar\"") "the common menu")
      (is
       (re-find
        #"(?s)<button[^>]*\sdata-menu\s[^>]*aria-controls=\"menu-sidebar\"[^>]*>.*?</button>\s*<nav"
        html)
       "its button, just before it: the keyboard goes from one to the other")
      (when-not (str/includes? path "contact-validated")
        (is (= 1 (count (re-seq #"aria-current=\"page\"" html)))
            "its link in the menu told as current")))))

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

(deftest a-title-in-another-language-says-it-test
  ;; socle:REQ-ACC-011: a screen reader reads it with that language's voice
  (let [page
        #(str/replace (slurp (str "resources/public/" % "/articles/publications.html")) #"\s+" " ")]
    (doseq [title ["A memetic algorithm for the job-shop"
                   "An MILP for scheduling problems"
                   "European Journal of Operational Research"]]
      (doseq [lang ["fr" "pl"]]
        (is (re-find (re-pattern (str "lang=\"en\" ?> ?" title)) (page lang))
            (str lang " " title))))
    (doseq [lang ["en" "pl"]]
      (is (re-find #"lang=\"fr\" ?> ?Le problème de jobshop" (page lang)) lang))))

(deftest links-to-another-application-are-announced-test
  ;; socle:REQ-TRC-006: an icon (class `opens-app`) and a text read by screen readers
  (doseq [f (pages)
          [_ attrs inner] (re-seq #"(?s)<a\b([^>]*\bhref=\"(?:mailto|tel):[^>]*)>(.*?)</a\s*>"
                                  (slurp f))]
    (testing (str (.getPath f) attrs)
      (is (re-find #"\bclass=\"opens-app\b" attrs) "has the icon")
      (is (str/includes? inner "class=\"ext-note\"") "has the text for screen readers"))))

(deftest a-demonstrator-says-what-it-shows-without-javascript-test
  ;; socle:REQ-SOB-001
  (doseq [lang language/languages
          :let [html (slurp (str "resources/public/" lang "/articles/montecarlo.html"))
                fallback (second (re-find #"(?s)<noscript\s*>(.*?)</noscript\s*>" html))]]
    (testing lang
      (is (re-find (re-pattern (str "images/preview/montecarlo-" lang "\\.png")) (str fallback)))
      (is (re-find #"alt=\"[^\"]{40,}\"" (str fallback)) "the image is described")
      (is (<= 3 (count (re-seq #"<p\b" (str fallback)))) "a short text says what it shows"))))

(deftest a-style-sheet-only-holds-rules-the-site-uses-test
  ;; socle:REQ-SOB-004: W3.CSS is reduced, and stays so
  (let [read-all (fn [dir re]
                   (->> (file-seq (io/file dir))
                        (filter #(re-find re (.getPath %)))
                        (map slurp)))
        named (->> (concat (map slurp (pages))
                           (read-all "resources/public/js" #"\.js$")
                           (read-all "resources/public/demos" #"\.js$")
                           (read-all "src" #"\.cljc?$")
                           [((requiring-resolve 'landing.preferences/stamp)
                             "<!-- PREFERENCES -->"
                             "/fr/index.html"
                             "fr"
                             :auto)])
                   (mapcat #(re-seq #"[\w-]+" %))
                   set)]
    (doseq [css (file-seq (io/file "resources/public/css"))
            :when (.isFile css)
            :let [rules (-> (slurp css)
                            (str/replace #"(?s)/\*.*?\*/" "")
                            (str/replace #"\{[^{}]*\}" "{}"))]
            [_ used] (re-seq #"[.#]([A-Za-z_][\w-]*)" rules)
            :when (not (named used))]
      (is false (str (.getName css) ": nothing uses « " used " », remove its rules")))))

;; A rule moving something on hover or by an animation, and the block that stops it.
(deftest reduced-motion-stops-every-movement-test
  ;; socle:REQ-ACC-018
  (let [css (-> (str/join "\n"
                          (map #(slurp (str "resources/public/css/" %)) ["custom.css" "home.css"]))
                (str/replace #"(?s)/\*.*?\*/" "")
                (str/replace #"(?s)@keyframes[^{]*\{(?:[^{}]*\{[^{}]*\})*\s*\}" ""))
        reduce-block #"(?s)@media \(prefers-reduced-motion: reduce\) \{((?:[^{}]*\{[^{}]*\})*)\s*\}"
        selectors (fn [text declaration]
                    (set (for [[_ names body] (re-seq #"([^{}]+)\{([^{}]*)\}" text)
                               :when (re-find declaration body)
                               selector (str/split names #",")]
                           (str/trim selector))))
        stopped (str/join "\n" (map second (re-seq reduce-block css)))
        moving (str/replace css reduce-block "")]
    (testing "a displacement"
      (is (seq (selectors moving #"(?m)^\s*transform:\s*(?!none)")))
      (is (empty? (remove (selectors stopped #"transform:\s*none")
                          (selectors moving #"(?m)^\s*transform:\s*(?!none)")))))
    (testing "an animation"
      (is (empty? (remove #(some (fn [s] (str/starts-with? % s))
                                 (selectors stopped #"animation:\s*none"))
                          (selectors moving #"(?m)^\s*animation:\s*(?!none)")))))))

(deftest every-text-can-be-selected-test
  ;; socle:REQ-AFF-015: only a command's label may refuse it (the buttons of W3.CSS)
  (doseq [css ["components" "custom" "home" "inline"]]
    (is (not (re-find #"user-select:\s*none" (slurp (str "resources/public/css/" css ".css"))))
        css)))

(deftest the-policy-names-what-the-browser-keeps-test
  ;; socle:REQ-LEG-004, socle:REQ-PRF-003
  (doseq [lang language/languages
          :let [html (slurp (str "resources/public/" lang "/articles/privacy.html"))]]
    (doseq [kept
            ["<code>lang</code>" "<code>theme</code>" "<code>contact-draft</code>" "Monte-Carlo"]]
      (is (str/includes? html kept) (str lang " " kept)))))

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
