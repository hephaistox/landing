(ns landing.copyright
  "The year of each page's copyright mention, computed when the page is sent.

  The pages are static files: the year written in them is only the year of their last edit. The
  server rewrites the content of `<span class=\"copyright-year\">` with the current year in every
  HTML page it sends, and never lets a page cached before the 1st of January pass as unchanged
  after it (see `last-modified`)."
  (:require
   [clojure.string :as str]
   [landing.clock  :as clock])
  (:import (java.time Instant ZoneId ZonedDateTime)
           (java.time.format DateTimeFormatter)))

(def ^:private zone
  "The year changes at midnight in France, where the publisher is."
  (ZoneId/of "Europe/Paris"))

(defn current-year
  "The year it is in France, by the site's clock (`landing.clock`, socle:REQ-TST-005)."
  []
  (.getYear (.atZone (Instant/ofEpochMilli (clock/now-ms)) zone)))

(defn stamp
  "`html` with the content of each `copyright-year` span replaced by `year`."
  [html year]
  (str/replace html #"(<span class=\"copyright-year\">)\d{4}(</span>)" (str "$1" year "$2")))

(defn last-modified
  "The `Last-Modified` to send for a page stamped with `year`: the file's own date, or the start of
  `year` when the file is older. A browser revalidating a copy from last year then gets the page
  again, with the new year, instead of a `304`."
  [file-last-modified year]
  (let [start (ZonedDateTime/of year 1 1 0 0 0 0 zone)
        file (some-> file-last-modified
                     (ZonedDateTime/parse DateTimeFormatter/RFC_1123_DATE_TIME))]
    (.format DateTimeFormatter/RFC_1123_DATE_TIME
             (.withZoneSameInstant (if (and file (.isAfter file start)) file start)
                                   (ZoneId/of "GMT")))))
