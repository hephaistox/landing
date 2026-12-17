#!/usr/bin/env bb
;; `bb links`: fail when a link to another site, in what is deployed, does not answer (socle:REQ-CHD-010).
;;
;; Every address to another site that a page, stylesheet or script of resources/public cites — `href`,
;; `src`, `action`, `content` or `data-*` attribute, CSS `url()`, structured data (JSON-LD) — is requested (GET, redirects followed).
;; So is every address the server itself reads at runtime, by default (`server-files`): the availability
;; measures. The site's own addresses (hephaistox.fr) are not: the tests check that its pages exist.
;;
;; - A failure (error, timeout, status 4xx or 5xx) is retried twice before it counts.
;; - A 429 (too many requests) is a site limiting robots, not a dead link: it is retried up to 4 times, after
;;   the delay the site asks for (Retry-After, at most 60 s), else 15, 30 then 45 s. A lasting 429 still fails.
;; - A permanent redirect (301, 308) is reported, so the link is updated, but does not fail.
;; - A site that refuses automated requests is declared in links-ignore.edn, with its reason: it is still
;;   requested and reported, not failed on, and is checked by hand.

(ns links
  (:require [babashka.fs :as fs]
            [babashka.http-client :as http]
            [clojure.edn :as edn]
            [clojure.string :as str]))

(def ignored (edn/read-string (slurp "links-ignore.edn")))

(def own-host #"(^|\.)hephaistox\.fr$")

(def patterns
  {"html" #"\s(?:href|src|action|content|data-[\w-]+)=\"(https?://[^\"]+)\""
   "css" #"url\(\s*[\"']?(https?://[^\"')\s]+)"
   "js" #"[\"'`](https?://[^\"'`\s]+)[\"'`]"})

(defn- host [url] (.getHost (java.net.URI. url)))

(def server-files
  "Sources of the server whose addresses to other sites it reads at runtime: each is checked too."
  ["src/landing/availability.clj"])

(defn cited-links
  "{url #{file ...}} of the addresses to other sites the deployed files cite, fragment dropped."
  []
  (reduce (fn [acc f]
            (let [ext (fs/extension f)]
              (reduce (fn [acc [_ url]]
                        (let [url (-> url (str/replace "&amp;" "&") (str/replace #"#.*$" ""))]
                          (if (re-find own-host (host url))
                            acc
                            (update acc url (fnil conj (sorted-set)) (str (fs/relativize "resources/public" f))))))
                      acc
                      (let [text (slurp (str f))]
                        (concat (re-seq (patterns ext) text)
                                ;; the addresses of structured data (JSON-LD): sameAs, url, logo…
                                (when (= "html" ext)
                                  (mapcat #(re-seq (patterns "js") %)
                                          (re-seq #"(?s)<script type=\"application/ld\+json\">.*?</script>"
                                                  text))))))))
          (reduce (fn [acc f]
                    (reduce (fn [acc [_ url]] (update acc url (fnil conj (sorted-set)) f))
                            acc
                            (re-seq #"\"(https://[^\"\s]+)\"" (slurp f))))
                  (sorted-map)
                  server-files)
          (fs/glob "resources/public" "**.{html,css,js}")))

(defn- get-once
  [url]
  (try (http/get url
                 {:throw false
                  :follow-redirects :never
                  :timeout 20000
                  :headers {"User-Agent" "Mozilla/5.0 (compatible; link-check)"
                            "Accept" "text/html,*/*"}})
       (catch Exception e {:status nil :error (or (ex-message e) (str (class e)))})))

(defn retry-delay-ms
  "How long to wait before attempt `attempt` + 1 after `r`: a 429 waits what the site asks for (Retry-After in
  seconds, at most 60 s), else 15 s per attempt; any other failure 3 s per attempt."
  [{:keys [status retry-after]} attempt]
  (if (= 429 status)
    (* 1000 (or (some-> retry-after str/trim parse-long (max 1) (min 60)) (* 15 attempt)))
    (* 3000 attempt)))

(defn check
  "{:ok? :status :error :moved} for `url`, redirects followed (at most 5), a failure retried twice, a 429
  four times."
  [url]
  (loop [attempt 1]
    (let [r (loop [u url hops 0 moved nil]
              (let [{:keys [status headers error]} (get-once u)
                    location (get headers "location")]
                (cond
                  (and status (<= 300 status 399) location (< hops 5))
                  (recur (str (.resolve (java.net.URI. u) location))
                         (inc hops)
                         (or moved (when (#{301 308} status) (str (.resolve (java.net.URI. u) location)))))
                  :else {:ok? (boolean (and status (<= 200 status 299)))
                         :status status
                         :error error
                         :moved moved
                         :retry-after (get headers "retry-after")})))]
      (if (or (:ok? r) (<= (if (= 429 (:status r)) 5 3) attempt))
        r
        (do (Thread/sleep (retry-delay-ms r attempt)) (recur (inc attempt)))))))

(let [links (cited-links)
      results (doall (pmap (fn [[url files]] (assoc (check url) :url url :files files)) links))
      failed (remove :ok? results)
      blocking (remove #(contains? ignored (:url %)) failed)]
  (println (count links) "links to other sites checked")
  (doseq [{:keys [url moved]} results :when moved]
    (println "MOVED   " url "->" moved "(permanent redirect: update the link)"))
  (doseq [{:keys [url status error files]} failed]
    (println (if (contains? ignored url) "DECLARED" "FAILED  ")
             url (or status error) "in" (str/join ", " (take 3 files)) (if (< 3 (count files)) "..." "")
             (if-let [why (ignored url)] (str "-- " why) "")))
  (when (seq blocking)
    (println (count blocking) "link(s) do not answer")
    (System/exit 1))
  (println "Every link answers"))
