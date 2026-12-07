(ns landing.endpoints.stats
  "The JavaScript errors the visitors' browsers report (REQ-JRW-004), and the reserved view of the counts
  (REQ-JRN-012).

  The view asks for a password, the browser's own prompt (HTTP Basic): a password manager remembers it, and
  there is nothing else to sign in to. The password is `LANDING_STATS_PASSWORD`, set on the host; the name
  typed with it does not matter. Without it, the view does not exist (404). A wrong password is a security
  event, and the rate limits bound the attempts."
  (:require
   [clojure.string    :as str]
   [jsonista.core     :as json]
   [landing.config    :as config]
   [landing.js-errors :as js-errors]
   [landing.security  :as security]
   [landing.stats     :as stats])
  (:import (java.nio.charset StandardCharsets)
           (java.security MessageDigest)
           (java.util Base64)))

;; ********************************************************************************
;; JavaScript errors
;; ********************************************************************************

(def max-report-chars 2048)

(defn error-name
  "The counter of a reported error: its page, as counted, and its message, on one line, cut short."
  [{:strs [page message]}]
  (let [page (stats/counted-name (when (string? page) page))
        message (-> (str message)
                    (str/replace #"[\r\n\t]+" " ")
                    str/trim)]
    (str page " — " (subs message 0 (min 150 (count message))))))

(defn js-error-handler
  [req]
  (let [body (some-> (:body req)
                     slurp)
        report (when (and body (<= (count body) max-report-chars))
                 (try (json/read-value body) (catch Exception _ nil)))]
    (if (map? report)
      (let [error (error-name report)]
        (stats/add! "js-error" error)
        (js-errors/reported! req error)
        {:status 204
         :headers {}})
      {:status 400
       :headers {}})))

(defn js-error-route
  [prefix]
  [prefix {:post {:handler js-error-handler
                  :no-doc true}}])

;; ********************************************************************************
;; Reserved view
;; ********************************************************************************

(defn- password [] (config/env-string "LANDING_STATS_PASSWORD" nil))

(defn authorized?
  "Whether the request's Basic credentials carry `expected`, compared in constant time."
  [req expected]
  (let [given (some->> (get-in req [:headers "authorization"])
                       (re-find #"^Basic\s+(\S+)$")
                       second
                       (#(try (String. (.decode (Base64/getDecoder) ^String %)
                                       StandardCharsets/UTF_8)
                              (catch Exception _ nil))))
        given-password (some-> given
                               (str/replace #"^[^:]*:" ""))]
    (boolean (and given-password
                  (MessageDigest/isEqual (.getBytes ^String given-password StandardCharsets/UTF_8)
                                         (.getBytes ^String expected StandardCharsets/UTF_8))))))

(defn- esc
  [s]
  (-> (str s)
      (str/replace "&" "&amp;")
      (str/replace "<" "&lt;")
      (str/replace ">" "&gt;")
      (str/replace "\"" "&quot;")))

(defn totals
  "`{name count}` of `kind` over `counts`, all days together, largest first."
  [counts kind]
  (->> counts
       (filter (fn [[[_ k _] _]] (= k kind)))
       (reduce (fn [m [[_ _ n] v]] (update m n (fnil + 0) v)) {})
       (sort-by (comp - val))))

(defn- table
  [title head rows]
  (str "<h2>" (esc title)
       "</h2>" (if (empty? rows)
                 "<p>Rien encore.</p>"
                 (str "<table><thead><tr>"
                      (str/join (map #(str "<th scope=\"col\">" (esc %) "</th>") head))
                      "</tr></thead><tbody>"
                      (str/join (map (fn [row]
                                       (str "<tr>"
                                            (str/join (map #(str "<td>" (esc %) "</td>") row))
                                            "</tr>"))
                                     rows))
                      "</tbody></table>"))))

(defn page
  "The view of `counts` over `days` days."
  [counts days]
  (let [reqs (into {} (totals counts "req"))
        ms (into {} (totals counts "ms"))
        by-day (->> counts
                    (filter (fn [[[_ k _] _]] (= k "view")))
                    (reduce (fn [m [[d _ _] v]] (update m d (fnil + 0) v)) {})
                    (sort-by key #(compare %2 %1)))]
    (str
     "<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"utf-8\">"
     "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
     "<meta name=\"robots\" content=\"noindex\"><title>Fréquentation</title></head><body>"
     "<h1>Fréquentation des "
     days
     " derniers jours</h1>"
     "<p>Comptes anonymes, en heure UTC, mis à jour chaque minute. <a href=\"?days=1\">1 jour</a> · "
     "<a href=\"?days=7\">7 jours</a> · <a href=\"?days=30\">30 jours</a> · <a href=\"?days=365\">1 an</a></p>"
     (table "Pages consultées par jour" ["Jour" "Consultations"] by-day)
     (table "Pages consultées" ["Page" "Consultations"] (take 50 (totals counts "view")))
     (table "Sites d'origine" ["Domaine" "Consultations"] (take 50 (totals counts "referrer")))
     (table "Robots" ["Page ou point d'entrée" "Requêtes"] (take 50 (totals counts "bot")))
     (table "Vigie (surveillance de l'exploitant)"
            ["Page ou point d'entrée" "Requêtes"]
            (take 50 (totals counts "vigie")))
     (table "Temps de réponse"
            ["Page ou point d'entrée" "Requêtes" "Temps moyen (ms)"]
            (for [[n c] (take 50 (sort-by (comp - val) reqs))] [n c (quot (get ms n 0) (max 1 c))]))
     (table "Codes de réponse"
            ["Page ou point d'entrée, code" "Réponses"]
            (take 80 (totals counts "status")))
     (table "Erreurs JavaScript" ["Page — message" "Fois"] (take 50 (totals counts "js-error")))
     "</body></html>")))

(defn counts-json
  "The counts as JSON, for a program (the vigie): one entry per day, kind and name."
  [counts days]
  (json/write-value-as-string {"days" days
                               "counts" (vec (for [[[d k n] c] (sort counts)]
                                               {"day" d
                                                "kind" k
                                                "name" n
                                                "count" c}))}))

(defn stats-handler
  [req]
  (let [expected (password)]
    (cond
      (str/blank? expected) {:status 404
                             :headers {"Content-Type" "text/plain; charset=utf-8"}
                             :body "Not found"}
      (not (authorized? req expected))
      (do (when (get-in req [:headers "authorization"]) (security/event! :stats-auth req))
          {:status 401
           :headers {"WWW-Authenticate" "Basic realm=\"Hephaistox\", charset=\"UTF-8\""
                     "Content-Type" "text/plain; charset=utf-8"
                     "Cache-Control" "no-store"}
           :body "Authentication required"})
      :else (let [days (-> (or (some->> (:query-string req)
                                        (re-find #"(?:^|&)days=(\d{1,3})(?:&|$)")
                                        second
                                        parse-long)
                               30)
                           (max 1)
                           (min 366))]
              (if (re-find #"(?:^|&)format=json(?:&|$)" (str (:query-string req)))
                {:status 200
                 :headers {"Content-Type" "application/json; charset=utf-8"
                           "Cache-Control" "no-store"
                           "X-Robots-Tag" "noindex"}
                 :body (counts-json (stats/all-counts days) days)}
                {:status 200
                 :headers {"Content-Type" "text/html; charset=utf-8"
                           "Cache-Control" "no-store"
                           "X-Robots-Tag" "noindex"}
                 :body (page (stats/all-counts days) days)})))))

(defn stats-route
  [prefix]
  [prefix {:get {:handler stats-handler
                 :no-doc true}}])
