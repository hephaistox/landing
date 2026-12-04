(ns landing.endpoints.resource
  "Returns resources in directory `/`. In :prod, responses (including their
  gzipped form for gzippable content types) are cached in memory on first hit
  so repeat requests skip both disk I/O and compression."
  (:require
   [clojure.string                    :as str]
   [env]
   [landing.copyright                 :as copyright]
   [landing.endpoints.cached-response :as cr]
   [landing.published                 :as published]
   [reitit.ring                       :as rring]
   [ring.middleware.not-modified      :refer [wrap-not-modified]]
   [ring.util.response                :as rr]))

(defn- cache-control
  "1 year for a fingerprinted file; pages and other assets must revalidate.

  At build time (`build.clj`) every CSS, JS, image, font and icon a page or a stylesheet cites gets a
  name carrying a hash of its content (`custom.34f0a84f.css`): a changed file gets a new URL, so that
  name is safe to cache forever. A page or an asset under a stable name may change at the next deploy
  — HTML, and the originals kept for the URLs other sites hold (`/favicon.ico`, `og:image`).
  `no-cache` lets the browser store them but forces an `If-Modified-Since` revalidation before use;
  with `wrap-not-modified` that costs a tiny `304` when unchanged. In :dev nothing is fingerprinted, so
  nothing is `immutable`."
  [uri]
  (let [u (or uri "")]
    (cond
      (and (not= :dev env/env) (re-find #"\.[0-9a-f]{8}\.[A-Za-z0-9]+$" u))
      "public, max-age=31536000, immutable"
      (re-find #"\.(html|css|js|woff2?|ttf|png|jpg|jpeg|gif|svg|ico|webp)$" u) "no-cache"
      :else "public, max-age=600")))

(def ^:private base-handler (rring/create-resource-handler {:path "/"}))

(defn- with-copyright-year
  "An HTML page with its copyright year set to `year`, and a `Last-Modified` no older than the
  start of that year; any other response unchanged."
  [response uri year]
  (if (and response (str/ends-with? (or uri "") ".html"))
    (-> response
        (update :body #(copyright/stamp (slurp %) year))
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

(def ^:private not-static
  "Files that live under `resources/public` but must never be served as static assets. The admin
  diagnostics shell is one: it has its own route, which decides whether it is exposed at all — and
  reaching it through the public directory would bypass that decision. It stays in `public` because
  the build's asset fingerprinting walks that directory and has a case for it."
  #{"/all-kind-of-checks.html"})

(defn- serve-resource
  "Resources from directory `/` with sensible Cache-Control. In :prod, bodies
  (and their gzipped variants) are cached in memory after first read. Returns
  nil when no resource matches — when the file is not one the site publishes
  (`landing.published`), or one the static handler must not serve — so the surrounding
  route chain falls through."
  [request]
  (when (and (published/published? (:uri request)) (not (contains? not-static (:uri request))))
    (when-let [prepared (prepared-for-uri request (copyright/current-year))]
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
