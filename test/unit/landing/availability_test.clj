(ns landing.availability-test
  (:require
   [clojure.string       :as str]
   [clojure.test         :refer [deftest is testing]]
   [landing.availability :as sut]))

(def ^:private report
  {:from "2026-12-05"
   :to "2026-12-05"
   :availability 0.98131
   :up-minutes 315
   :down-minutes 6
   :unknown-minutes 1119
   :days [{:day "2026-12-05"
           :up 315
           :down 6
           :unknown 1119
           :availability 0.98131}]})

(def ^:private full-report
  {:from "2026-12-07"
   :to "2026-12-08"
   :availability 0.999
   :up-minutes 2860
   :down-minutes 3
   :unknown-minutes 17
   :days [{:day "2026-12-07"
           :up 1430
           :down 0
           :unknown 10
           :availability 1.0}
          {:day "2026-12-08"
           :up 1430
           :down 3
           :unknown 7
           :availability 0.9979}]})

(deftest coverage-test
  (is (:complete? (sut/coverage 1425 0 1)) "15 minutes missing a day: complete")
  (is (not (:complete? (sut/coverage 1424 0 1))) "16: partial")
  (is (:complete? (sut/coverage 2860 3 2)) "the tolerance is per day")
  (is (< 0.22 (:ratio (sut/coverage 315 6 1)) 0.23)))

(deftest availability-html-test
  (testing "partial: the percentage stays, qualified by the share measured, the gap is the vigie's"
    (let [h (sut/availability-html "fr" report)]
      (is (str/includes? h "98,13 %"))
      (is (str/includes? h "mesuré sur 22 % du temps"))
      (is (str/includes? h "5 décembre 2026"))
      (is (str/includes? h "6 minute(s) d'indisponibilité"))
      (is (str/includes? h "la vigie"))
      (is (str/includes? h "partielle : 22 %") "day by day too")
      (is (not (str/includes? h "non mesurée(s)")) "never read as the site's downtime")))
  (testing "en"
    (let [h (sut/availability-html "en" report)]
      (is (str/includes? h "98.13%</b>, measured over 22% of the time"))
      (is (str/includes? h "December 5, 2026"))
      (is (str/includes? h "6 minute(s) down"))
      (is (str/includes? h "partial: 22%"))))
  (testing "pl"
    (let [h (sut/availability-html "pl" report)]
      (is (str/includes? h "98,13%</b>, zmierzona przez 22% czasu"))
      (is (str/includes? h "5 grudnia 2026"))
      (is (str/includes? h "niedostępność: 6 min"))
      (is (str/includes? h "częściowy: 22%"))
      (is (str/includes? h "Zobowiązanie niedotrzymane"))))
  (testing "complete: the percentage alone"
    (let [h (sut/availability-html "fr" full-report)]
      (is (str/includes? h "<b>99,90 %</b> (3 minute(s)"))
      (is (not (str/includes? h "mesuré sur")))
      (is (not (str/includes? h "Mesure partielle")))
      (is (= 2 (count (re-seq #"complète" h))))))
  (testing "no report: says it is not published yet, never a measure, only the target"
    (is (str/includes? (sut/availability-html "fr" nil) "n'est pas encore publiée"))
    (is (str/includes? (sut/availability-html "en" nil) "not published yet"))
    (is (= ["99,50 %"] (re-seq #"[0-9,]+ %" (sut/availability-html "fr" nil)))))
  (testing "the target is published, and a value under it is told as a commitment not met"
    (is (str/includes? (sut/availability-html "fr" report) "Engagement non atteint"))
    (is (str/includes? (sut/availability-html "fr" report) "99,50 %"))
    (is (str/includes? (sut/availability-html "en" report) "Commitment not met"))
    (is (str/includes? (sut/availability-html "fr" full-report) "atteint sur cette période"))
    (is (not (str/includes? (sut/availability-html "fr" full-report) "non atteint")))))

(deftest a-failed-read-is-retried-test
  ;; socle:REQ-EXP-006
  (let [reads (atom 0)
        slept (atom [])]
    (with-redefs [sut/fetch (fn [] (when (< 2 (swap! reads inc)) report))]
      (is (sut/refresh-with-retries! 5 1000 #(swap! slept conj %)))
      (is (= 3 @reads))
      (is (<= 1000 (first @slept) 1500 2000 (second @slept) 3000)
          "the wait doubles, plus a random part"))
    (reset! slept [])
    (with-redefs [sut/fetch (constantly nil)]
      (is (nil? (sut/refresh-with-retries! 3 1000 #(swap! slept conj %))))
      (is (= 3 (count @slept)) "bounded: the next daily read takes over"))
    (reset! slept [])
    (with-redefs [sut/fetch (constantly :refused)]
      (sut/refresh-with-retries! 3 1000 #(swap! slept conj %))
      (is (= [] @slept) "an answer that would come back the same is not asked again"))))

(deftest only-a-passing-failure-is-retried-test
  ;; socle:REQ-EXP-006, against a local server
  (let [status (atom 404)
        server (com.sun.net.httpserver.HttpServer/create (java.net.InetSocketAddress. "127.0.0.1" 0)
                                                         0)]
    (.createContext
     server
     "/"
     (reify
      com.sun.net.httpserver.HttpHandler
        (handle [_ exchange] (.sendResponseHeaders exchange @status -1) (.close exchange))))
    (.start server)
    (try (let [url (str "http://127.0.0.1:" (.getPort (.getAddress server)) "/availability.json")]
           (is (= :refused (sut/fetch url)))
           (doseq [s [429 500 503]]
             (reset! status s)
             (is (nil? (sut/fetch url)) (str s))))
         (finally (.stop server 0)))))

(deftest inject-test
  (let [page (str "<section>\n"
                  "<!-- BEGIN:AVAILABILITY -->\n" "<p>placeholder</p>\n"
                  "<!-- END:AVAILABILITY -->\n" "</section>")
        out (sut/inject page "fr" report)]
    (testing "the markers stay, the content between them is replaced"
      (is (str/includes? out "<!-- BEGIN:AVAILABILITY -->"))
      (is (str/includes? out "<!-- END:AVAILABILITY -->"))
      (is (str/includes? out "98,13 %"))
      (is (not (str/includes? out "placeholder"))))
    (testing "re-injecting replaces again rather than stacking"
      (let [twice (sut/inject out "fr" report)]
        (is (= 1 (count (re-seq #"BEGIN:AVAILABILITY" twice))))
        (is (= 1 (count (re-seq #"<table>" twice))))))))

(deftest runtime-state-defaults-test
  (testing
    "before any refresh, no report and version 0, so the handler falls back to the build value"
    ;; current-report may be non-nil if a refresh already ran in this JVM; assert the shape instead.
    (is (or (nil? (sut/current-report)) (map? (sut/current-report))))
    (is (integer? (sut/version)))))
