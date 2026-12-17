(ns landing.endpoints.resource
  "Returns resources in directory `/`. In :prod, responses (including their
  gzipped form for gzippable content types) are cached in memory on first hit
  so repeat requests skip both disk I/O and compression."
  (:require
   [clojure.string                    :as str]
   [env]
   [landing.availability              :as availability]
   [landing.copyright                 :as copyright]
   [landing.endpoints.cached-response :as cr]
   [landing.page-settings             :as page-settings]
   [landing.published                 :as published]
   [reitit.ring                       :as rring]
   [ring.middleware.not-modified      :refer [wrap-not-modified]]
   [ring.util.response                :as rr]))

(defn- cache-control
  "1 year for a fingerprinted file; every file under a stable name must revalidate (socle:REQ-DEP-001).

  At build time (`build.clj`) every CSS, JS, image, font and icon a page or a stylesheet cites gets a
  name carrying a hash of its content (`custom.34f0a84f.css`): a changed file gets a new URL, so that
  name is safe to cache forever. A file under a stable name may change at the next deploy — a page, the
  manifest every page cites, a PDF, `robots.txt`, and the originals kept for the URLs other sites hold
  (`/favicon.ico`, `og:image`): a visitor must get the new one from their next page on.
  `no-cache` lets the browser store them but forces an `If-Modified-Since` revalidation before use;
  with `wrap-not-modified` that costs a tiny `304` when unchanged. In :dev nothing is fingerprinted, so
  nothing is `immutable`."
  [uri]
  (let [u (or uri "")]
    (cond
      (and (not= :dev env/env) (re-find #"\.[0-9a-f]{8}\.[A-Za-z0-9]+$" u))
      "public, max-age=31536000, immutable"
      :else "no-cache")))

(def ^:private base-handler (rring/create-resource-handler {:path "/"}))

(defn- with-copyright-year
  "An HTML page with its copyright year set to `year`, the settings of its scripts
  (`landing.page-settings`), and a `Last-Modified` no older than the start of that year; any other
  response unchanged."
  [response uri year]
  (if (and response (str/ends-with? (or uri "") ".html"))
    (-> response
        (update :body #(copyright/stamp (page-settings/stamp (slurp %)) year))
        (update :headers
                (fn [headers]
                  (let [k (or (some (fn [k] (when (= "last-modified" (str/lower-case k)) k))
                                    (keys headers))
                              "Last-Modified")]
                    (assoc headers k (copyright/last-modified (get headers k) year))))))
    response))

(def ^:private prepared-for-uri
  "[URI, year] → prepared response (with :body and optional :gzipped bytes). The year is part of
  the key: on the 1st of January, pages are prepared again with the new year."
  (cr/cache-fn (fn [request year]
                 (cr/prepare (with-copyright-year (base-handler request) (:uri request) year)))
               (fn [request year] [(:uri request) year])))

(def ^:private about-site-re
  "The Performances page, per language: it carries the vigie's availability, refreshed daily at runtime."
  #"^/(fr|en)/articles/about-site\.html$")

(defn- about-site-lang
  "The language of the Performances page at `uri`, or nil when `uri` is not that page."
  [uri]
  (second (re-find about-site-re (or uri ""))))

(defn- http-date
  "`epoch-ms` as an RFC 1123 HTTP date in GMT, for a `Last-Modified` header."
  [^long epoch-ms]
  (.format java.time.format.DateTimeFormatter/RFC_1123_DATE_TIME
           (java.time.ZonedDateTime/ofInstant (java.time.Instant/ofEpochMilli epoch-ms)
                                              (java.time.ZoneId/of "GMT"))))

(defn- with-last-modified
  "Set the response's `Last-Modified` to `epoch-ms` (reusing whatever casing the header already has).
  A daily availability refresh then advances it, so `wrap-not-modified` serves the fresh page once
  instead of answering `304` with a stale measure. A nil `epoch-ms` leaves the response unchanged."
  [response epoch-ms]
  (if epoch-ms
    (update response
            :headers
            (fn [headers]
              (let [k (or (some (fn [k] (when (= "last-modified" (str/lower-case k)) k))
                                (keys headers))
                          "Last-Modified")]
                (assoc headers k (http-date epoch-ms)))))
    response))

(def ^:private prepared-about-site
  "Like `prepared-for-uri`, but for the Performances page: the vigie's latest availability
  (`landing.availability`) is injected between the page's AVAILABILITY markers, and its version is part
  of the cache key. A daily refresh bumps the version, so the cached, pre-gzipped page is rebuilt
  then — and only then, with its `Last-Modified` set to the refresh instant. Before the first refresh
  the caller falls back to `prepared-for-uri`, i.e. the value injected at build."
  (cr/cache-fn (fn [request year _version]
                 (let [lang (about-site-lang (:uri request))
                       report (availability/current-report)
                       resp (with-copyright-year (base-handler request) (:uri request) year)]
                   (cr/prepare (cond-> resp
                                 (and report lang (string? (:body resp)))
                                 (-> (update :body #(availability/inject % lang report))
                                     (with-last-modified (availability/fetched-at)))))))
               (fn [request year version] [(:uri request) year version])))

(defn- serve-resource
  "Resources from directory `/` with sensible Cache-Control. In :prod, bodies
  (and their gzipped variants) are cached in memory after first read. Returns
  nil when no resource matches — when the file is not one the site publishes
  (`landing.published`) — so the surrounding
  route chain falls through.

  The Performances page is served through `prepared-about-site` once the vigie's availability has been
  read at least once, so a daily refresh shows without a redeploy; until then, and for every other
  page, through `prepared-for-uri`."
  [request]
  (when (published/published? (:uri request))
    (when-let [prepared
               (if (and (about-site-lang (:uri request)) (availability/current-report))
                 (prepared-about-site request (copyright/current-year) (availability/version))
                 (prepared-for-uri request (copyright/current-year)))]
      (-> prepared
          (cr/serve request)
          (rr/header "Access-Control-Allow-Origin" "*")
          (rr/header "Cache-Control" (cache-control (:uri request)))))))

(def resource-handler
  "`serve-resource` wrapped in `wrap-not-modified`: when the client sends
  `If-Modified-Since` and the resource's `Last-Modified` is no newer, it
  answers `304 Not Modified` (empty body) instead of resending the file. The
  base resource handler already emits `Last-Modified`; this makes the
  `no-cache` HTML revalidation cheap. A nil response (no match) passes through."
  (wrap-not-modified serve-resource))
