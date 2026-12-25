(ns landing.limits
  "The site's rate limits (socle:REQ-SEC-007, socle:REQ-SEC-016 to socle:REQ-SEC-019, values in REQ-LND-011):
  by address, by caller fingerprint, and globally per entry point. Counting, slowing down, proof of work,
  refusal, the socle's values and the fingerprint are `auto-core.web.domain.limits` and `auto-core.web.middleware.rate-limits`; only the entry
  points' values are landing's.

  Landing has no account, so it has two of the socle's three levels: the address (generous, an address
  may be shared) and the fingerprint (address, browser, language: stricter, it tells apart the people
  behind one address). The fingerprint lacks the TLS fingerprint: TLS ends at the host's proxy. The vigie
  goes apart (`auto-core.web.ops.vigie`).

  Every entry point declares its capacity (socle:REQ-SEC-016), a `:scope :global` rule: its own, or the one of
  the whole site (`:site-second`, `:site-minute`) for the pages and their files.

  The two limiters sign their proofs of work with one secret, and share the delay they put on a request
  near a limit: a request waits `max-delay-ms` at most in all (REQ-LND-007), and answers one challenge."
  (:require
   [auto-core.log                        :as core-log]
   [auto-core.web.domain.limits          :as limits]
   [auto-core.web.domain.vigie           :as vigie]
   [auto-core.web.middleware.rate-limits :as rl]
   [auto-core.web.ops.vigie              :as v]
   [landing.clock                        :as clock]
   [landing.config                       :as config]
   [landing.security                     :as security]
   [landing.vigie-id                     :as vigie-id])
  (:import (java.security SecureRandom)))

(def ^:private minute-ms (* 60 1000))
(def ^:private hour-ms (* 60 minute-ms))
(def ^:private day-ms (* 24 hour-ms))

(defn- to [method uri] (fn [req] (and (= method (:request-method req)) (= uri (:uri req)))))
(def ^:private ping? (to :get "/ping"))
(def ^:private health? (to :get "/health"))
(def ^:private js-error? (to :post "/js-error"))
(def ^:private stats? (to :get "/stats"))
(def ^:private contact? (to :post "/contact"))
(def ^:private csp-report? (to :post "/csp-report"))
(def ^:private preferences? (to :post "/preferences"))
(def ^:private vigie? (to :post "/vigie"))
(defn- api-docs? [{:keys [uri]}] (and uri (.startsWith ^String uri "/api")))

(def address-rules
  "Per address: the socle's defaults for an address, then each entry point's own limits and capacity."
  (into
   limits/address-rules
   [;; the whole site, pages and files included: what one small instance serves
    {:name :site-second
     :scope :global
     :window-ms 1000
     :max 1000}
    {:name :site-minute
     :scope :global
     :window-ms minute-ms
     :max 20000}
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
    ;; erreurs JavaScript (socle:REQ-JRW-004): a page sends at most 3; a flood is a forgery
    {:name :js-error
     :window-ms minute-ms
     :max 10
     :match js-error?}
    {:name :js-error-global
     :scope :global
     :window-ms hour-ms
     :max 1000
     :match js-error?}
    ;; vue réservée (socle:REQ-JRN-012): bounds the password attempts, of one address and of all together
    ;; (socle:REQ-SEC-015: no account to lock, so the ceiling is on the view)
    {:name :stats
     :window-ms minute-ms
     :max 10
     :match stats?}
    {:name :stats-global
     :scope :global
     :window-ms hour-ms
     :max 100
     :match stats?}
    ;; pouls de la vigie: the vigie itself goes through `vigie-rules`; this bounds who tries without
    ;; its token
    {:name :vigie-unknown
     :window-ms minute-ms
     :max 10
     :match vigie?}
    {:name :vigie-unknown-global
     :scope :global
     :window-ms minute-ms
     :max 60
     :match vigie?}
    ;; état de santé (socle:REQ-TST-007): each call opens a database connection and a socket
    {:name :health
     :window-ms minute-ms
     :max 6
     :match health?}
    {:name :health-global
     :scope :global
     :window-ms minute-ms
     :max 60
     :match health?}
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
    ;; mode d'affichage et langue: a choice writes nothing but the visitor's own cookies
    {:name :preferences
     :window-ms minute-ms
     :max 30
     :match preferences?}
    {:name :preferences-global
     :scope :global
     :window-ms minute-ms
     :max 1000
     :match preferences?}
    ;; documentation de l'API (la app only, REQ-LND-006)
    {:name :api-docs
     :window-ms minute-ms
     :max 60
     :match api-docs?}
    {:name :api-docs-global
     :scope :global
     :window-ms minute-ms
     :max 600
     :match api-docs?}]))

(def fingerprint-rules
  "Per fingerprint: the socle's defaults, but 50 a second instead of 20: a first visit loads about 25
  files at once."
  (limits/tune-rules limits/fingerprint-rules 1.0 {:fp-second {:max 50}}))

(defn- refused
  [{:keys [rule global request]}]
  (security/event! :rate-limit request (str (name rule) (when global " (global)"))))

(defn- tuned
  "`rules` as the environment adjusts them (`LANDING_LIMITS_FACTOR`, `LANDING_LIMITS`, see
  `landing.config`): the Audit workflow raises them, so its quick page loads are measured, not refused."
  [rules]
  (limits/tune-rules rules (config/limits-factor) (config/limits-overrides)))

(defn- proof-checked
  "A proof that was supplied and is not valid — made up, expired or already used — is a security event."
  [{:keys [supplied? valid? request]}]
  (when (and supplied? (not valid?)) (security/event! :invalid-input request "proof")))

(def ^:private limiter-options
  "What the two limiters share: the secret of their proofs, the delays and thresholds near a limit
  (socle:REQ-TST-006: `LANDING_LIMITS_MAX_DELAY_MS`, `LANDING_LIMITS_SLOW_RATIO`, `LANDING_LIMITS_PROOF_RATIO`,
  `LANDING_LIMITS_PROOF_BITS`), the clock."
  {:secret (let [b (byte-array 32)]
             (.nextBytes (SecureRandom.) b)
             b)
   :max-delay-ms (config/env-long "LANDING_LIMITS_MAX_DELAY_MS" limits/max-delay-ms)
   :slow-ratio (config/env-double "LANDING_LIMITS_SLOW_RATIO" limits/slow-ratio)
   :proof-ratio (config/env-double "LANDING_LIMITS_PROOF_RATIO" limits/proof-ratio)
   :difficulty (config/env-long "LANDING_LIMITS_PROOF_BITS" 16)
   :on-refusal refused
   :on-proof proof-checked
   :clock #(clock/now-ms)})

(def by-address
  "Created once: the handler is built again for each request (`landing.web-server/app`), the counts must
  outlive it."
  (rl/rate-limiter (tuned address-rules) limiter-options))

(def by-fingerprint
  (rl/rate-limiter (tuned fingerprint-rules) (assoc limiter-options :source-fn limits/fingerprint)))

(def vigie-rules
  "The vigie's own limits, in place of the others (`auto-core.web.domain.vigie/vigie-rules`)."
  vigie/vigie-rules)

(def by-vigie
  (rl/rate-limiter (tuned vigie-rules)
                   {:source-fn (constantly "vigie")
                    ;; logged, not a security event: it is our own monitor, the alert must not count it
                    :on-refusal (fn [{:keys [rule]}]
                                  (core-log/warn (str "rate-limit: vigie refused by " (name rule))))
                    :clock #(clock/now-ms)}))

(defn wrap-rate-limits
  "The vigie (`landing.vigie-id/vigie-request?`) goes through its own limits and is marked
  `:landing/vigie` for what follows; every other request through the address and fingerprint ones."
  [handler]
  (v/wrap-vigie-apart handler
                      {:vigie? vigie-id/vigie-request?
                       :vigie-limits by-vigie
                       :others-limits #(-> %
                                           by-fingerprint
                                           by-address)
                       :marker :landing/vigie}))
