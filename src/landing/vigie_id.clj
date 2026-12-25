(ns landing.vigie-id
  "Telling the vigie's requests from the others: those that carry its token (`LANDING_VIGIE_TOKEN`, in
  `X-Vigie-Token`). Apart from `landing.vigie`, which alerts and so needs the mail: the counts and the
  rate limits only need to recognise it."
  (:require
   [auto-core.web.ops.vigie :as v]
   [landing.config          :as config]))

(defn token [] (config/env-string "LANDING_VIGIE_TOKEN" nil))

(defn vigie-request?
  "Whether `req` carries the vigie's token."
  [req]
  (v/vigie-request? req (token)))
