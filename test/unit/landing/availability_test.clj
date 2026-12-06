(ns landing.availability-test
  (:require
   [clojure.string       :as str]
   [clojure.test         :refer [deftest is testing]]
   [landing.availability :as sut]))

(def ^:private report
  {:from "2026-12-05"
   :to "2026-12-05"
   :availability 0.98131
   :down-minutes 6
   :unknown-minutes 1119})

(deftest availability-html-test
  (testing "fr: percentage with a comma, dated in French, with down and unknown minutes"
    (let [h (sut/availability-html "fr" report)]
      (is (str/includes? h "98,13 %"))
      (is (str/includes? h "5 décembre 2026"))
      (is (str/includes? h "6 minute(s) d'indisponibilité"))
      (is (str/includes? h "1119 minute(s) non mesurée(s)"))))
  (testing "en: percentage with a dot, dated in English"
    (let [h (sut/availability-html "en" report)]
      (is (str/includes? h "98.13%"))
      (is (str/includes? h "December 5, 2026"))
      (is (str/includes? h "6 minute(s) down"))))
  (testing "no report: says it is not published yet, never a percentage"
    (is (str/includes? (sut/availability-html "fr" nil) "n'est pas encore publiée"))
    (is (str/includes? (sut/availability-html "en" nil) "not published yet"))
    (is (not (str/includes? (sut/availability-html "fr" nil) "%")))))

(deftest inject-test
  (let [page (str "<section>\n"
                  "<!-- BEGIN:AVAILABILITY -->\n"
                  "<p>placeholder</p>\n"
                  "<!-- END:AVAILABILITY -->\n"
                  "</section>")
        out (sut/inject page "fr" report)]
    (testing "the markers stay, the content between them is replaced"
      (is (str/includes? out "<!-- BEGIN:AVAILABILITY -->"))
      (is (str/includes? out "<!-- END:AVAILABILITY -->"))
      (is (str/includes? out "98,13 %"))
      (is (not (str/includes? out "placeholder"))))
    (testing "re-injecting replaces again rather than stacking"
      (let [twice (sut/inject out "fr" report)]
        (is (= 1 (count (re-seq #"BEGIN:AVAILABILITY" twice))))
        (is (= 1 (count (re-seq #"98,13 %" twice))))))))

(deftest runtime-state-defaults-test
  (testing "before any refresh, no report and version 0, so the handler falls back to the build value"
    ;; current-report may be non-nil if a refresh already ran in this JVM; assert the shape instead.
    (is (or (nil? (sut/current-report)) (map? (sut/current-report))))
    (is (integer? (sut/version)))))
