(ns landing.config-test
  (:require
   [clojure.string :as str]
   [clojure.test   :refer [deftest is]]
   [landing.clock]
   [landing.config :as sut]
   [landing.mail]
   [postal.support]))

(deftest setting-test
  (is (= 7 (sut/setting {"X" " 7 "} "X" 1 #(Long/parseLong (str/trim %)))))
  (is (= 1 (sut/setting {} "X" 1 parse-long)) "absent: the default")
  (is (= 1 (sut/setting {"X" ""} "X" 1 parse-long)) "blank: the default")
  (is (= 1 (sut/setting {"X" "seven"} "X" 1 #(Long/parseLong %)))
      "unparsable: the default, not a crash"))

(deftest the-clock-is-a-setting-test
  ;; socle:REQ-TST-005: the la app shifts it with LANDING_CLOCK_OFFSET_MS; unset, it is the system's
  (with-redefs [landing.clock/offset-ms (* 3 365 24 3600 1000)]
    (is (< (* 2 365 24 3600 1000) (- (landing.clock/now-ms) (System/currentTimeMillis)))))
  (is (zero? landing.clock/offset-ms)))

(deftest mail-is-encrypted-or-not-sent-test
  ;; socle:REQ-SEC-001
  (is (true? (:tls landing.mail/smtp-config)))
  (is (true? (:starttls.required landing.mail/smtp-config)))
  (is (true? (:ssl.checkserveridentity landing.mail/smtp-config)))
  (let [props (#'postal.support/prop-names nil landing.mail/smtp-config)]
    (is (= "true" (get props "mail.smtp.starttls.required")) "what JavaMail is told")
    (is (= "true" (get props "mail.smtp.starttls.enable")))))
