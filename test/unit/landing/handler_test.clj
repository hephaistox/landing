(ns landing.handler-test
  (:require
   [clojure.java.io   :as io]
   [clojure.string    :as str]
   [clojure.test      :refer [deftest is testing]]
   [env]
   [landing.config]
   [landing.copyright]
   [landing.handler   :as sut]
   [landing.language  :as language]
   [ring.mock.request :as mock]))

(defn- get-route
  "Invoke the route's :get handler with the given request."
  [route req]
  (let [h (get-in (second route) [:get :handler])] (h req)))

(defn- body-string
  "Coerce a ring response body to a string regardless of the underlying type."
  [body]
  (cond
    (string? body) body
    (instance? (Class/forName "[B") body) (String. ^bytes body "UTF-8")
    (instance? java.io.File body) (slurp body)
    (instance? java.io.InputStream body) (slurp body)
    :else (str body)))

(deftest root-redirect-test
  (testing "a cache keeps one redirection per language"
    (is (= "Accept-Language, Cookie"
           (-> (get-route (sut/root-redirect-route "/") {})
               (get-in [:headers "Vary"])))))
  (testing "defaults to French when no cookie nor Accept-Language"
    (is (= "/fr/index.html"
           (-> (get-route (sut/root-redirect-route "/") {})
               (get-in [:headers "Location"])))))
  (testing "honors lang cookie"
    (is (= "/en/index.html"
           (-> (get-route (sut/root-redirect-route "/")
                          {:headers {"cookie" "foo=bar; lang=:en; baz=qux"}})
               (get-in [:headers "Location"]))))
    (is (= "/fr/index.html"
           (-> (get-route (sut/root-redirect-route "/") {:headers {"cookie" "lang=:fr"}})
               (get-in [:headers "Location"])))))
  (testing "falls back to Accept-Language when no cookie"
    (is (= "/en/index.html"
           (-> (get-route (sut/root-redirect-route "/")
                          {:headers {"accept-language" "en-US,en;q=0.9,fr;q=0.8"}})
               (get-in [:headers "Location"])))))
  (testing "cookie wins over Accept-Language"
    (is (= "/fr/index.html"
           (-> (get-route (sut/root-redirect-route "/")
                          {:headers {"cookie" "lang=:fr"
                                     "accept-language" "en"}})
               (get-in [:headers "Location"])))))
  (testing "accepts the colon-less cookie form (current writer)"
    (is (= "/en/index.html"
           (-> (get-route (sut/root-redirect-route "/") {:headers {"cookie" "lang=en"}})
               (get-in [:headers "Location"])))))
  (testing "accepts the URL-encoded legacy form (%3A)"
    (is (= "/en/index.html"
           (-> (get-route (sut/root-redirect-route "/") {:headers {"cookie" "lang=%3Aen"}})
               (get-in [:headers "Location"])))))
  (testing "tolerates capitalized Cookie header"
    (is (= "/en/index.html"
           (-> (get-route (sut/root-redirect-route "/") {:headers {"Cookie" "lang=en"}})
               (get-in [:headers "Location"]))))))

(deftest legacy-articles-redirect-test
  (testing "rewrites legacy /articles/<slug> to /<lang>/articles/<slug>.html"
    (is (= "/fr/articles/rivalis.html"
           (-> (get-route (sut/legacy-articles-route "/articles") {:path-params {:slug "rivalis"}})
               (get-in [:headers "Location"])))))
  (testing "preserves an existing .html suffix"
    (is (= "/fr/articles/projets.html"
           (-> (get-route (sut/legacy-articles-route "/articles")
                          {:path-params {:slug "projets.html"}})
               (get-in [:headers "Location"])))))
  (testing "uses cookie language"
    (is (= "/en/articles/rivalis.html"
           (-> (get-route (sut/legacy-articles-route "/articles")
                          {:headers {"cookie" "lang=:en"}
                           :path-params {:slug "rivalis"}})
               (get-in [:headers "Location"])))))
  (testing "accepts the colon-less cookie form on legacy article redirect"
    (is (= "/en/articles/rivalis.html"
           (-> (get-route (sut/legacy-articles-route "/articles")
                          {:headers {"cookie" "lang=en"}
                           :path-params {:slug "rivalis"}})
               (get-in [:headers "Location"])))))
  (testing "keeps the query string of a campaign link"
    (is (= "/fr/articles/rivalis.html?utm_source=mail"
           (-> (get-route (sut/legacy-articles-route "/articles")
                          {:path-params {:slug "rivalis"}
                           :query-string "utm_source=mail"})
               (get-in [:headers "Location"])))))
  (testing "a query string of another shape, or a page that does not exist, is not redirected"
    (doseq [req [{:path-params {:slug "rivalis"}
                  :query-string "a=\"<b>"}
                 {:path-params {:slug "no-such-page"}}
                 {:path-params {:slug ".html"}}]
            :let [resp (get-route (sut/legacy-articles-route "/articles") req)]]
      (is (= 404 (:status resp)) (pr-str req))
      (is (nil? (get-in resp [:headers "Location"])))))
  (testing "a HEAD is answered as the GET"
    (is (= 301 (:status ((sut/handler) (mock/request :head "/articles/rivalis"))))))
  (testing "a slug carrying control characters never reaches the Location header"
    ;; reitit percent-decodes the path param, so `%0d%0a` arrives as a real CRLF; http-kit writes
    ;; header values as given, and the attacker's line would become a header of our response
    (doseq [slug ["foo\r\nSet-Cookie: injecte=1" "foo\nX-Injecte: 1" "foo bar" "../../etc/passwd"]]
      (let [resp (get-route (sut/legacy-articles-route "/articles") {:path-params {:slug slug}})]
        (is (= 404 (:status resp)) (str "refused: " (pr-str slug)))
        (is (nil? (get-in resp [:headers "Location"])) (str "no redirect for: " (pr-str slug)))))))

(deftest content-security-policy-test
  (let [policy sut/content-security-policy
        headers (:headers ((sut/handler)
                           (assoc (mock/request :get "/ping")
                                  :remote-addr
                                  (str "10.5." (rand-int 250) "." (rand-int 250)))))]
    (testing "enforced, not report-only, and reporting its violations"
      (is (= policy (get headers "Content-Security-Policy")))
      (is (nil? (get headers "Content-Security-Policy-Report-Only")))
      (is (str/includes? policy "report-uri /csp-report"))
      (is (= "csp=\"/csp-report\"" (get headers "Reporting-Endpoints"))))
    (testing "no inline script, no eval, no inline style"
      (is (re-find #"script-src 'self';" policy))
      (is (re-find #"style-src 'self';" policy))
      (is (not (str/includes? policy "unsafe-inline")))
      (is (not (str/includes? policy "unsafe-eval"))))
    (testing "the only frame is the no-cookie video player"
      (is (str/includes? policy "frame-src https://www.youtube-nocookie.com;")))
    (testing "the directives the app needs"
      (is (str/includes? policy "frame-ancestors 'none'"))
      (is (str/includes? policy "object-src 'none'")))
    (testing "unused browser features are off"
      (is (str/includes? (get headers "Permissions-Policy") "camera=()"))
      (is (str/includes? (get headers "Permissions-Policy") "geolocation=()"))
      (doseq [unknown ["browsing-topics" "interest-cohort"]]
        (is (not (str/includes? (get headers "Permissions-Policy") unknown))
            (str unknown " is unknown to Chrome")))
      (is (= "DENY" (get headers "X-Frame-Options"))
          "socle:REQ-SWB-007, as strict as frame-ancestors 'none'")
      (is (str/includes? (get headers "Content-Security-Policy") "frame-ancestors 'none'")))))

(deftest lang-fallback-handler-test
  (testing "Missing /fr/... returns a real 404 in French"
    (let [resp (sut/lang-fallback-handler {:uri "/fr/articles/does-not-exist.html"})]
      (is (= 404 (:status resp)))
      (is (str/includes? (body-string (:body resp)) "Page introuvable"))))
  (testing "Missing /en/... returns a real 404 in English"
    (let [resp (sut/lang-fallback-handler {:uri "/en/missing"})]
      (is (= 404 (:status resp)))
      (is (str/includes? (body-string (:body resp)) "Page not found"))))
  (testing "Missing /pl/... returns a real 404 in Polish"
    (let [resp (sut/lang-fallback-handler {:uri "/pl/missing"})]
      (is (= 404 (:status resp)))
      (is (str/includes? (body-string (:body resp)) "Nie znaleziono strony"))))
  (testing "Paths outside a language are not handled here"
    (is (nil? (sut/lang-fallback-handler {:uri "/something"})))))

;; ----------------------------------------------------------------------------
;; Integration tests — hit the wired-up handler chain against real resources.
;; ----------------------------------------------------------------------------

(def article-slugs
  ["rivalis"
   "projets"
   "automaton"
   "realisations"
   "hephaistox"
   "publications"
   "montecarlo"
   "who-are-we"
   "contacts"
   "about-site"
   "legal-notice"
   "privacy"
   "disclaimer"
   "accessibility"])

(deftest all-static-pages-served-test
  (let [h (sut/handler)]
    (testing "Every index page serve 200"
      (doseq [path ["/fr/index.html" "/en/index.html" "/pl/index.html"]]
        (is (= 200 (:status (h (mock/request :get path)))) (str path " returns 200"))))
    (testing "Every article page serves 200 in every language"
      (doseq [lang language/languages
              slug article-slugs]
        (let [path (str "/" lang "/articles/" slug ".html")]
          (is (= 200 (:status (h (mock/request :get path)))) (str path " returns 200")))))
    (testing "Confirmation page is reachable in every language"
      (doseq [path ["/fr/articles/contact-validated.html"
                    "/en/articles/contact-validated.html"
                    "/pl/articles/contact-validated.html"]]
        (is (= 200 (:status (h (mock/request :get path)))))))
    (testing "Static 404 pages exist for every language"
      (doseq [path ["/fr/404.html" "/en/404.html" "/pl/404.html"]]
        (is (= 200 (:status (h (mock/request :get path)))))))))

(deftest routing-integration-test
  (let [h (sut/handler)]
    (testing "GET / 302s to /fr/index.html by default"
      (let [resp (h (mock/request :get "/"))]
        (is (= 302 (:status resp)))
        (is (= "/fr/index.html" (get-in resp [:headers "Location"])))))
    (testing "GET / honors lang=:en cookie"
      (let [resp (h (-> (mock/request :get "/")
                        (mock/header "cookie" "lang=:en")))]
        (is (= "/en/index.html" (get-in resp [:headers "Location"])))))
    (testing "GET / honors Accept-Language"
      (let [resp (h (-> (mock/request :get "/")
                        (mock/header "accept-language" "en-US,en;q=0.9")))]
        (is (= "/en/index.html" (get-in resp [:headers "Location"])))))
    (testing "Legacy /articles/<slug> 301s with the right .html suffix"
      (let [resp (h (mock/request :get "/articles/rivalis"))]
        (is (= 301 (:status resp)))
        (is (= "/fr/articles/rivalis.html" (get-in resp [:headers "Location"])))))
    (testing "Legacy /articles/<slug>.html doesn't double the suffix"
      (let [resp (h (mock/request :get "/articles/rivalis.html"))]
        (is (= "/fr/articles/rivalis.html" (get-in resp [:headers "Location"])))))
    (testing "Missing /fr/... returns a real 404 (no silent redirect)"
      (let [resp (h (mock/request :get "/fr/articles/missing.html"))]
        (is (= 404 (:status resp)))
        (is (str/includes? (body-string (:body resp)) "Page introuvable"))))
    (testing "Legacy article route only matches a single segment"
      (let [resp (h (mock/request :get "/articles/foo/bar"))]
        ;; nested path is not rewritten — falls through to default 404
        (is (= 404 (:status resp)))))
    (testing "GET /ping returns pong"
      (let [resp (h (assoc (mock/request :get "/ping")
                           :remote-addr
                           (str "10.5." (rand-int 250) "." (rand-int 250))))]
        (is (= 200 (:status resp)))
        (is (= "pong" (:body resp)))))))

(deftest cache-and-cors-test
  (let [h (sut/handler)]
    (testing
      "In :prod, an asset under its stable name revalidates; only fingerprinted names are immutable"
      (with-redefs [env/env :prod]
        (let [resp (h (mock/request :get "/css/custom.css"))]
          (is (= "no-cache" (get-in resp [:headers "Cache-Control"])))
          (is (= "*" (get-in resp [:headers "Access-Control-Allow-Origin"]))))))
    (testing "In :dev, static assets are no-cache (not fingerprinted)"
      (with-redefs [env/env :dev]
        (let [resp (h (mock/request :get "/css/custom.css"))]
          (is (= "no-cache" (get-in resp [:headers "Cache-Control"]))))))
    (testing "HTML gets a short Cache-Control"
      (let [resp (h (mock/request :get "/fr/index.html"))]
        (is (= "no-cache" (get-in resp [:headers "Cache-Control"])))))
    (testing "A page carries the settings of its scripts (socle:REQ-TST-006)"
      (let [body (slurp (:body (h (mock/request :get "/fr/articles/contacts.html"))))]
        (is (str/includes? body "<meta name=\"landing-settings\" content=\"contact-timeout-ms="))))
    (testing
      "Every file under a stable name is revalidated: the next page gets the new one (socle:REQ-DEP-001)"
      (doseq [uri ["/robots.txt" "/manifest.json" "/cv_caumond.pdf" "/sitemap.xml" "/favicon.ico"]]
        (let [resp (h (mock/request :get uri))]
          (is (= 200 (:status resp)) uri)
          (is (= "no-cache" (get-in resp [:headers "Cache-Control"])) uri))))))

(deftest seo-artifacts-test
  (let [h (sut/handler)]
    (testing "sitemap.xml references /fr/ and /en/ URLs with hreflang alternates"
      (let [body (body-string (:body (h (mock/request :get "/sitemap.xml"))))]
        (is (str/includes? body "https://hephaistox.fr/fr/index.html"))
        (is (str/includes? body "https://hephaistox.fr/en/index.html"))
        (is (str/includes? body "hreflang=\"fr\""))
        (is (str/includes? body "hreflang=\"en\""))
        (is (str/includes? body "hreflang=\"x-default\""))))
    (testing "robots.txt has the sitemap line and disallows API endpoints"
      (let [body (body-string (:body (h (mock/request :get "/robots.txt"))))]
        (is (str/includes? body "Sitemap:"))
        (is (str/includes? body "Disallow: /api"))))
    (testing "sitemap.xml declares the xhtml namespace used by hreflang alternates"
      (let [body (body-string (:body (h (mock/request :get "/sitemap.xml"))))]
        (is (str/includes? body "xmlns:xhtml=\"http://www.w3.org/1999/xhtml\""))
        (is (str/includes? body "<xhtml:link"))))
    (testing "Every public page has hreflang link tags"
      (doseq [path (concat ["/fr/index.html" "/en/index.html" "/pl/index.html"]
                           (for [lang language/languages
                                 slug article-slugs]
                             (str "/" lang "/articles/" slug ".html")))]
        (let [body (body-string (:body (h (mock/request :get path))))]
          (is (str/includes? body "hreflang=\"fr\"") (str path " has fr hreflang"))
          (is (str/includes? body "hreflang=\"en\"") (str path " has en hreflang"))
          (is (str/includes? body "hreflang=\"pl\"") (str path " has pl hreflang")))))))

(deftest no-cookie-leak-on-404-test
  (testing "Default handler must not overwrite the client's `lang` cookie"
    (let [h (sut/handler)
          resp (h (mock/request :get "/this-route-does-not-exist"))
          set-cookie (or (get-in resp [:headers "Set-Cookie"])
                         (get-in resp [:headers "set-cookie"]))]
      (is (or (nil? set-cookie) (not (re-find #"(?i)lang=" (str set-cookie))))
          "404 response must not include a Set-Cookie: lang=..."))))

(deftest contacts-page-wires-contact-form-js-test
  (testing "Contacts page loads the contact-form.js helper"
    (let [h (sut/handler)]
      (doseq [path ["/fr/articles/contacts.html"
                    "/en/articles/contacts.html"
                    "/pl/articles/contacts.html"]]
        (let [body (body-string (:body (h (mock/request :get path))))]
          (is (str/includes? body "/js/contact-form.js") (str path " references contact-form.js"))
          (is (str/includes? body "id=\"contact-form\"")
              (str path " has the form element the JS hooks into"))
          (is (str/includes? body "name=\"check_field\"")
              (str path " keeps the honeypot field the backend checks")))))))

(deftest content-type-test
  (let [h (sut/handler)]
    (testing "Static HTML carries text/html content type"
      (let [resp (h (mock/request :get "/fr/index.html"))]
        (is (re-find #"text/html" (get-in resp [:headers "Content-Type"])))))
    (testing "CSS carries text/css"
      (let [resp (h (mock/request :get "/css/custom.css"))]
        (is (re-find #"text/css" (get-in resp [:headers "Content-Type"])))))
    (testing "JS carries application/javascript or text/javascript"
      (let [resp (h (mock/request :get "/js/menu.js"))]
        (is (re-find #"(application|text)/javascript" (get-in resp [:headers "Content-Type"])))))))

(deftest lang-prefixed-unknown-path-test
  (let [h (sut/handler)]
    (testing "Unknown path under /en/ returns the English 404, not a redirect"
      (let [resp (h (mock/request :get "/en/not-existing-page"))
            body (body-string (:body resp))]
        (is (= 404 (:status resp)))
        (is (str/includes? body "Page not found"))))
    (testing "Unknown path under /fr/ returns the French 404"
      (let [resp (h (mock/request :get "/fr/not-existing-page"))
            body (body-string (:body resp))]
        (is (= 404 (:status resp)))
        (is (str/includes? body "Page introuvable"))))
    (testing "Path-derived language overrides a conflicting cookie"
      (let [resp (h (-> (mock/request :get "/en/not-existing-page")
                        (mock/header "cookie" "lang=fr")))
            body (body-string (:body resp))]
        (is (= 404 (:status resp)))
        (is (str/includes? body "Page not found")
            "URL path wins over cookie for language selection on 404")))))

(deftest default-handler-status-codes-test
  (let [h (sut/handler)]
    (testing "404 for unknown path returns 404 with the static page body"
      (let [resp (h (mock/request :get "/this-route-does-not-exist"))
            body (body-string (:body resp))]
        (is (= 404 (:status resp)))
        (is (str/includes? body "Page introuvable")
            "default language is fr and 404.html has 'Page introuvable'")))
    (testing "405 for wrong method returns 405 with a distinct body"
      (let [resp (h (mock/request :put "/ping"))
            body (body-string (:body resp))]
        (is (= 405 (:status resp)))
        (is (str/includes? body "Méthode") "fr default body mentions 'Méthode'")
        (is (re-find #"<form[^>]*class=\"preferences\"" body) "the display mode can be chosen")
        (is (str/includes?
             body
             (str "<span class=\"copyright-year\">" (landing.copyright/current-year) "</span>")))
        (is (not (str/includes? body "Page introuvable")) "405 must NOT show the 404 page body")))
    (testing "Language selection works for inline 405 too"
      (let [resp (h (-> (mock/request :put "/ping")
                        (mock/header "accept-language" "en-US,en;q=0.9")))
            body (body-string (:body resp))]
        (is (= 405 (:status resp)))
        (is (str/includes? body "Method not allowed"))))
    (testing "the mode chosen applies to it"
      (let [resp (h (-> (mock/request :put "/ping")
                        (mock/header "cookie" "theme=dark")))]
        (is (str/includes? (body-string (:body resp)) "<html lang=\"fr\" data-theme=\"dark\">"))
        (is (str/includes? (get-in resp [:headers "Vary"]) "Cookie"))))))

(deftest plain-http-writes-refused-test
  (let [h (sut/handler)]
    (testing "a write the proxy marks as plain HTTP is refused before reaching the route"
      (let [resp (h (-> (mock/request :post "/contact")
                        (mock/header "x-forwarded-proto" "http")))]
        (is (= 403 (:status resp)))))
    (testing "a read over plain HTTP is still served (the proxy redirects it)"
      (is (not= 403
                (:status (h (-> (assoc (mock/request :get "/ping")
                                       :remote-addr
                                       (str "10.5." (rand-int 250) "." (rand-int 250)))
                                (mock/header "x-forwarded-proto" "http")))))))
    (testing "a write over HTTPS goes through to the route"
      (is (not= 403
                (:status (h (-> (mock/request :post "/contact")
                                (mock/header "x-forwarded-proto" "https")))))))))

(deftest cross-site-writes-refused-test
  (let [h (sut/handler)
        post (fn [headers]
               (h (reduce-kv (fn [r k v] (mock/header r k v))
                             (-> (mock/request :post "/contact")
                                 (mock/header "host" "hephaistox.fr")
                                 ;; a fresh address each time: the contact form's limits are real here
                                 (assoc :remote-addr
                                        (str "10.7." (rand-int 250) "." (rand-int 250))))
                             headers)))]
    (testing "a write the browser marks as cross-site is refused"
      (is (= 403 (:status (post {"sec-fetch-site" "cross-site"})))))
    (testing "a write whose Origin is another site is refused"
      (is (= 403 (:status (post {"origin" "https://evil.example"}))))
      (is (= 403 (:status (post {"origin" "null"})))))
    (testing "a write from the site's own page goes through to the route"
      (is (not= 403
                (:status (post {"origin" "https://hephaistox.fr"
                                "sec-fetch-site" "same-origin"})))))
    (testing "a write without those headers (no browser page) goes through to the route"
      (is (not= 403 (:status (post {})))))
    (testing "a cross-site read is served"
      (is (not= 403
                (:status (h (-> (assoc (mock/request :get "/ping")
                                       :remote-addr
                                       (str "10.5." (rand-int 250) "." (rand-int 250)))
                                (mock/header "sec-fetch-site" "cross-site")))))))))

(deftest one-address-per-page-test
  (let [h (sut/handler)]
    (testing "every public page names its own URL as canonical and as og:url"
      (doseq [path (concat ["/fr/index.html" "/en/index.html" "/pl/index.html"]
                           (for [lang language/languages
                                 slug article-slugs
                                 :when (not= "contact-validated" slug)]
                             (str "/" lang "/articles/" slug ".html")))]
        (let [body (body-string (:body (h (mock/request :get path))))
              url (str "https://hephaistox.fr" path)]
          (is (str/includes? body (str "<link rel=\"canonical\" href=\"" url "\""))
              (str path " canonical"))
          (is (str/includes? body (str "og:url\" content=\"" url "\"")) (str path " og:url"))
          (is (not (re-find #"x-default\" href=\"https://hephaistox.fr/(articles/|index)" body))
              (str path " x-default points at a page that answers 200")))))
    (testing "a read with a trailing slash is redirected to the slash-less address"
      (let [resp (h (mock/request :get "/fr/index.html/?a=1"))]
        (is (= 301 (:status resp)))
        (is (= "/fr/index.html?a=1" (get-in resp [:headers "Location"])))))
    (testing "the Swagger UI directory keeps its slash"
      (is (not= 301 (:status (h (mock/request :get "/api/api-docs/"))))))))

(deftest redirects-stay-on-the-site-test
  ;; socle:REQ-SWB-011, socle:REQ-LAN-005
  (let [h (sut/handler)
        get-uri (fn [uri] (h (assoc (mock/request :get "/") :uri uri)))]
    (testing "a path a browser would read as another site is not redirected"
      (doseq [uri ["//example.org/" "///example.org/" "/fr//example.org/" "/\\example.org/"]]
        (let [resp (get-uri uri)]
          (is (= 404 (:status resp)) uri)
          (is (nil? (get-in resp [:headers "Location"])) uri))))
    (testing "an encoded sequence is not echoed into Location"
      (doseq [uri ["/fr/foo%0d%0aX-Inj:1/" "/%2f%2fexample.org/" "/fr/a%20b/"]]
        (let [resp (get-uri uri)]
          (is (= 404 (:status resp)) uri)
          (is (nil? (get-in resp [:headers "Location"])) uri))))
    (testing "a query string outside the closed list is not redirected"
      (let [resp (h (assoc (mock/request :get "/") :uri "/fr/index.html/" :query-string "a=<b>"))]
        (is (= 404 (:status resp)))
        (is (nil? (get-in resp [:headers "Location"])))))
    (testing "the bare address of a language leads to its home page"
      (doseq [[uri home] [["/fr/" "/fr/index.html"]
                          ["/en/" "/en/index.html"]
                          ["/fr" "/fr/index.html"]
                          ["/en" "/en/index.html"]
                          ["/pl/" "/pl/index.html"]
                          ["/pl" "/pl/index.html"]]]
        (let [resp (get-uri uri)]
          (is (= 301 (:status resp)) uri)
          (is (= home (get-in resp [:headers "Location"])) uri))))
    (testing "another name of the site redirects a path of the site only"
      (let [alias (fn [uri]
                    (h (-> (assoc (mock/request :get "/") :uri uri)
                           (mock/header "host" "www.hephaistox.fr"))))]
        (is (= "https://hephaistox.fr/fr/index.html"
               (get-in (alias "/fr/index.html") [:headers "Location"])))
        (is (= 404 (:status (alias "/fr/foo%0d%0aX-Inj:1"))))
        (is (nil? (get-in (alias "//example.org") [:headers "Location"])))))))

(deftest security-headers-on-every-response-test
  ;; socle:REQ-SWB-002
  (with-redefs [env/env :prod]
    (let [h (sut/handler)
          secured? (fn [resp]
                     (and (= "max-age=31536000"
                             (get-in resp [:headers "Strict-Transport-Security"]))
                          (= "nosniff" (get-in resp [:headers "X-Content-Type-Options"]))
                          (get-in resp [:headers "Content-Security-Policy"])))]
      (testing "the redirect of another name of the site"
        (doseq [host sut/alias-hosts]
          (let [resp (h (mock/header (mock/request :get "/fr/index.html") "host" host))]
            (is (= 301 (:status resp)) host)
            (is (secured? resp) host))))
      (testing "the redirect that drops a trailing slash"
        (is (secured? (h (mock/request :get "/fr/index.html/")))))
      (testing "a refusal"
        (is (secured? (h (mock/header (mock/request :post "/contact") "x-forwarded-proto" "http"))))
        (is (secured? (h (mock/header (mock/request :get "/ping")
                                      "x-big"
                                      (apply str (repeat (inc sut/max-headers-bytes) "a"))))))))))

(deftest app-icons-test
  ;; socle:REQ-LAN-010
  (let [h (sut/handler)
        png-size (fn [^bytes b]
                   (let [i #(bit-and (aget b %) 0xff)
                         n (fn [o] (reduce (fn [a k] (+ (* a 256) (i (+ o k)))) 0 (range 4)))]
                     [(n 16) (n 20)]))
        bytes-of (fn [uri]
                   (let [{:keys [status body]} (h (mock/request :get uri))]
                     (is (= 200 status) uri)
                     (with-open [in (io/input-stream body)
                                 out (java.io.ByteArrayOutputStream.)]
                       (io/copy in out)
                       (.toByteArray out))))]
    (testing "every page declares its icons"
      (doseq [path (concat ["/fr/index.html" "/en/index.html" "/pl/index.html"]
                           (for [lang language/languages
                                 slug article-slugs]
                             (str "/" lang "/articles/" slug ".html")))
              :let [body (body-string (:body (h (mock/request :get path))))]
              decl ["favicon-16x16.png\" rel=\"icon\" sizes=\"16x16\""
                    "favicon-32x32.png\" rel=\"icon\" sizes=\"32x32\""
                    "apple-touch-icon.png\" rel=\"apple-touch-icon\" sizes=\"180x180\""
                    "manifest.json\" rel=\"manifest\""]]
        (is (str/includes? body decl) (str path " " decl))))
    (testing "each icon is served at its size, the home screen ones opaque"
      (is (seq (bytes-of "/favicon.ico")))
      (doseq [[uri size opaque?] [["/favicon-16x16.png" [16 16] false]
                                  ["/favicon-32x32.png" [32 32] false]
                                  ["/apple-touch-icon.png" [180 180] true]
                                  ["/icon-192.png" [192 192] true]
                                  ["/icon-512.png" [512 512] true]]
              :let [b (bytes-of uri)]]
        (is (= size (png-size b)) uri)
        ;; PNG colour type 2: RGB, no alpha
        (when opaque? (is (= 2 (aget b 25)) (str uri " opaque")))))
    (testing "the manifest gives the 192 and 512 icons"
      (let [m (String. ^bytes (bytes-of "/manifest.json") "UTF-8")]
        (is (str/includes? m "\"/icon-192.png\", \"sizes\": \"192x192\""))
        (is (str/includes? m "\"/icon-512.png\", \"sizes\": \"512x512\""))))))

(deftest copyright-year-computed-at-delivery-test
  (let [h (sut/handler)]
    (with-redefs [landing.copyright/current-year (constantly 2031)]
      (testing "a page carries the current year, not the one written in the file"
        (let [resp (h (mock/request :get "/fr/articles/rivalis.html"))]
          (is (str/includes? (body-string (:body resp))
                             "<span class=\"copyright-year\">2031</span>"))
          (testing "and is not older than the start of that year, so last year's copy is not reused"
            (is (str/includes? (get-in resp [:headers "Last-Modified"]) "2030 23:00:00 GMT")))))
      (testing "a 404 page carries the current year too"
        (is (str/includes? (body-string (:body (h (mock/request :get "/fr/articles/missing.html"))))
                           "<span class=\"copyright-year\">2031</span>"))))))

(deftest the-style-sheet-checked-by-hand-is-told-test
  ;; socle:REQ-PRF-006, REQ-LND-033
  (let [h (sut/handler)]
    (doseq [lang language/languages]
      (is (str/includes?
           (body-string (:body (h (mock/request :get (str "/" lang "/articles/about-site.html")))))
           "W3.CSS")
          lang))))

(deftest legal-information-reachable-test
  (let [h (sut/handler)]
    (testing "the contact confirmation page links to the legal notice and the privacy policy"
      (doseq [lang language/languages]
        (let [body (body-string (:body (h (mock/request
                                           :get
                                           (str "/" lang "/articles/contact-validated.html")))))]
          (is (str/includes? body "articles/legal-notice.html") lang)
          (is (str/includes? body "articles/privacy.html") lang)
          (is (str/includes? body "copyright-year") lang))))))

(deftest privacy-policy-informs-without-asking-test
  (let [h (sut/handler)]
    (doseq [[lang words] {"fr" ["lang" "1 an" "CNIL" "portabilité" "Mise à jour le"]
                          "en" ["lang" "1 year" "CNIL" "portability" "Updated on"]
                          "pl" ["lang" "1 rok" "CNIL" "przenoszenie" "Zaktualizowano"]}
            :let [body (body-string
                        (:body (h (mock/request :get (str "/" lang "/articles/privacy.html")))))]]
      (testing lang
        (is (not (re-find #"(?i)acceptez expressément|expressly accept" body))
            "visiting the site is not taken as accepting the policy")
        (doseq [w words] (is (str/includes? body w) w))))))

(deftest only-published-files-served-test
  (let [h (sut/handler)]
    (is (= 200 (:status (h (mock/request :get "/css/custom.css")))) "a file of landing's public/")
    (is (= 404 (:status (h (mock/request :get "/fr/zz-not-a-page.html"))))
        "nothing outside the published files")
    (testing "a public/ file that only a dependency provides is not served"
      (let [dep-files (->> ["public/index.html" "public/css/style.css" "public/js/main.js"]
                           (filter #(and (io/resource %) (not (.exists (io/file "resources" %))))))]
        (doseq [f dep-files] (is (= 404 (:status (h (mock/request :get (subs f 6))))) f))))))

(deftest performance-page-reachable-from-every-page-test
  (let [h (sut/handler)]
    (doseq [lang language/languages
            page ["index.html" "articles/contacts.html" "articles/legal-notice.html" "404.html"]
            :let [body (body-string (:body (h (mock/request :get (str "/" lang "/" page)))))]]
      (is (re-find #"articles/about-site\.html\"\s*>(?:Performance|Wydajność)" body)
          (str lang "/" page)))))

(deftest api-docs-only-in-development-and-acceptance-test
  (is (sut/api-docs? :dev nil) "development")
  (is (sut/api-docs? :prod "true") "the la app sets LANDING_API_DOCS=true")
  (is (not (sut/api-docs? :prod nil)) "production: not delivered")
  (is (not (sut/api-docs? :prod "false"))))

(deftest oversized-headers-are-refused-test
  (let [h (sut/handler)]
    (is (= 431
           (:status (h (-> (assoc (mock/request :get "/ping")
                                  :remote-addr
                                  (str "10.5." (rand-int 250) "." (rand-int 250)))
                           (mock/header "x-big" (apply str (repeat (* 17 1024) "a"))))))))
    (is (= 200
           (:status (h (-> (assoc (mock/request :get "/ping")
                                  :remote-addr
                                  (str "10.5." (rand-int 250) "." (rand-int 250)))
                           (mock/header "x-small" (apply str (repeat 1024 "a"))))))))))

(deftest alias-hosts-redirect-to-the-canonical-one-test
  (let [h (sut/wrap-canonical-host (constantly {:status 200
                                                :body "page"}))]
    (doseq [host sut/alias-hosts]
      (let [r (h (-> (mock/request :get "/fr/index.html?x=1")
                     (mock/header "host" (str host ":443"))))]
        (is (= 301 (:status r)) host)
        (is (= "https://hephaistox.fr/fr/index.html?x=1" (get-in r [:headers "Location"])) host)))
    (testing "the canonical host, the la app and development are served"
      (doseq [host ["hephaistox.fr" "landing-la.example" "localhost:8080"]]
        (is (= 200 (:status (h (mock/header (mock/request :get "/") "host" host)))) host)))
    (testing "a write is served where it arrived: a redirect would lose its body"
      (is (= 200
             (:status (h (mock/header (mock/request :post "/contact") "host" "hephaistox.com"))))))
    (testing "the canonical host must be the one the pages name"
      (is (str/includes? (slurp (io/file "resources/public/fr/index.html"))
                         (str "https://" sut/canonical-host "/"))))))

(deftest a-request-is-interrupted-past-its-maximum-test
  ;; socle:REQ-SEC-008, REQ-LND-007
  (testing "a handler that lasts is interrupted, and the client told when to come back"
    (let [interrupted (promise)
          h (sut/wrap-request-timeout
             (fn [_]
               (try (Thread/sleep 5000)
                    {:status 200}
                    (catch InterruptedException _ (deliver interrupted true) {:status 200})))
             50)
          t0 (System/currentTimeMillis)
          resp (h (mock/request :get "/ping"))]
      (is (= 503 (:status resp)))
      (is (get-in resp [:headers "Retry-After"]))
      (is (< (- (System/currentTimeMillis) t0) 1000))
      (is (deref interrupted 1000 false) "the work itself is stopped")))
  (testing "a handler in time is served as it answered, its exception thrown as it was"
    (is (= {:status 204} ((sut/wrap-request-timeout (constantly {:status 204}) 1000) {})))
    (is (thrown-with-msg?
         IllegalStateException
         #"boom"
         ((sut/wrap-request-timeout (fn [_] (throw (IllegalStateException. "boom"))) 1000) {}))))
  (testing "the maximum ends before the contact page gives up waiting"
    (is (< (sut/request-timeout-ms) 8000))))

(deftest head-of-the-redirects-test
  (let [h (sut/handler)]
    (doseq [uri ["/" "/index.html" "/fr" "/en"]]
      (let [resp (h (assoc (mock/request :head uri) :remote-addr "10.6.0.1"))]
        (is (#{301 302} (:status resp)) uri)
        (is (get-in resp [:headers "Location"]) uri)))))

(deftest what-runs-here-test
  ;; socle:REQ-CHD-007, socle:REQ-CHD-013
  (let [resp ((sut/handler) (assoc (mock/request :get "/version") :remote-addr "10.6.0.2"))]
    (is (= 200 (:status resp)))
    (is
     (re-matches
      #"\{\"commit\":\"[0-9a-z]*\",\"api-docs\":(true|false),\"clock\":\"system\",\"limits\":\"(set|default)\",\"alert-thresholds\":\"(set|default)\"\}"
      (:body resp)))
    (is (= "no-store" (get-in resp [:headers "Cache-Control"]))))
  (testing
    "whether the production limits are set at the host, never their values (socle:REQ-SEC-021)"
    (with-redefs [landing.config/limits-overrides (constantly {:contact {:max 3}})]
      (let [body (:body ((sut/handler)
                         (assoc (mock/request :get "/version") :remote-addr "10.6.0.3")))]
        (is (str/includes? body "\"limits\":\"set\""))
        (is (not (str/includes? body ":max")))))))

(deftest only-the-sites-own-name-is-indexed-test
  ;; REQ-LND-036
  (let [app (sut/handler)
        robots (fn [host uri]
                 (get-in (app (-> (mock/request :get uri)
                                  (assoc :remote-addr "10.9.36.1")
                                  (assoc-in [:headers "host"] host)))
                         [:headers "X-Robots-Tag"]))]
    (testing "production stays in the search engines"
      (doseq [host ["hephaistox.fr" "HEPHAISTOX.fr:443"]
              uri ["/fr/index.html" "/fr/nope"]]
        (is (nil? (robots host uri)) (str host uri))))
    (testing "its other names redirect to it"
      (doseq [host sut/alias-hosts] (is (nil? (robots host "/fr/index.html")) host)))
    (testing "la and the addresses of the host stay out, whatever the answer"
      (doseq [host ["la.hephaistox.fr" "app-xxxxxxxx.cleverapps.io" "localhost:8080"]
              uri ["/fr/index.html" "/sitemap.xml" "/fr/nope" "/ping"]]
        (is (= "noindex" (robots host uri)) (str host uri))))))

(deftest a-pdf-names-its-one-address-test
  ;; REQ-LND-037
  (let [app (sut/handler)
        headers (fn [uri]
                  (:headers (app (-> (mock/request :get uri)
                                     (assoc :remote-addr "10.9.37.1")
                                     (assoc-in [:headers "host"] "hephaistox.fr")))))
        pdfs (->> (java.io.File. "resources/public")
                  .list
                  (filter #(re-find #"\.pdf$" %)))]
    (is (contains? (set pdfs) "cv_caumond.pdf"))
    (doseq [pdf pdfs
            :let [h (headers (str "/" pdf))]]
      (is (= (str "<https://hephaistox.fr/" pdf ">; rel=\"canonical\"") (get h "Link")))
      (is (nil? (get h "X-Robots-Tag")) "it stays in the search engines"))
    (testing "neither a file that is not there, nor a page, which names its address itself"
      (doseq [uri ["/nope.pdf" "/fr/index.html"]] (is (nil? (get (headers uri) "Link")) uri)))))
