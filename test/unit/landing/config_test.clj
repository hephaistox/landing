(ns landing.config-test
  (:require
   [clojure.string :as str]
   [clojure.test   :refer [deftest is testing]]
   [landing.config :as sut]))

(deftest setting-test
  (is (= 7 (sut/setting {"X" " 7 "} "X" 1 #(Long/parseLong (str/trim %)))))
  (is (= 1 (sut/setting {} "X" 1 parse-long)) "absent: the default")
  (is (= 1 (sut/setting {"X" ""} "X" 1 parse-long)) "blank: the default")
  (is (= 1 (sut/setting {"X" "seven"} "X" 1 #(Long/parseLong %)))
      "unparsable: the default, not a crash"))

(deftest tune-rules-test
  (let [rules [{:name :a
                :window-ms 1000
                :max 3}
               {:name :b
                :window-ms 6000
                :max 2}]]
    (is (= rules (sut/tune-rules rules 1.0 {})) "by default, the values of the code")
    (testing "a factor multiplies every limit"
      (is (= [300 200] (map :max (sut/tune-rules rules 100.0 {})))))
    (testing "an override changes one rule"
      (is (= [{:name :a
               :window-ms 1000
               :max 3}
              {:name :b
               :window-ms 60000
               :max 5}]
             (sut/tune-rules rules
                             1.0
                             {:b {:max 5
                                  :window-ms 60000
                                  :match :ignored}}))))
    (is (= [1 1] (map :max (sut/tune-rules rules 0.0001 {}))) "never below one")))
