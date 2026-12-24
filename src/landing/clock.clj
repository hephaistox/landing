(ns landing.clock
  "The time the site reads (socle:REQ-TST-005): rate limits, submission keys, security events, the date a contact
  is stored, the purge, the copyright year. A test sets it with `with-redefs`; the la app sets it ahead or
  behind with `LANDING_CLOCK_OFFSET_MS`, without an SMTP account (`landing.startup`), added to the system's time, so a duration of an hour, a day or
  three years is checked there without waiting. Production does not set it (socle:REQ-LIV-004), which Deploy
  checks before promoting (`/health` says whether the clock is shifted)."
  (:require
   [landing.config :as config]))

(def offset-ms
  "Milliseconds added to the system's time, read once at start: 0 unless `LANDING_CLOCK_OFFSET_MS` is set."
  (config/env-long "LANDING_CLOCK_OFFSET_MS" 0))

(defn now-ms "Now, in milliseconds since the epoch." [] (+ (System/currentTimeMillis) offset-ms))
