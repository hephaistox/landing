(ns landing.handler
  "Handler turns an http http-request into a response"
  (:require
   [auto-core.log                     :as core-log]
   [clojure.string                    :as str]
   [env]
   [landing.config                    :as config]
   [landing.endpoints.contact         :refer [contact-route]]
   [landing.endpoints.csp-report      :refer [csp-report-route]]
   [landing.endpoints.default-handler :refer
                                      [default-handler error-page not-found-for-lang wants-page?]]
   [landing.endpoints.health          :refer [health-route]]
   [landing.endpoints.ping            :refer [ping-route]]
   [landing.endpoints.resource        :refer [resource-handler]]
   [landing.endpoints.stats           :refer [js-error-route stats-route]]
   [landing.endpoints.swagger         :refer [api-swagger]]
   [landing.endpoints.version         :as version]
   [landing.language                  :as    language
                                      :refer [pick-lang]]
   [landing.limits                    :as limits]
   [landing.preferences               :refer [preferences-route]]
   [landing.published                 :as published]
   [landing.security                  :as security]
   [landing.stats                     :as stats]
   [landing.vigie                     :as vigie]
   [reitit.ring                       :as rring]))

(def ^:private varies-with-visitor
  "The header of a response that depends on the visitor's language, so that a cache keeps one per language
  (auto-core's `lang-redirect` says the same)."
  {"Vary" "Accept-Language, Cookie"})

(defn root-redirect-route
  "Redirect `/` to the language-specific static index page.
  Honors `lang` cookie, then `Accept-Language`, then defaults to `fr`."
  [prefix]
  (let [redirect (fn [req]
                   {:status 302
                    :headers (assoc varies-with-visitor
                                    "Location"
                                    (str "/" (pick-lang req) "/index.html"))})]
    [prefix {:get {:handler redirect}
             :head {:handler redirect}}]))

(defn lang-page-redirect-route
  "Redirect a top-level static page (e.g. `/index.html`, `/404.html`) to its
  language-prefixed location."
  [path]
  (let [redirect (fn [req]
                   {:status 302
                    :headers
                    (assoc varies-with-visitor "Location" (str "/" (pick-lang req) path))})]
    [path {:get {:handler redirect}
           :head {:handler redirect}}]))

(def ^:private legacy-slug-re
  "Shape a legacy article slug must have to be echoed into a `Location` header: letters, digits, and
  `.`/`_`/`-`. Every real article name matches (`who-are-we`, `legal-notice`, …).

  This is a **header-injection guard**, not tidiness. Reitit percent-decodes a path param, so
  `/articles/foo%0d%0aSet-Cookie:%20x=1` would otherwise put a raw CRLF inside the redirect's
  `Location` — and http-kit writes header values as given, so the attacker's line becomes a real
  header of our response. Anything outside the shape 404s instead."
  #"^[A-Za-z0-9._-]+$")

(def ^:private query-re
  "Shape a query string must have to follow a redirect: what a form or a campaign link writes."
  #"^[A-Za-z0-9._~&=%+-]*$")

(defn- redirect-query
  "`?` and the query string of `req`, to follow a redirect; nothing without one."
  [{:keys [query-string]}]
  (when (seq query-string) (str "?" query-string)))

(defn legacy-articles-route
  "Rewrite legacy `/articles/<slug>` URLs (no language prefix) to `/<lang>/articles/<slug>.html`, query string kept
  (socle:REQ-LAN-003). Only matches a single path segment, so `/articles/foo/bar` is *not* silently rewritten, and only
  a slug of `legacy-slug-re` that names a page published today, with a query string of `query-re`, is redirected: any
  other is « page not found »."
  [prefix]
  (let [redirect (fn [{:keys [path-params query-string]
                       :as req}]
                   (let [slug (str/replace (str (:slug path-params)) #"\.html$" "")
                         lang (pick-lang req)
                         page (str "/" lang "/articles/" slug ".html")]
                     (if (and (re-matches legacy-slug-re slug)
                              (re-matches query-re (str query-string))
                              (published/published? page))
                       {:status 301
                        :headers
                        (assoc varies-with-visitor "Location" (str page (redirect-query req)))}
                       (not-found-for-lang req lang))))]
    [(str prefix "/:slug")
     {:get {:handler redirect}
      :head {:handler redirect}}]))

(def ^:private lang-path-re
  "An address under a language: `/fr/...`."
  (re-pattern (str "^/(" language/lang-alt ")/")))

(defn lang-fallback-handler
  "When the request path starts with a language (`/fr/...`) but no resource matched,
  serve the language-appropriate 404 directly. The path itself signals
  language intent, so we use it instead of the cookie/Accept-Language
  heuristic used by `default-handler`."
  [req]
  (when-let [lang (second (re-find lang-path-re (str (:uri req))))] (not-found-for-lang req lang)))

(defn lang-home-route
  "Redirect (301) the bare address of a language, `/fr` for example, to its home page."
  [lang]
  (let [redirect (constantly {:status 301
                              :headers {"Location" (str "/" lang "/index.html")}})]
    [(str "/" lang)
     {:get {:handler redirect}
      :head {:handler redirect}}]))

(def api-docs?
  "Whether the API documentation is served (`landing.endpoints.version`)."
  version/api-docs?)

(defn router
  []
  (rring/router [(ping-route "/ping")
                 (health-route "/health")
                 (version/version-route "/version")
                 (root-redirect-route "/")
                 (lang-page-redirect-route "/index.html")
                 (lang-page-redirect-route "/404.html")
                 (mapv lang-home-route language/languages)
                 (legacy-articles-route "/articles")
                 (contact-route "/contact")
                 (csp-report-route "/csp-report")
                 (preferences-route "/preferences")
                 (js-error-route "/js-error")
                 (stats-route "/stats")
                 (vigie/heartbeat-route "/vigie")
                 (when (api-docs? env/env (System/getenv "LANDING_API_DOCS"))
                   (api-swagger "/api"))]))

(def content-security-policy
  "What a page may load. Everything we serve is same-origin, so the policy is `'self'` plus deliberate
  widenings:
   - `frame-src` the video provider's no-cookie domain, the only frame a page opens, on the visitor's
     click (`video-consent.js`).
   - `frame-ancestors 'none'` — nobody frames us, not even our own pages; `X-Frame-Options: DENY` says
     the same to a browser that does not read it (socle:REQ-SWB-007).
  No inline script, no `eval`, no inline style: the handlers live in `/js/*.js`, the layout the pages
  carried in `style=` attributes in `css/inline.css` (socle:REQ-SWB-005). A script may still set a style
  through the DOM (`element.style`), which the policy does not govern. Violations are sent to
  `/csp-report` (socle:REQ-JRW-002)."
  (str "default-src 'self'; "
       "script-src 'self'; " "style-src 'self'; "
       "img-src 'self' data:; " "font-src 'self'; "
       "connect-src 'self'; " "frame-src https://www.youtube-nocookie.com; "
       "object-src 'none'; " "base-uri 'self'; "
       "form-action 'self'; " "frame-ancestors 'none'; "
       "report-uri /csp-report; " "report-to csp"))

(def permissions-policy
  "Browser features no page uses are turned off (socle:REQ-SWB-013); the few the video player asks for are
  granted to it alone. Only features the browsers still know: Chrome logs an error for an unknown one
  (`interest-cohort` and `browsing-topics`, gone with FLoC and the Topics API)."
  (str/join ", "
            ["accelerometer=()"
             "bluetooth=()"
             "camera=()"
             "display-capture=()"
             "geolocation=()"
             "gyroscope=()"
             "hid=()"
             "magnetometer=()"
             "microphone=()"
             "midi=()"
             "payment=()"
             "screen-wake-lock=()"
             "serial=()"
             "usb=()"
             "autoplay=(\"https://www.youtube-nocookie.com\")"
             "encrypted-media=(\"https://www.youtube-nocookie.com\")"
             "fullscreen=(self \"https://www.youtube-nocookie.com\")"
             "picture-in-picture=(\"https://www.youtube-nocookie.com\")"]))

(defn wrap-security-headers
  "Add the response headers a browser needs to defend the page. The CSP is enforced, and reports its
  violations. HSTS is production-only, and without `includeSubDomains`: it would otherwise bind every
  subdomain of the apex to HTTPS, including ones this app knows nothing about."
  [handler]
  (fn [req]
    ;; `some->` so a nil (no response at all) stays nil rather than becoming a status-less map
    (some-> (handler req)
            (update :headers
                    (fn [h]
                      (cond-> (assoc h
                                     "X-Content-Type-Options" "nosniff"
                                     "Referrer-Policy" "strict-origin-when-cross-origin"
                                     "X-Frame-Options" "DENY"
                                     "Content-Security-Policy" content-security-policy
                                     "Reporting-Endpoints" "csp=\"/csp-report\""
                                     "Permissions-Policy" permissions-policy)
                        (= :prod env/env) (assoc "Strict-Transport-Security"
                                                 "max-age=31536000")))))))

(def ^:private safe-methods
  "Methods that read only: they may arrive over plain HTTP and be redirected by the proxy."
  #{:get :head :options})

(defn wrap-refuse-plain-http-writes
  "Refuse a request that writes when the proxy says it came over plain HTTP.

  Clever Cloud ends TLS and redirects HTTP to HTTPS (its « Force HTTPS » option), then forwards
  `X-Forwarded-Proto`. A write that still arrives marked `http` crossed the network in clear: it is
  refused rather than processed, whatever the proxy did. Without the header (local development,
  tests) nothing is refused."
  [handler]
  (fn [req]
    (if (and (= "http" (get-in req [:headers "x-forwarded-proto"]))
             (not (safe-methods (:request-method req))))
      (do (security/event! :plain-http-write req)
          {:status 403
           :headers {"Content-Type" "text/plain; charset=utf-8"}
           :body "HTTPS required"})
      (handler req))))

(defn cross-site?
  "Whether a request was sent by another site's page, read from what the browser declares.

  `Sec-Fetch-Site`, sent by every current browser, decides when present: only `cross-site` is
  another site. Without it, an `Origin` whose host is not the one the request was sent to says the
  same — `null` included (a sandboxed frame, a privacy redirect). A request with neither header did
  not come from a browser page: it is not a forgery of a visitor's browser, and the rate limits deal
  with it."
  [{:keys [headers]}]
  (let [fetch-site (get headers "sec-fetch-site")
        origin (get headers "origin")]
    (cond
      fetch-site (= "cross-site" fetch-site)
      origin (not= (str/replace origin #"^[a-z]+://" "") (get headers "host"))
      :else false)))

(defn wrap-refuse-cross-site-writes
  "Refuse a write that another site made a visitor's browser send (CSRF).

  The site has no session, so there is no anti-forgery token to tie to one; a token would need a
  cookie for every visitor, which the socle forbids for a visitor who is not signed in. What the
  forgery would buy is the visitor's IP: a form posted from many browsers escapes the per-IP limit.
  The browser's own `Sec-Fetch-Site` and `Origin` headers tell such a request apart, without any
  cookie and without JavaScript."
  [handler]
  (fn [req]
    (if (and (not (safe-methods (:request-method req))) (cross-site? req))
      (do (security/event! :cross-site-write req)
          {:status 403
           :headers {"Content-Type" "text/plain; charset=utf-8"}
           :body "Cross-site request refused"})
      (handler req))))

(def canonical-host
  "The site's one address: every page's `<link rel=canonical>` names it."
  "hephaistox.fr")

(def alias-hosts
  "The other names the site answers to, each redirected to `canonical-host` so that a search engine sees
  one site, not several copies of it. Listed rather than « any other host »: the la app and development
  answer under their own names and must keep doing so."
  #{"www.hephaistox.fr" "hephaistox.com" "www.hephaistox.com"})

(defn- request-host
  "The name `req` asks the site under, without its port; nil when it names none."
  [req]
  (some-> (get-in req [:headers "host"])
          str/lower-case
          (str/replace #":\d+$" "")))

(defn wrap-noindex
  "Tell search engines not to index what is served under another name than the site's own (REQ-LND-036): the la
  app, and the addresses Clever gives. It goes by the name asked, not by a setting, which could be forgotten on
  la or copied to production. A redirect of `alias-hosts` is left alone: it leads to the site."
  [handler]
  (fn [req]
    (let [host (request-host req)
          response (handler req)]
      (if (or (nil? host) (= canonical-host host) (contains? alias-hosts host))
        response
        (some-> response
                (assoc-in [:headers "X-Robots-Tag"] "noindex"))))))

(def ^:private site-path-re
  "Shape a path must have to be echoed into a `Location` header (socle:REQ-SWB-011, socle:REQ-LAN-005): one leading
  slash, then segments of letters, digits, `.`, `_` and `-`. Every address of the site has it. A path
  starting with `//` would be read by a browser as another site's address, and a `%` sequence is nothing
  a page of the site is named with: neither is ever redirected."
  #"^/(?:[A-Za-z0-9._-]+(?:/[A-Za-z0-9._-]+)*/?)?$")

(defn wrap-pdf-canonical
  "Name the one address of each PDF the site serves (REQ-LND-037): a page does it by its `<link rel=canonical>`,
  which a PDF cannot hold, and a search engine that knew it under another name keeps taking it for a copy. Only
  a file found, at an address of the site's shape, is named."
  [handler]
  (fn [{:keys [uri]
        :as req}]
    (let [response (handler req)]
      (if (and (contains? #{200 304} (:status response))
               (str/ends-with? (str uri) ".pdf")
               (re-matches site-path-re uri))
        (assoc-in response
         [:headers "Link"]
         (str "<https://" canonical-host uri ">; rel=\"canonical\""))
        response))))

(defn- may-redirect?
  "Whether the address of `req` may be copied into a redirection: its path (`site-path-re`) and its query string
  (`query-re`) hold characters of the closed lists only (socle:REQ-LAN-005)."
  [{:keys [uri query-string]}]
  (and (re-matches site-path-re (str uri)) (re-matches query-re (str query-string))))

(def ^:private lang-alone-re
  "A path that names a language alone: `/fr`, `/en/`."
  (re-pattern (str "/(" language/lang-alt ")/?")))

(defn- lang-home
  "The home page of the language a path names alone (`/fr`, `/en/`), else nil."
  [uri]
  (when-let [lang (second (re-matches lang-alone-re (str uri)))] (str "/" lang "/index.html")))

(defn wrap-canonical-host
  "Redirect (301) a read sent to one of `alias-hosts` to the same page on `canonical-host`, over HTTPS,
  query string kept. Only an address of the site's shape (`may-redirect?`) is redirected: any other is
  answered « page not found » where it arrived. Another method is served where it arrived: a redirect
  would lose its body."
  [handler]
  (fn [req]
    (let [host (request-host req)]
      (if (and (contains? alias-hosts host) (#{:get :head} (:request-method req)))
        (if (may-redirect? req)
          {:status 301
           :headers {"Location" (str "https://" canonical-host (:uri req) (redirect-query req))}}
          (not-found-for-lang req (pick-lang req)))
        (handler req)))))

(defn wrap-strip-trailing-slash
  "Give each page a single address: a read whose URI ends with a slash (except the root `/`) is
  redirected (301) to the slash-less form, query string kept, which is also the form each page's
  `<link rel=canonical>` names; `/fr/` goes to the home page of its language. Only an address of
  the site's shape (`may-redirect?`) is redirected: any other is answered « page not found », so the
  redirect never leads out of the site. Another method is routed as if the slash were absent, a
  redirect would lose its body. The Swagger UI is exempt — it is served from the *directory* path
  `/api/api-docs/`, whose trailing slash is significant (stripping it 404s the docs)."
  [handler]
  (fn [req]
    (let [uri (str (:uri req))]
      (if (and (> (count uri) 1)
               (str/ends-with? uri "/")
               (not (str/starts-with? uri "/api/api-docs")))
        (cond
          (not (#{:get :head} (:request-method req))) (handler
                                                       (assoc req :uri (str/replace uri #"/+$" "")))
          (may-redirect? req) {:status 301
                               :headers {"Location" (str (or (lang-home uri)
                                                             (subs uri 0 (dec (count uri))))
                                                         (redirect-query req))}}
          :else (not-found-for-lang req (pick-lang req)))
        (handler req)))))

(def max-headers-bytes
  "The most a request's headers may weigh, names and values together (socle:REQ-SEC-006): 16 KB, or
  `LANDING_MAX_HEADERS_BYTES`. The server bounds each header line (8 KB) and the body (1 MB,
  `landing.web-server`); this bounds their sum."
  (config/env-long "LANDING_MAX_HEADERS_BYTES" (* 16 1024)))

(defn wrap-bounded-headers
  "Refuse (431) a request whose headers together weigh more than `max-headers-bytes`, before anything
  reads them."
  [handler]
  (fn [req]
    (if (< max-headers-bytes
           (reduce-kv (fn [n k v] (+ n (count k) (count (str v)))) 0 (:headers req)))
      {:status 431
       :headers {"Content-Type" "text/plain; charset=utf-8"}
       :body "Request headers too large"}
      (handler req))))

(defn request-timeout-ms
  "The longest a request may take (socle:REQ-SEC-008, REQ-LND-007): 7 seconds, or `LANDING_REQUEST_TIMEOUT_MS`.
  It covers the slow-down near a rate limit (2 s at most, `landing.limits`) and the database (5 s at most,
  `landing.db`), and ends before the contact page gives up waiting (8 s)."
  []
  (config/env-long "LANDING_REQUEST_TIMEOUT_MS" 7000))

(defn wrap-request-timeout
  "Interrupt a request that lasts longer than `timeout-ms` and answer 503, with when to come back, by the site's error page
  when a browser shows the answer (socle:REQ-LAN-007): the
  thread that serves it is interrupted, so a wait or a call to the database ends there. An exception of
  the handler is thrown again as it was."
  ([handler] (wrap-request-timeout handler (request-timeout-ms)))
  ([handler timeout-ms]
   (fn [req]
     (let [work (future (try {:response (handler req)} (catch Throwable t {:thrown t})))
           {:keys [response thrown]
            :as done}
           (deref work timeout-ms nil)]
       (cond
         (nil? done) (do (future-cancel work)
                         (core-log/error (str "Request interrupted after " timeout-ms
                                              " ms: " (some-> (:request-method req)
                                                              name)
                                              " " (stats/counted-name (:uri req))))
                         (-> (if (wants-page? req)
                                 (error-page req 503)
                                 {:status 503
                                  :headers {"Content-Type" "text/plain; charset=utf-8"}
                                  :body "The server took too long to answer"})
                             (update :headers assoc "Retry-After" "10" "Cache-Control" "no-store")))
         thrown (throw thrown)
         :else response)))))

(defn handler
  []
  (-> (rring/ring-handler (router)
                          (rring/routes resource-handler lang-fallback-handler default-handler)
                          {})
      ;; before any route: a write sent in clear is refused, never processed
      wrap-refuse-plain-http-writes
      ;; a write another site's page made the browser send is refused, never processed
      wrap-refuse-cross-site-writes
      ;; normalize the URI (drop trailing slash) before routing sees it
      wrap-strip-trailing-slash
      ;; one address for the whole site
      wrap-canonical-host
      ;; oversized headers are refused before anything reads them
      wrap-bounded-headers
      ;; every refusal below is recorded as a security event
      security/wrap-security-events
      ;; a source over its limits costs nothing more than counting
      limits/wrap-rate-limits
      ;; no request lasts longer than its maximum, the wait near a rate limit included
      wrap-request-timeout
      ;; counted anonymously, every refusal included, those of the rate limits too (landing.stats)
      stats/wrap-stats
      wrap-pdf-canonical
      ;; every response too, a refusal included
      wrap-noindex
      ;; outermost, so every response carries them: a page, a redirect to the canonical host, a refusal
      wrap-security-headers))
