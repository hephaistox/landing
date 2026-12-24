(ns landing.startup-test
  "Settings the server refuses to start with (socle:REQ-TST-008)."
  (:require
   [clojure.string  :as str]
   [clojure.test    :refer [deftest is testing]]
   [landing.clock   :as clock]
   [landing.db      :as db]
   [landing.mail    :as mail]
   [landing.startup :as sut]))

(def ^:private account
  {:user "someone"
   :pass "secret"})

(deftest a-moved-clock-with-real-mail-is-refused-test
  (let [refusal (sut/dangerous-settings 86400000 account)]
    (is (str/includes? refusal "LANDING_CLOCK_OFFSET_MS") "names the setting")
    (is (not (str/includes? refusal "secret")) "never its value"))
  (is (some? (sut/dangerous-settings -1 account)))
  (testing "one without the other is accepted"
    (is (nil? (sut/dangerous-settings 0 account)))
    (is (nil? (sut/dangerous-settings 86400000
                                      {:user nil
                                       :pass nil}))))
  (testing "the server checks it before starting anything"
    (with-redefs [clock/offset-ms 86400000
                  mail/smtp-config account]
      (is (thrown? clojure.lang.ExceptionInfo (sut/check!))))))

(deftest a-start-failure-names-the-setting-test
  (let [refused (java.sql.SQLException. "SSL Connection required, but not provided by server.")
        other (java.sql.SQLException. "Access denied for user 'someone'")]
    (is (db/encryption-refused? refused))
    (is (not (db/encryption-refused? other)))
    (testing "even when mount wraps it"
      (is (= "MYSQL_ADDON_HOST"
             (sut/reason (RuntimeException. "could not start"
                                            (ex-info "x" {:refusal "MYSQL_ADDON_HOST"} refused))))))
    (testing "any other failure is logged without its message"
      (is (not (str/includes? (sut/reason other) "someone"))))))
