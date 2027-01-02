(ns landing.endpoints.default-handler
  "Handler when route is not found, page not acceptable, or method disallowed,
  plus the exception responder used by `wrap-exception-handling`.

  - 404 and 500 use language-resolved static pages cached in memory via
    `landing.endpoints.cached-response`.
  - 405 (method not allowed) and 406 (not acceptable) are operational
    states usually seen by tooling/clients, not humans: their page is
    the 404 one with its message replaced (`message-page`)."
  (:require
   [auto-core.log                     :as core-log]
   [auto-core.web.middleware          :refer [exception-trace]]
   [clojure.java.io                   :as io]
   [clojure.string                    :as str]
   [landing.copyright                 :as copyright]
   [landing.endpoints.cached-response :as cr]
   [landing.language                  :as lang]
   [landing.page-settings             :as page-settings]
   [landing.preferences               :as preferences]
   [reitit.ring                       :as rring]))

;; ---------------------------------------------------------------------------
;; Static error pages (404 / 500)
;; ---------------------------------------------------------------------------

(defn- build-error-response
  "Construct a *prepared* error response for the given status and language, its copyright mention
  set to `year`, the settings of its scripts and the lists of its header, in the display `mode`, written in."
  [status lang filename fallback-html year mode]
  (cr/prepare {:status status
               :headers {"Content-Type" "text/html; charset=utf-8"
                         "Vary" "Accept-Language, Cookie"}
               :body (or (some-> (io/resource (str "public/" lang "/" filename))
                                 slurp
                                 page-settings/stamp
                                 (copyright/stamp year)
                                 (preferences/stamp nil lang mode))
                         fallback-html)}))

(def ^:private prepared-error-page
  "[status lang filename fallback year mode] → prepared response."
  (cr/cache-fn build-error-response
               (fn [status lang filename _ year mode] [status lang filename year mode])))

(defn- static-error-response
  [req status lang filename fallback-html]
  (-> (prepared-error-page status
                           lang
                           filename
                           fallback-html
                           (copyright/current-year)
                           (preferences/mode req))
      (cr/serve req)))

(defn not-found-for-lang
  "Public 404 response that ignores cookie/Accept-Language and forces the
  given language. Useful when the URL path itself signals language intent
  (e.g. an unknown resource under `/en/...`)."
  [req lang]
  (static-error-response req
                         404 lang
                         "404.html" "<!doctype html><title>404</title><h1>Not found</h1>"))

(defn not-found
  "The page « not found » of the site, in the visitor's language: what an address the site does not serve
  gets, an entry point refusing to say it exists included (the reserved view, the vigie's heartbeat)."
  [req]
  (not-found-for-lang req (lang/pick-lang req)))

(defn wants-page?
  "Whether the request comes from a browser showing the answer as a page — a link, a form posted without
  JavaScript — and not from a script, which reads the answer itself."
  [req]
  (str/includes? (str (get-in req [:headers "accept"])) "text/html"))

(defn error-page
  "The page « unexpected error » of the site, in the visitor's language, with `status`: 500, or 503 when the
  request took too long. It says nothing of the error (socle:REQ-LAN-007)."
  [req status]
  (static-error-response req
                         status
                         (lang/pick-lang req)
                         "500.html"
                         "<!doctype html><title>500</title><h1>Unexpected error</h1>"))

(defn exception-response
  "Log the exception server-side and return the page of an unexpected error with a 500 status. Never echoes
  exception details to the client."
  [req e]
  (core-log/error (str "Unhandled exception while serving request: " (exception-trace e)))
  (error-page req 500))

;; ---------------------------------------------------------------------------
;; Pages of a message written here (405 / 406, a form refused)
;; ---------------------------------------------------------------------------

(defn message-page
  "A page of the site in `page-lang` that says `title` and holds `content`, HTML already escaped: the page « not
  found » with its title and its main content replaced, so that it has the header, the choice of the display mode
  (socle:REQ-AFF-001) and the copyright mention (socle:REQ-LEG-008) of every page. A choice of the mode leads back to
  `path`, to the home page without one."
  [page-lang title content path year mode]
  (let [main (str "<div class=\"w3-row-padding w3-auto\">" content "</div>")
        put (fn [html re text]
              (str/replace-first html re (fn [[_ open close]] (str open text close))))]
    (-> (slurp (io/resource (str "public/" page-lang "/404.html")))
        (put #"(<title>)[^<]*(</title>)" (str title " — Hephaistox"))
        (put #"(<meta name=\"description\" content=\")[^\"]*(\")" title)
        (put #"(?s)(<main[^>]*>).*(</main>)" main)
        page-settings/stamp
        (copyright/stamp year)
        (preferences/stamp path page-lang mode))))

(def ^:private inline-messages
  {405 {"fr" {:title "Méthode non autorisée"
              :detail "Cette ressource n'accepte pas cette méthode HTTP."}
        "en" {:title "Method not allowed"
              :detail "This resource does not accept that HTTP method."}
        "pl" {:title "Niedozwolona metoda"
              :detail "Ten zasób nie przyjmuje tej metody HTTP."}}
   406 {"fr" {:title "Format non acceptable"
              :detail "Aucune représentation ne correspond aux préférences envoyées."}
        "en" {:title "Not acceptable"
              :detail "No representation matched the preferences you sent."}
        "pl" {:title "Nieakceptowalny format"
              :detail "Żadna reprezentacja nie odpowiada przesłanym preferencjom."}}})

(defn- build-inline-response
  [status page-lang year mode]
  (let [{:keys [title detail]} (get-in inline-messages [status page-lang])
        title (str status " — " title)]
    (cr/prepare
     {:status status
      :headers {"Content-Type" "text/html; charset=utf-8"
                "Vary" "Accept-Language, Cookie"}
      :body
      (message-page page-lang title (str "<h1>" title "</h1><p>" detail "</p>") nil year mode)})))

(def ^:private prepared-inline-page
  "[status lang year mode] → prepared response."
  (cr/cache-fn build-inline-response))

(defn- inline-error-response
  [req status]
  (-> (prepared-inline-page status
                            (lang/pick-lang req)
                            (copyright/current-year)
                            (preferences/mode req))
      (cr/serve req)))

(defn- method-not-allowed-response [req] (inline-error-response req 405))
(defn- not-acceptable-response [req] (inline-error-response req 406))

;; ---------------------------------------------------------------------------
;; Default handler
;; ---------------------------------------------------------------------------

(def default-handler
  (rring/create-default-handler {:not-found not-found
                                 :not-acceptable not-acceptable-response
                                 :method-not-allowed method-not-allowed-response}))
