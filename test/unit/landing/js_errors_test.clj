(ns landing.js-errors-test
  (:require
   [auto-core.web.domain.js-errors]
   [clojure.string    :as str]
   [clojure.test      :refer [deftest is]]
   [landing.clock     :as clock]
   [landing.handler   :as handler]
   [landing.js-errors :as sut]
   [landing.mail      :as mail]
   [landing.stats     :as stats]
   [ring.mock.request :as mock]))

(def ^:private now 1764936000000)

;; the rules (new once a day, many once an hour, bounded) are tested with `auto-core.web.domain.js-errors`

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
      (reset! sut/state auto-core.web.domain.js-errors/fresh)
      (reset! stats/counts {})
      (is (= 204 (:status (report "Mozilla/5.0 (Macintosh) Safari/605.1.15" "boom"))))
      (is (= 204 (:status (report "Mozilla/5.0 HeadlessChrome/131.0 Safari/537.36" "robot boom"))))
      (Thread/sleep 300)
      (is (= 1 (count @sent)) "the robot's error is counted, not mailed")
      (is (str/includes? (second (first @sent)) "/fr/index.html — boom"))
      (is (= 1 (get @stats/counts [(stats/day now) "js-error" "/fr/index.html — robot boom"]))
          "still counted"))))
