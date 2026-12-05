(ns landing.db-test
  (:require
   [clojure.string :as str]
   [clojure.test   :refer [deftest is testing]]
   [landing.db     :as sut]))

(deftest migrations-test
  (testing "numbered from 1, without gap or repeat"
    (is (= (range 1 (inc (count sut/migrations))) (map :id sut/migrations))))
  (testing
    "each keeps the previous version of the server working: it adds, never removes or narrows"
    (doseq [{:keys [id sql]} sut/migrations]
      (is (not (re-find #"(?i)\b(DROP|RENAME|MODIFY|CHANGE|TRUNCATE|DELETE)\b" sql))
          (str "migration " id))))
  (testing "each can run twice"
    (doseq [{:keys [id sql]} sut/migrations
            :when (re-find #"(?i)^\s*CREATE TABLE" sql)]
      (is (re-find #"(?i)IF NOT EXISTS" sql) (str "migration " id)))
    (doseq [{:keys [id sql already-done-codes]} sut/migrations
            :when (re-find #"(?i)^\s*ALTER TABLE .* ADD COLUMN" sql)]
      (is (contains? already-done-codes 1060)
          (str "migration " id " accepts a column already there"))
      (is (re-find #"(?i)\bNULL\b" sql)
          (str "migration " id ": the previous version does not fill it"))))
  (testing "the contact table holds what the INSERT writes"
    (let [sql (:sql (first sut/migrations))]
      (doseq [column ["CREATION" "COMPANY" "NAME" "FIRSTNAME" "MAIL" "PHONE"]]
        (is (str/includes? sql (str "`" column "`")) column)))))

(deftest pending-migrations-test
  (is (= (map :id sut/migrations) (map :id (sut/pending []))) "an empty database gets them all")
  (is (empty? (sut/pending (map :id sut/migrations))) "an up-to-date one, none"))
