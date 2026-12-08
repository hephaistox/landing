(ns landing.config-test
  (:require
   [clojure.string :as str]
   [clojure.test   :refer [deftest is]]
   [landing.config :as sut]))

(deftest setting-test
  (is (= 7 (sut/setting {"X" " 7 "} "X" 1 #(Long/parseLong (str/trim %)))))
  (is (= 1 (sut/setting {} "X" 1 parse-long)) "absent: the default")
  (is (= 1 (sut/setting {"X" ""} "X" 1 parse-long)) "blank: the default")
  (is (= 1 (sut/setting {"X" "seven"} "X" 1 #(Long/parseLong %)))
      "unparsable: the default, not a crash"))
