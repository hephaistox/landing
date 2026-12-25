(ns landing.startup
  "The settings the server refuses to start with (socle:REQ-TST-008). A refused start leaves the previous version in
  service; an accepted one acts on real people before anybody notices."
  (:require
   [auto-core.web.middleware :refer [exception-trace]]
   [clojure.string           :as str]
   [landing.clock            :as clock]
   [landing.mail             :as mail]))

(defn dangerous-settings
  "Why the server must not start with a clock moved by `offset-ms` and the mail account of `smtp`, naming the
  settings; nil when it may. The three years of a contact request, or the day between two acknowledgements, go by
  the clock: moved, it would write to real people."
  [offset-ms {:keys [user pass]}]
  (when (and (not (zero? offset-ms)) (not (str/blank? user)) (not (str/blank? pass)))
    (str
     "LANDING_CLOCK_OFFSET_MS moves the clock while SMTP_USER and SMTP_PASSWORD send real e-mails: "
     "remove the first one, or the two others")))

(defn check!
  "Throws when the settings read are dangerous together."
  []
  (when-let [refusal (dangerous-settings clock/offset-ms mail/smtp-config)]
    (throw (ex-info refusal {:refusal refusal}))))

(defn reason
  "What the log says of the start failure `e`: the setting to correct when it is known (`:refusal`, given by `check!`
  and `landing.db`), else its trace, without its message (socle:REQ-JRN-004)."
  [e]
  (or (some (comp :refusal ex-data) (take-while some? (iterate ex-cause e))) (exception-trace e)))
