(ns tools.minify
  "What the build takes out of the style sheets and scripts of the site before delivering them: comments and layout,
  which a browser downloads and never uses (socle:REQ-SOB-004). Nothing is renamed nor reordered. A comment starting
  with `/*!`, a licence, stays. Copied into each site by `bb copy` (ext_src.edn): change it in auto-core."
  (:require
   [clojure.string :as str]))

(def ^:private kept
  "A string or a licence, left as it is."
  "\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*'|/\\*!(?s:.*?)\\*/")

(def ^:private comment-re (re-pattern (str "(" kept ")|/\\*(?s:.*?)\\*/")))

(def ^:private layout-re
  "The spaces a style sheet does without. Those before a colon stay: `a :hover` is not `a:hover`."
  (re-pattern (str "(" kept ")|\\s*;?\\s*(\\})\\s*|\\s*([{;,])\\s*|(:)\\s+|\\s+")))

(defn css
  "The style sheet `text` without comments nor layout."
  [text]
  (-> text
      (str/replace comment-re (fn [[_ kept]] (or kept " ")))
      (str/replace layout-re (fn [[_ & parts]] (or (first (remove nil? parts)) " ")))
      str/trim))

(defn js
  "The script `text` without its lines of comment nor its indentation. A comment after some code stays, and so do the
  ends of lines, which may end an instruction. Refuses a template literal of several lines, which are data."
  [text]
  (let [lines (->> (str/split-lines text)
                   (map str/trim)
                   (remove #(or (str/blank? %) (str/starts-with? % "//"))))]
    (when (some #(odd? (count (filter #{\`} %))) lines)
      (throw (ex-info
              "A script with a template literal of several lines can't be reduced line by line"
              {})))
    (str/join "\n" lines)))
