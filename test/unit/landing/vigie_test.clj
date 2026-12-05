(ns landing.vigie-test
  (:require
   [clojure.test  :refer [deftest is testing]]
   [landing.vigie :as sut]))

(deftest fresh-test
  (is (sut/fresh? "ok 1000\n" 1100))
  (is (not (sut/fresh? "ok 1000" (+ 1000 sut/stale-s 1))) "the vigie stopped writing")
  (is (not (sut/fresh? "<html>Apache</html>" 1100)) "not the heartbeat")
  (is (not (sut/fresh? nil 1100))))

(deftest one-mail-when-it-stops-one-when-it-is-back-test
  (let [events (->> [false false false false true true]
                    (reductions (fn [[st _] ok?] (sut/step st ok?))
                                [{:failures 0
                                  :alerted false}
                                 nil])
                    rest
                    (map second))]
    (is (= [nil nil :down nil :up nil] events)))
  (testing "two misses, then back: no mail"
    (is (= [nil nil nil]
           (->> [false false true]
                (reductions (fn [[st _] ok?] (sut/step st ok?))
                            [{:failures 0
                              :alerted false}
                             nil])
                rest
                (map second))))))
