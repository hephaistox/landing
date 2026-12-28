(ns tools.page-styles
  "One style sheet per page, made by the build from the style sheets the page links: their rules in the same order,
  without those that can't apply to it (socle:REQ-SOB-004).

  A rule is left out only when it needs a class, an id or an element whose name is nowhere in the page, in its scripts
  nor in what the server writes in it: a name in a text or a comment is enough to keep it, never the other way round.
  Reads style sheets already reduced by `tools.minify`. For pages complete in their files: one put together from templates
  by the server has names no file holds in one place.

  Copied into each site by `bb copy` (ext_src.edn): change it in auto-core."
  (:require
   [clojure.java.io :as io]
   [clojure.string  :as str])
  (:import (java.io File)
           (java.net URI)))

(def preferences-words
  "The names in what the server writes in any page: the lists of `auto-core.web.http-request.preferences`, and the display
  mode on the `html` element (a test compares them to the code)."
  #{"html" "body" "data-theme" "light" "dark" "form" "preferences" "input" "label" "span" "select"
    "option" "noscript" "button"})

(defn words
  "The names `text` holds: elements, classes, ids, or words of a sentence."
  [text]
  (set (re-seq #"[\w-]+" text)))

(defn- closing
  "The index just after what closes the block or the parenthesis opened at `start` in `text`, strings left aside."
  [text start]
  (loop [i start
         depth 0
         quoted nil]
    (let [c (.charAt ^String text i)]
      (cond
        (= \\ c) (recur (+ 2 i) depth quoted)
        quoted (recur (inc i) depth (when (not= quoted c) quoted))
        (#{\" \'} c) (recur (inc i) depth c)
        (#{\{ \(} c) (recur (inc i) (inc depth) nil)
        (#{\} \)} c) (if (= 1 depth) (inc i) (recur (inc i) (dec depth) nil))
        :else (recur (inc i) depth nil)))))

(defn- parts
  "The selectors of `head`, split at the commas that are not in parentheses, brackets or strings."
  [head]
  (re-seq #"(?:[^,(\[\"']|\((?:[^()]|\([^()]*\))*\)|\[[^\]]*\]|\"[^\"]*\"|'[^']*')+" head))

(defn- may-apply?
  "Whether a page holding `named` may have an element `selector` designates. What is in the parentheses of a
  pseudo-class, a choice or a negation, and the attributes are not looked at."
  [named selector]
  (->> (-> selector
           (str/replace #"\[[^\]]*\]" "")
           (str/replace #"::?[\w-]+(?:\((?:[^()]|\([^()]*\))*\))?" ""))
       (re-seq #"[A-Za-z_][\w-]*")
       (every? named)))

(defn- blocks
  "The rules of `css`, `[head whole body]` each; a licence is a rule without a body."
  [css]
  (loop [i 0
         found []]
    (cond
      (>= i (count css)) found
      (str/starts-with? (subs css i) "/*") (let [end (+ 2 (str/index-of css "*/" i))]
                                             (recur end (conj found [nil (subs css i end) nil])))
      (Character/isWhitespace (.charAt ^String css i)) (recur (inc i) found)
      :else (let [open (str/index-of css "{" i)
                  end (closing css open)]
              (recur end
                     (conj
                      found
                      [(subs css i open) (subs css i end) (subs css (inc open) (dec end))]))))))

(defn- select
  [named css]
  (str/join (for [[head whole body] (blocks css)]
              (cond
                (nil? head) whole
                (re-find #"^@(?:media|supports)\b" head)
                (let [inside (select named body)] (when (seq inside) (str head "{" inside "}")))
                (str/starts-with? head "@") whole
                :else (when-let [kept (seq (filter #(may-apply? named %) (parts head)))]
                        (str (str/join "," kept) "{" body "}"))))))

(defn- drop-unused-animations
  "`css` without the animations none of its rules names."
  [css]
  (str/join (for [[head whole] (blocks css)
                  :let [animation (some->> head
                                           (re-find #"^@keyframes ([\w-]+)")
                                           second)]
                  :when (or (nil? animation)
                            (re-find (re-pattern (str "animation(?:-name)?:[^;}]*"
                                                      (java.util.regex.Pattern/quote animation)))
                                     css))]
              whole)))

(defn page-css
  "The style sheet of the page whose names are `named`, from `css`, the ones it links put end to end."
  [css named]
  (drop-unused-animations (select (into preferences-words named) css)))

(defn resolve-ref
  "The public path (`css/custom.css`) that `ref` points at, from the page at `page` (`fr/index.html`), whose `<base href>`
  is honoured."
  [html page ref]
  (let [base (or (second (re-find #"<base\s+href=\"([^\"]+)\"" html)) (str "/" page))]
    (subs (.getPath (.resolve (URI. (str "http://x" base)) ^String ref)) 1)))

(def css-url-re
  "A local `url(...)` of a style sheet: its quote, the path, then any `?query` or `#fragment`."
  #"url\(\s*(['\"]?)([^'\")?#:]+)([^'\")]*)\1\s*\)")

(defn resolve-from
  "The public path that `ref` points at, from the file at public path `from`."
  [from ref]
  (subs (.getPath (.resolve (URI. (str "http://x/" from)) ^String ref)) 1))

(defn- relocate
  "`css`, the style sheet at public path `from`, with the addresses it cites written from the root of the site."
  [css from]
  (str/replace css
               css-url-re
               (fn [[_ q ref suffix]] (str "url(" q "/" (resolve-from from ref) suffix q ")"))))

(defn- sheet-links
  "The links of `html` to a style sheet of the site, `[link address]`, each with the spaces before it. One for some
  displays only, `media`, is left as it is."
  [html]
  (for [link (re-seq #"\s*<link\b[^>]*>" html)
        :let [address (second (re-find #"\shref=\"([^\":?#]+\.css)\"" link))]
        :when (and address
                   (not (str/starts-with? address "//"))
                   (re-find #"\srel=\"stylesheet\"" link)
                   (not (re-find #"\smedia=" link)))]
    [link address]))

(defn split!
  "Gives each page under `public-dir`, the files about to be delivered, one style sheet, `css/page-<page>.css`, made of the
  rules of those it links that can apply to it. Those it replaces are deleted, but one a page still cites. `more-words`
  gives, from the HTML of a page, the names the server writes in it besides `preferences-words`. Returns the size of
  each style sheet, by page."
  ([public-dir] (split! public-dir (constantly nil)))
  ([public-dir more-words]
   (let [public (io/file public-dir)
         path-of
         (fn [^File f]
           (str/replace (str (.relativize (.toPath public) (.toPath f))) File/separator "/"))
         pages (vec (for [^File f (file-seq public)
                          :when (and (.isFile f) (str/ends-with? (.getName f) ".html"))
                          :let [html (slurp f)
                                page (path-of f)
                                links (sheet-links html)]
                          :when (seq links)]
                      {:file f
                       :page page
                       :html html
                       :links (map first links)
                       :sheets (mapv #(resolve-ref html page (second %)) links)}))
         scripts (fn [html page]
                   (for [[_ ref] (re-seq #"<script[^>]*\ssrc=\"([^\"]+)\"" html)
                         :when (not (re-find #"^(?:[a-z]+:|//)" ref))
                         :let [f (io/file public (resolve-ref html page ref))]
                         :when (.isFile ^File f)]
                     (slurp f)))
         made
         (vec
          (for [{:keys [page html links sheets]
                 :as p}
                pages]
            (let [path
                  (str "css/page-" (str/replace (str/replace page #"\.html$" "") "/" "-") ".css")]
              (assoc p
                     :path path
                     :css (page-css (str/join (map #(relocate (slurp (io/file public %)) %) sheets))
                                    (-> (words html)
                                        (into (mapcat words) (scripts html page))
                                        (into (more-words html))))
                     :html (reduce #(str/replace-first %1 %2 "")
                                   (str/replace-first html
                                                      (first links)
                                                      (str
                                                       "\n    <link href=\"/"
                                                       path
                                                       "\" rel=\"stylesheet\" type=\"text/css\">"))
                                   (rest links))))))]
     (doseq [{:keys [file path css html]} made]
       (io/make-parents (io/file public path))
       (spit (io/file public path) css)
       (spit file html))
     (let [cited (set (for [^File f (file-seq public)
                            :when (and (.isFile f) (str/ends-with? (.getName f) ".html"))
                            :let [html (slurp f)]
                            [_ ref] (re-seq #"\shref=\"([^\":?#]+\.css)\"" html)]
                        (resolve-ref html (path-of f) ref)))]
       (doseq [sheet (distinct (mapcat :sheets made))
               :when (not (cited sheet))]
         (io/delete-file (io/file public sheet))))
     (into (sorted-map) (map (juxt :page (comp count :css))) made))))
