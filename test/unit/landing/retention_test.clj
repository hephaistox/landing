(ns landing.retention-test
  (:require
   [clojure.string    :as str]
   [clojure.test      :refer [deftest is testing]]
   [landing.db        :as db]
   [landing.retention :as sut])
  (:import (java.time Instant)))

(defn- ms [iso] (.toEpochMilli (Instant/parse iso)))

(deftest purge-erases-only-submissions-older-than-the-retention-test
  (testing "REQ-CTC-011 Three years before the site's clock, as a bound parameter"
    (let [[sql limit & others] (sut/purge-query (ms "2026-12-11T10:00:00Z") 3)]
      (is (str/starts-with? sql "DELETE FROM `CONTACTS`"))
      (is (str/includes? sql "`CREATION` < ?"))
      (is (= (ms "2023-12-11T10:00:00Z") (.getTime ^java.sql.Timestamp limit)))
      (is (empty? others))))
  (testing "socle:REQ-TST-006 The duration is a setting"
    (let [[_ limit] (sut/purge-query (ms "2026-12-11T10:00:00Z") 1)]
      (is (= (ms "2025-12-11T10:00:00Z") (.getTime ^java.sql.Timestamp limit))))))

(deftest a-failed-purge-never-throws-test
  (with-redefs [db/execute-query (fn [_ _] (throw (ex-info "no database" {})))]
    (is (do (sut/purge!) true) "the error is logged, not thrown")))
