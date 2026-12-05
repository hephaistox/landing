(ns landing.clock
  "The time the site reads (REQ-TST-005): rate limits, submission keys, security events and the date a
  contact is stored all ask it here, so a test can set it with `with-redefs` instead of waiting.")

(defn now-ms "Now, in milliseconds since the epoch." [] (System/currentTimeMillis))
