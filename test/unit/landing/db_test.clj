(ns landing.db-test
  (:require
   [clojure.string :as str]
   [clojure.test   :refer [deftest is]]
   [landing.db     :as sut]))

(deftest contacts-table-created-only-when-missing-test
  (let [[sql] sut/contacts-table]
    (is (str/starts-with? sql "CREATE TABLE IF NOT EXISTS `CONTACTS`")
        "never touches an existing table")
    (doseq [column ["CREATION" "COMPANY" "NAME" "FIRSTNAME" "MAIL" "PHONE"]]
      (is (str/includes? sql (str "`" column "`")) (str "the INSERT writes " column)))))
