(ns landing.page-styles-test
  "What the server writes in a page keeps its rules in the style sheet of the page (tools/server_words.edn, REQ-LND-032).
  How the sheet is made is tested in auto-core."
  (:require
   [clojure.edn          :as edn]
   [clojure.string       :as str]
   [clojure.test         :refer [deftest is]]
   [landing.availability :as availability]))

(deftest the-table-of-availability-keeps-its-rules-test
  (let [html (#'availability/days-table
              "fr"
              [{:day "2026-12-01"
                :up 1440
                :down 0
                :availability 1}])
        names (into (set (map second (re-seq #"<([a-z]+)" html)))
                    (mapcat #(str/split (second %) #" "))
                    (re-seq #"class=\"([^\"]+)\"" html))]
    (is (seq names))
    (is (empty? (remove (get (edn/read-string (slurp "tools/server_words.edn")) "AVAILABILITY")
                        names)))))
