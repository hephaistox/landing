(ns landing.external-links-test
  "Every link that leaves the site says so (REQ-TRC-006): an arrow (class `external`) and a text read by
  screen readers (`ext-note`), which also says when the link opens a new tab. In agora2, hephaistox.fr is
  another site too."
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
