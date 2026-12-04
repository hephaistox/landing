(ns landing.limits
  "The site's rate limits (REQ-SEC-007, REQ-SEC-016 to REQ-SEC-019 of the socle, values in REQ-LND-011):
  by address, by caller fingerprint, and globally per entry point. Counting, slowing down, proof of work
  and refusal are `auto-web.middleware.rate-limits`; only the values are landing's.

  Landing has no account, so it has two of the socle's three levels: the address (generous, an address
  may be shared) and the fingerprint (address, browser, language: stricter, it tells apart the people
  behind one address). The fingerprint lacks the TLS fingerprint: TLS ends at the host's proxy."
  (:require
   [auto-web.middleware.rate-limits :as rl]
   [landing.security                :as security]))

(def ^:private second-ms 1000)
(def ^:private minute-ms (* 60 second-ms))
(def ^:private hour-ms (* 60 minute-ms))
(def ^:private day-ms (* 24 hour-ms))

(defn- to [method uri] (fn [req] (and (= method (:request-method req)) (= uri (:uri req)))))
(def ^:private ping? (to :get "/ping"))
(def ^:private contact? (to :post "/contact"))
(def ^:private csp-report? (to :post "/csp-report"))
(defn- api-docs? [{:keys [uri]}] (and uri (.startsWith ^String uri "/api")))

(def address-rules
  "Per address: the socle's defaults for an address, then each entry point's own limits and capacity."
  [{:name :second
    :window-ms second-ms
    :max 100}
   {:name :minute
    :window-ms minute-ms
    :max 1500}
   {:name :hour
    :window-ms hour-ms
    :max 15000}
   {:name :day
    :window-ms day-ms
    :max 100000}
   ;; sonde de disponibilité (REQ-LND-004)
   {:name :ping
    :window-ms 7000
    :max 3
    :match ping?}
   {:name :ping-global
    :scope :global
    :window-ms minute-ms
    :max 300
    :match ping?}
   ;; formulaire de contact (REQ-CTC-009): each submission is a row and an e-mail
   {:name :contact
    :window-ms 6000
    :max 2
    :match contact?}
   {:name :contact-hour
    :window-ms hour-ms
    :max 10
    :match contact?}
   {:name :contact-day
    :window-ms day-ms
    :max 20
    :match contact?}
   {:name :contact-global
    :scope :global
    :window-ms hour-ms
    :max 100
    :match contact?}
   ;; rapports de violation de CSP
   {:name :csp-report
    :window-ms minute-ms
    :max 20
    :match csp-report?}
   {:name :csp-report-global
    :scope :global
    :window-ms hour-ms
    :max 2000
    :match csp-report?}
   ;; documentation de l'API (la app only, REQ-LND-006)
   {:name :api-docs
    :window-ms minute-ms
    :max 60
    :match api-docs?}])

(def fingerprint-rules
  "Per fingerprint: the socle's defaults, but 50 a second instead of 20: a first visit loads about 25
  files at once."
  [{:name :fp-second
    :window-ms second-ms
    :max 50}
   {:name :fp-minute
    :window-ms minute-ms
    :max 300}
   {:name :fp-hour
    :window-ms hour-ms
    :max 3000}
   {:name :fp-day
    :window-ms day-ms
    :max 20000}])

(defn fingerprint
  "The caller as far as the request tells: its address, browser and language."
  [req]
  (str (rl/client-ip req)
       "|" (get-in req [:headers "user-agent"])
       "|" (get-in req [:headers "accept-language"])))

(defn- refused
  [{:keys [rule global request]}]
  (security/event! :rate-limit request (str (name rule) (when global " (global)"))))

(def by-address
  "Created once: the handler is built again for each request (`landing.web-server/app`), the counts must
  outlive it."
  (rl/rate-limiter address-rules {:on-refusal refused}))

(def by-fingerprint
  (rl/rate-limiter fingerprint-rules
                   {:source-fn fingerprint
                    :on-refusal refused}))

(defn wrap-rate-limits
  [handler]
  (-> handler
      by-fingerprint
      by-address))
