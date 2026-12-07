(ns landing.js-errors-test
  (:require
   [clojure.string    :as str]
   [clojure.test      :refer [deftest is testing]]
   [landing.clock     :as clock]
   [landing.handler   :as handler]
   [landing.js-errors :as sut]
   [landing.mail      :as mail]
   [landing.stats     :as stats]
   [ring.mock.request :as mock]))

(def ^:private now 1764936000000)
(def ^:private hour (* 60 60 1000))
(def ^:private fresh
  {:seen #{}
   :times []
   :new-times []
   :alerted nil})

(defn- run
  "The mails of each error of `errors`, reported in turn, each at its time: `[[t error] ...]`."
  ([errors] (run errors 50 (constantly false)))
  ([errors max counted]
   (second (reduce (fn [[st out] [t e]]
                     (let [[st' ms] (sut/step st e t max (counted e))] [st' (into out ms)]))
                   [fresh []]
                   errors))))

(deftest a-new-error-is-told-once-a-day-test
  (is (= [[:new "/fr/index.html — x"]]
         (run [[now "/fr/index.html — x"] [(+ now 1000) "/fr/index.html — x"]]))
      "the second is not new")
  (is (= [[:new "/fr/index.html — x"] [:new "/fr/index.html — y"]]
         (run [[now "/fr/index.html — x"] [(+ now 1000) "/fr/index.html — y"]]))
      "another message is another error")
  (is (= [[:new "/fr/index.html — x"] [:new "/fr/index.html — x"]]
         (run [[now "/fr/index.html — x"] [(+ now (* 24 hour)) "/fr/index.html — x"]]))
      "told again the next day")
  (is (= [] (run [[now "/fr/index.html — x"]] 50 (constantly true)))
      "already counted today in the database: the server restarted since it was told"))

(deftest new-errors-mails-are-bounded-test
  (is (= sut/max-new-per-hour
         (count (run (for [i (range 30)] [(+ now i) (str "/fr/index.html — e" i)]))))
      "a flood of distinct messages does not send hundreds of mails"))

(deftest many-errors-test
  (let [mails (run (for [i (range 12)] [(+ now i) "/fr/index.html — x"]) 10 (constantly false))]
    (is (= [[:new "/fr/index.html — x"] [:many 11]] mails) "past the threshold, one mail"))
  (testing "at most one an hour"
    (let [errors (for [i (range 40)] [(+ now (* i 60000)) "/fr/index.html — x"])]
      (is (= 1 (count (filter #(= :many (first %)) (run errors 10 (constantly false))))))))
  (testing "only the last hour counts"
    (is (empty? (filter #(= :many (first %))
                        (run (for [i (range 20)] [(+ now (* i 10 60000)) "/fr/index.html — x"])
                             10
                             (constantly false)))))))

(deftest the-mail-says-nothing-of-the-visitor-test
  (let [[subject body] (sut/message [:new "/fr/index.html — x is not defined"]
                                    "/fr/index.html — x is not defined")]
    (is (str/includes? subject "erreur JavaScript"))
    (is (str/includes? body "/fr/index.html — x is not defined")))
  (is (str/includes? (second (sut/message [:many 51] "/fr/index.html — x")) "51 erreurs")))

(defn- report
  [user-agent message]
  ((handler/handler)
   (-> (mock/request :post "/js-error")
       (mock/content-type "text/plain")
       (mock/header "user-agent" user-agent)
       (mock/body (str "{\"page\":\"/fr/index.html\",\"message\":\"" message "\"}"))
       (assoc :remote-addr (str "10.9." (rand-int 250) "." (rand-int 250))))))

(deftest the-operator-gets-the-mail-test
  (let [sent (atom [])]
    (with-redefs [clock/now-ms (constantly now)
                  mail/send! (fn [subject body] (swap! sent conj [subject body]))]
      (reset! sut/state fresh)
      (reset! stats/counts {})
      (is (= 204 (:status (report "Mozilla/5.0 (Macintosh) Safari/605.1.15" "boom"))))
      (is (= 204 (:status (report "Mozilla/5.0 HeadlessChrome/131.0 Safari/537.36" "robot boom"))))
      (Thread/sleep 300)
      (is (= 1 (count @sent)) "the robot's error is counted, not mailed")
      (is (str/includes? (second (first @sent)) "/fr/index.html — boom"))
      (is (= 1 (get @stats/counts [(stats/day now) "js-error" "/fr/index.html — robot boom"]))
          "still counted"))))
