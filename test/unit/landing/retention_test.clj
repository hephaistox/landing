(ns landing.retention-test
  (:require
   [clojure.string    :as str]
   [clojure.test      :refer [deftest is]]
   [landing.db        :as db]
   [landing.retention :as sut]))

(deftest purge-erases-only-submissions-older-than-three-years-test
  (let [[sql & params] sut/purge-query]
    (is (str/starts-with? sql "DELETE FROM `CONTACTS`"))
    (is (str/includes? sql "`CREATION` < NOW() - INTERVAL 3 YEAR"))
    (is (empty? params))))

(deftest a-failed-purge-never-throws-test
  (with-redefs [db/execute-query (fn [_ _] (throw (ex-info "no database" {})))]
    (is (do (sut/purge!) true) "the error is logged, not thrown")))
