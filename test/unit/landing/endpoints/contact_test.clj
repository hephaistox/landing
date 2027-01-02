(ns landing.endpoints.contact-test
  (:require
   [clojure.string            :as str]
   [clojure.test              :refer [deftest is testing use-fixtures]]
   [landing.clock]
   [landing.copyright]
   [landing.db]
   [landing.endpoints.contact :as sut]
   [landing.handler           :as handler]
   [landing.mail]
   [ring.mock.request         :as mock]))

;; a form without a key is recognised by what it says: each test starts with no submission remembered
(use-fixtures :each (fn [f] (reset! @#'sut/seen-keys {}) (f)))

(def ^:private fake-ip-counter (atom 0))

(defn- insert? [q] (boolean (re-find #"^INSERT" (first q))))

(defn- fresh-ip
  "Each call returns a unique IP so the contact rate limiter (2 req/6 s)
  doesn't 429 our test sequence."
  []
  (let [n (swap! fake-ip-counter inc)] (str "10.0.0." n)))

(defn- post-form
  "POST a form to /contact through the full handler chain."
  [params]
  (let [h (handler/handler)]
    (h (-> (mock/request :post "/contact")
           (mock/header "content-type" "application/x-www-form-urlencoded")
           (assoc :remote-addr (fresh-ip))
           (mock/body params)))))

(def ^:private valid-form
  {:company "Acme"
   :firstname "Jane"
   :name "Doe"
   :mail "jane@example.com"
   :phone "0601020304"
   :check_field ""})

(deftest contact-happy-path-test
  (testing "Valid submission with empty honeypot returns a 302 to /articles/contact-validated"
    (let [emails-sent (atom [])
          queries-executed (atom 0)]
      (with-redefs [sut/send-email (fn [body & _] (swap! emails-sent conj body))
                    landing.db/execute-query (fn [_ _] (swap! queries-executed inc))]
        (let [resp (post-form valid-form)]
          (is (= 302 (:status resp)))
          (is (= "/fr/articles/contact-validated.html" (get-in resp [:headers "Location"])))
          ;; send-email is fired in a future — give it a moment to land
          (Thread/sleep 100)
          (is (= 1 (count @emails-sent)) "exactly one email is sent")
          (is (re-find #"Acme" (first @emails-sent)) "email mentions the company")
          (is (re-find #"jane@example.com" (first @emails-sent)) "email mentions the address"))))))

(deftest contact-accepts-only-form-encoded-test
  (testing "a urlencoded body is what the endpoint declares, and what the page must send"
    (with-redefs [sut/send-email (fn [& _])
                  landing.db/execute-query (fn [_ _] nil)]
      (is (= 302 (:status (post-form valid-form))))))
  (testing "a multipart body reaches coercion with no form params and is refused"
    ;; `fetch` sends a FormData body as multipart, and nothing here parses it — the contact page
    ;; must therefore post URLSearchParams (see resources/public/js/contact-form.js)
    (let [boundary "----test"
          body (str "--"
                    boundary
                    "\r\nContent-Disposition: form-data; name=\"company\"\r\n\r\n"
                    "Acme\r\n--"
                    boundary
                    "--\r\n")
          h (handler/handler)
          resp (h (-> (mock/request :post "/contact")
                      (mock/header "content-type" (str "multipart/form-data; boundary=" boundary))
                      (assoc :remote-addr (fresh-ip))
                      (mock/body body)))]
      (is (= 400 (:status resp))))))

(deftest contact-sql-is-parameterized-test
  (testing "the INSERT binds every value — a quote stays inside its parameter, never in the SQL"
    (with-redefs [landing.clock/now-ms (constantly 1764936000000)]
      (let [[sql & params] (landing.db/query "O'Brien & Co"
                                             "D'Arcy" "Jean"
                                             "a@b.co" "0601020304"
                                             "Bonjour'); --" "k1")]
        (is (not (re-find #"O'Brien" sql)) "no field is concatenated into the statement")
        (is (= 8 (count (re-seq #"\?" sql)))
            "one placeholder per field, one for the date, one for the key")
        (is (= [(java.sql.Timestamp. 1764936000000)
                "O'Brien & Co"
                "D'Arcy"
                "Jean"
                "a@b.co"
                "0601020304"
                "Bonjour'); --"
                "k1"]
               params)
            "the date stored is the site's clock")
        (is (re-find #"notified" sql) "stored as not yet notified")))))

(deftest contact-stores-the-validated-values-test
  (testing "the row inserted is the coerced form, so a quote is stored as data and nothing else"
    (let [executed (atom nil)]
      (with-redefs [sut/send-email (fn [& _])
                    landing.db/execute-query (fn [_ q] (when (insert? q) (reset! executed q)))]
        (post-form (assoc valid-form :company "O'Brien'); DROP TABLE CONTACTS--"))
        (Thread/sleep 100)
        (is (= "O'Brien'); DROP TABLE CONTACTS--" (nth @executed 2))
            "the payload is bound as a parameter, verbatim")))))

(deftest contact-server-side-validation-test
  (testing "Empty company field is rejected"
    (let [resp (post-form (assoc valid-form :company ""))] (is (= 400 (:status resp)))))
  (testing "Empty firstname field is rejected"
    (let [resp (post-form (assoc valid-form :firstname ""))] (is (= 400 (:status resp)))))
  (testing "Empty name field is rejected"
    (let [resp (post-form (assoc valid-form :name ""))] (is (= 400 (:status resp)))))
  (testing "Empty phone field is rejected"
    (let [resp (post-form (assoc valid-form :phone ""))] (is (= 400 (:status resp)))))
  (testing "REQ-CTC-003 A phone is French, or international with its country code"
    (with-redefs [sut/send-email (fn [& _])
                  sut/send-acknowledgment (fn [& _])
                  landing.db/execute-query (fn [_ _] nil)]
      (doseq [phone ["+33601020304" "+442071234567" "+14155550123"]]
        (is (= 302 (:status (post-form (assoc valid-form :phone phone)))) phone)))
    (doseq [phone ["0601 02 03 04" "601020304" "+0601020304" "+33" "+3360102030405060708"]]
      (is (= 400 (:status (post-form (assoc valid-form :phone phone)))) phone)))
  (testing "Malformed mail field is rejected"
    (let [resp (post-form (assoc valid-form :mail "not-an-email"))] (is (= 400 (:status resp)))))
  (testing "Filled honeypot is rejected"
    (let [resp (post-form (assoc valid-form :check_field "spam-bot-text"))]
      (is (= 400 (:status resp))))))

(deftest a-page-loaded-before-the-honeypot-was-renamed-still-sends-test
  (with-redefs [sut/send-email (fn [& _])
                landing.db/execute-query (fn [_ _] nil)]
    (let [old-page (-> valid-form
                       (dissoc :check_field)
                       (assoc :adress ""))]
      (is (= 302 (:status (post-form old-page))) "its empty adress field is accepted")
      (is (= 400 (:status (post-form (assoc old-page :adress "bot"))))
          "filled, it is still a robot"))))

(deftest contact-errors-reveal-nothing-internal-test
  (testing "a 400 names the field in error, and nothing of the schema or of the value received"
    (let [resp (post-form (assoc valid-form :mail "not-an-email"))
          body (slurp (:body resp))]
      (is (= 400 (:status resp)))
      (is (re-find #"\"fields\":\[\"mail\"\]" body) "the field is named")
      (is (not (re-find #"not-an-email" body)) "the value received is not echoed")
      (is (not (re-find #"schema|\\^\[|errors" body)) "the schema is not described")))
  (testing "a 500 is a generic message, without the exception class"
    (with-redefs [sut/send-email (fn [& _])
                  sut/contact-handler (fn [_] (throw (java.sql.SQLException. "db down")))]
      (let [resp (post-form valid-form)
            body (slurp (:body resp))]
        (is (= 500 (:status resp)))
        (is (not (re-find #"SQLException|db down|class" body)))))))

(deftest confirmation-in-the-page-language-test
  (with-redefs [sut/send-email (fn [& _])
                landing.db/execute-query (fn [_ _] nil)]
    (testing "the hidden lang field of the page picks the confirmation"
      (doseq [lang ["fr" "en" "pl"]]
        (is (= (str "/" lang "/articles/contact-validated.html")
               (get-in (post-form (assoc valid-form :lang lang)) [:headers "Location"]))
            lang)))
    (testing "without the field, the visitor's language is used"
      (let [h (handler/handler)
            resp (h (-> (mock/request :post "/contact")
                        (mock/header "content-type" "application/x-www-form-urlencoded")
                        (mock/header "accept-language" "en-GB,en;q=0.9")
                        (assoc :remote-addr (fresh-ip))
                        (mock/body valid-form)))]
        (is (= "/en/articles/contact-validated.html" (get-in resp [:headers "Location"])))))
    (testing "an unknown language is refused, never echoed into the redirect"
      (is (= 400 (:status (post-form (assoc valid-form :lang "de"))))))))

(deftest a-submission-is-stored-once-test
  (let [stored (atom 0)
        emails (atom 0)
        k (str (random-uuid))]
    (with-redefs [sut/send-email (fn [& _] (swap! emails inc))
                  landing.db/execute-query (fn [_ q] (when (insert? q) (swap! stored inc)))]
      (testing "the retry of an answered attempt, same key, is not stored nor notified again"
        (is (= 302 (:status (post-form (assoc valid-form :key k)))))
        (is (= 302 (:status (post-form (assoc valid-form :key k))))
            "the page still gets its confirmation")
        (Thread/sleep 100)
        (is (= 1 @stored))
        (is (= 1 @emails)))
      (testing "another submission, another key, is stored"
        (post-form (assoc valid-form :key (str (random-uuid))))
        (is (= 2 @stored)))
      (testing "without a key (no JavaScript), the same form posted twice is one submission"
        (post-form (assoc valid-form :message "une question"))
        (post-form (assoc valid-form :message "une question"))
        (is (= 3 @stored))
        (post-form (assoc valid-form :message "une autre question"))
        (is (= 4 @stored) "another message is another submission"))
      (testing "a malformed key is refused"
        (is (= 400 (:status (post-form (assoc valid-form :key "x';--")))))))))

(deftest the-insert-is-not-replayed-and-mail-follows-it-test
  (let [attempts (atom 0)
        emails (atom 0)
        k (str (random-uuid))]
    (with-redefs [sut/send-email (fn [& _] (swap! emails inc))
                  landing.db/execute-query (fn [_ q]
                                             (when (insert? q)
                                               (swap! attempts inc)
                                               (throw (java.sql.SQLException. "db down"))))]
      (testing "a failed insert is tried once, answers 500 at once, and sends no e-mail"
        (let [t0 (System/currentTimeMillis)
              resp (post-form (assoc valid-form :key k))]
          (is (= 500 (:status resp)))
          (is (< (- (System/currentTimeMillis) t0) 1000) "no server-side retries")
          (Thread/sleep 100)
          (is (= 1 @attempts))
          (is (zero? @emails)))))
    (with-redefs [sut/send-email (fn [& _] (swap! emails inc))
                  landing.db/execute-query (fn [_ q] (when (insert? q) (swap! attempts inc)))]
      (testing "the page's retry, same key, is then stored"
        (is (= 302 (:status (post-form (assoc valid-form :key k)))))
        (Thread/sleep 100)
        (is (= 2 @attempts))
        (is (= 1 @emails))))))

(deftest keys-are-forgotten-after-an-hour-test
  (let [k (str (random-uuid))]
    (is (sut/claim-key! k 0))
    (is (not (sut/claim-key! k 1000)))
    (is (sut/claim-key! k (+ 1 (* 60 60 1000) 1000)) "an hour later, the key is new again")))

(deftest closed-and-bounded-form-test
  (with-redefs [sut/send-email (fn [& _])
                landing.db/execute-query (fn [_ _] nil)]
    (testing "a field the form does not have is refused, and named"
      (let [resp (post-form (assoc valid-form :admin "1"))]
        (is (= 400 (:status resp)))
        (is (re-find #"admin" (slurp (:body resp))))))
    (testing "each field is bounded"
      (doseq [[field limit] [[:company 100] [:name 100] [:firstname 100] [:check_field 100]]]
        (is (= 400
               (:status (post-form (assoc valid-form field (apply str (repeat (inc limit) "a"))))))
            (name field)))
      (is (= 400
             (:status (post-form
                       (assoc valid-form :mail (str (apply str (repeat 250 "a")) "@b.fr"))))))
      (is (= 302 (:status (post-form (assoc valid-form :company (apply str (repeat 100 "a"))))))
          "at the limit, accepted"))))

(deftest the-visitor-is-acknowledged-test
  (let [sent (atom [])]
    (with-redefs [sut/send-email (fn [& _])
                  landing.mail/send-to! (fn [& args] (swap! sent conj (vec args)))
                  landing.db/execute-query (fn [_ _] nil)]
      (let [address (str "ack-" (random-uuid) "@example.com")]
        (post-form (assoc valid-form :mail address :lang "en" :key (str (random-uuid))))
        (Thread/sleep 100)
        (let [[[to subject body reply-to]] @sent]
          (is (= address to) "to the address the form gave")
          (is (= "Your contact request to Hephaistox" subject) "in the page's language")
          (is (= landing.mail/operator reply-to) "a reply reaches the operator")
          (is (not-any? #(str/includes? body %) ["Acme" "Doe" "Jane" "0601020304"])
              "nothing the form carries is copied into it"))
        (testing "an address receives one acknowledgment a day, however often the form names it"
          (post-form (assoc valid-form :mail (str/upper-case address) :key (str (random-uuid))))
          (Thread/sleep 100)
          (is (= 1 (count @sent))))))))

(deftest the-operator-can-reply-to-the-visitor-test
  (let [args (atom nil)]
    (with-redefs [landing.mail/send! (fn [& a] (reset! args (vec a)))]
      (sut/send-email "body" "jane@example.com")
      (is (= ["New contact" "body" "jane@example.com"] @args)))))

(deftest a-notification-that-did-not-leave-is-replayed-test
  ;; socle:REQ-CMP-009
  (let [queries (atom [])
        k (str (random-uuid))]
    (testing "a submission is marked notified only once the mail server took the notification"
      (with-redefs [sut/send-email (fn [& _] nil)
                    sut/send-acknowledgment (fn [& _])
                    landing.db/execute-query (fn [_ q] (swap! queries conj q) nil)]
        (post-form (assoc valid-form :key k))
        (Thread/sleep 100)
        (is (= [true] (map insert? @queries)) "the mail did not leave: stored, not marked")
        (is (= k (last (first @queries))) "stored under its key"))
      (reset! queries [])
      (with-redefs [sut/send-email (fn [& _] true)
                    sut/send-acknowledgment (fn [& _])
                    landing.db/execute-query (fn [_ q] (swap! queries conj q) nil)]
        (post-form (assoc valid-form :key (str (random-uuid))))
        (Thread/sleep 100)
        (is (= [true false] (map insert? @queries)))
        (is (re-find #"^UPDATE contacts SET notified = true" (first (second @queries))))))
    (testing "the replay notifies what was left, and marks it"
      (let [sent (atom [])
            marked (atom [])]
        (with-redefs [landing.db/db-name "test"
                      landing.clock/now-ms (constantly 1764936000000)
                      sut/send-email (fn [body reply-to] (swap! sent conj [body reply-to]) true)
                      landing.db/execute-query
                      (fn [_ [sql & params]]
                        (if (re-find #"^SELECT" sql)
                          (do (is
                               (= [(java.sql.Timestamp. (- 1764936000000 (* 10 60 1000)))] params)
                               "only what was stored long enough ago for its attempts to be over")
                              [#:contacts{:submission_key k
                                          :company "Acme"
                                          :name "Doe"
                                          :firstname "Jane"
                                          :mail "jane@example.com"
                                          :phone "0601020304"
                                          :message nil}])
                          (swap! marked conj params)))]
          (sut/replay-notifications!)
          (is (= 1 (count @sent)))
          (is (re-find #"Entreprise: Acme" (ffirst @sent)))
          (is (= "jane@example.com" (second (first @sent))) "a reply still goes to the visitor")
          (is (= [[k]] @marked)))))
    (testing "the replay never throws"
      (with-redefs [landing.db/db-name "test"
                    landing.db/execute-query (fn [& _] (throw (java.sql.SQLException. "down")))]
        (is (do (sut/replay-notifications!) true))))))

(deftest the-acknowledgment-ceiling-keeps-no-address-test
  ;; socle:REQ-SEC-019
  (let [address (str "hash-" (random-uuid) "@example.com")]
    (sut/claim-acknowledgment! address)
    (is (not-any? #(str/includes? (str %) "example.com") (keys @@#'sut/acknowledged)))
    (is (contains? @@#'sut/acknowledged (sut/address-hash (str/upper-case address))))))

(deftest the-acknowledgment-ceiling-forgets-without-another-request-test
  ;; socle:REQ-SEC-019
  (let [address (str "forget-" (random-uuid) "@example.com")
        now (landing.clock/now-ms)
        day-ms (* 24 3600 1000)
        kept? #(contains? @@#'sut/acknowledged (sut/address-hash address))]
    (sut/claim-acknowledgment! address now)
    (sut/forget-acknowledged! (+ now day-ms))
    (is (kept?) "its interval is not over")
    (sut/forget-acknowledged! (+ now day-ms 1))
    (is (not (kept?)))))

(deftest a-form-refused-without-javascript-gets-a-page-test
  ;; socle:REQ-SOB-001
  (let [post (fn [accept lang]
               ((handler/handler)
                (-> (mock/request :post "/contact")
                    (mock/header "content-type" "application/x-www-form-urlencoded")
                    (mock/header "accept" accept)
                    (mock/header "accept-language" lang)
                    (assoc :remote-addr (fresh-ip))
                    (mock/body (assoc valid-form :mail "nope" :phone "12")))))]
    (testing "a browser showing the answer gets a page naming the fields, in its language"
      (let [resp (post "text/html,application/xhtml+xml" "fr")
            body (str (:body resp))]
        (is (= 400 (:status resp)))
        (is (re-find #"text/html" (get-in resp [:headers "Content-Type"])))
        (is (str/includes? body "<li><b>E-mail :</b> Indiquez une adresse e-mail valide"))
        (is (str/includes? body "<li><b>Téléphone :</b> Indiquez 0 et 9 chiffres"))
        (is (str/includes? body "href=\"/fr/articles/contacts.html\""))
        (is (not (str/includes? body "nope")) "nothing received is echoed")
        (is (re-find #"<form[^>]*class=\"preferences\"" body) "the display mode can be chosen")
        (is (str/includes?
             body
             (str "<span class=\"copyright-year\">" (landing.copyright/current-year) "</span>"))))
      (is (str/includes? (str (:body (post "text/html" "en")))
                         "<li><b>Phone:</b> Enter 0 and 9 digits"))
      (is (str/includes? (str (:body (post "text/html" "pl")))
                         "<li><b>Telefon:</b> Podaj + z numerem kierunkowym")))
    (testing "the contact page's script still gets the fields as JSON"
      (let [resp (post "*/*" "fr")]
        (is (= 400 (:status resp)))
        (is (re-find #"\"fields\"" (slurp (:body resp))))))))

(defn- database-down
  []
  (throw (java.sql.SQLRecoverableException. "Communications link failure" "08S01")))

(deftest a-submission-sent-while-the-database-is-down-is-kept-test
  ;; REQ-CTC-015
  (let [emails (atom 0)
        queries (atom [])
        waiting @#'sut/waiting
        k (str (random-uuid))
        down (fn [& _] (database-down))
        up (fn [_ q] (swap! queries conj q) nil)]
    (reset! waiting {})
    (with-redefs [landing.db/db-name "test"
                  landing.clock/now-ms (constantly 1764936000000)
                  sut/send-acknowledgment (fn [& _])
                  sut/send-email (fn [& _] (swap! emails inc) true)]
      (testing "the visitor is confirmed and the operator told at once, once"
        (with-redefs [landing.db/execute-query down]
          (is (= 302 (:status (post-form (assoc valid-form :key k)))))
          (is (= 302 (:status (post-form (assoc valid-form :key k)))) "the page's retry")
          (Thread/sleep 100)
          (is (= 1 @emails))
          (is (= [k] (keys @waiting)))
          (sut/store-waiting!)
          (is (= [k] (keys @waiting)) "still down: it waits, and nothing is thrown")))
      (testing "the database back, it is stored under the date it was sent, and marked notified"
        (with-redefs [landing.db/execute-query up
                      landing.clock/now-ms (constantly 1764936600000)]
          (sut/store-waiting!)
          (is (empty? @waiting))
          (is (= [true false] (map insert? @queries)))
          (is (= (java.sql.Timestamp. 1764936000000) (second (first @queries))))
          (is (re-find #"NOT EXISTS" (ffirst @queries)) "never twice under one key")
          (is (= (count (re-seq #"\?" (ffirst @queries))) (count (rest (first @queries)))))
          (sut/store-waiting!)
          (is (= 2 (count @queries)) "nothing left to store")))
      (testing "a notification that did not leave is left to the replay"
        (reset! queries [])
        (with-redefs [landing.db/execute-query down
                      sut/send-email (fn [& _] nil)]
          (post-form (assoc valid-form :key (str (random-uuid))))
          (Thread/sleep 100))
        (with-redefs [landing.db/execute-query up] (sut/store-waiting!))
        (is (= [true] (map insert? @queries)) "stored, not marked"))
      (testing "the queue is bounded: beyond, the form is refused and may be sent again"
        (reset! waiting (into {} (for [i (range 100)] [(str i) {:sent-ms 0}])))
        (with-redefs [landing.db/execute-query down]
          (is (= 500 (:status (post-form (assoc valid-form :key (str (random-uuid))))))
              "the 101st"))
        (is (= 100 (count @waiting))))
      (reset! waiting {}))
    (testing "without a database configured, nothing is kept"
      (with-redefs [landing.db/db-name nil
                    landing.db/execute-query down]
        (is (= 500 (:status (post-form (assoc valid-form :key (str (random-uuid)))))))
        (is (empty? @waiting))))))
