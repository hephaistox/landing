(ns landing.structured-data-test
  "The structured data (JSON-LD) that tells search engines who Hephaistox is (#202)."
  (:require
   [clojure.set      :as set]
   [clojure.string   :as str]
   [clojure.test     :refer [deftest is testing]]
   [jsonista.core    :as json]
   [landing.language :as language]))

(defn- blocks
  [page]
  (->> (slurp (str "resources/public/" page))
       (re-seq #"(?s)<script type=\"application/ld\+json\">(.*?)</script>")
       (map (comp json/read-value second))))

(defn- nodes [page] (mapcat #(get % "@graph" [%]) (blocks page)))

(defn- of-type [page t] (filter #(= t (get % "@type")) (nodes page)))

(defn- footer-links
  [lang]
  (set (map second
            (re-seq #"href=\"(https://[^\"]+)\""
                    (slurp (str "tools/fragments/footer." lang ".html"))))))

(deftest home-declares-the-organization-test
  (doseq [lang language/languages
          :let [page (str lang "/index.html")
                [org] (of-type page "Organization")
                [site] (of-type page "WebSite")]]
    (testing page
      (is (every? #(= "https://schema.org" (get % "@context")) (blocks page)))
      (is (= "Hephaistox" (get org "name")))
      (is (= "https://hephaistox.fr/" (get org "url") (get site "url")))
      (is (= language/languages (get site "inLanguage")))
      (is (= "Hephaistox" (get site "name")) "the site's name, as search results show it")
      (is (= (get org "@id") (get-in site ["publisher" "@id"])))
      (is (seq (get org "sameAs")))
      (is (set/subset? (set (get org "sameAs")) (footer-links lang))
          "each profile the data names is also a link of the footer: both ways"))))

(deftest who-are-we-declares-the-people-test
  (doseq [lang language/languages
          :let [page (str lang "/articles/who-are-we.html")
                people (of-type page "Person")]]
    (testing page
      (is (= #{"Anthony Caumond" "Mati Mazurczak"} (set (map #(get % "name") people))))
      (is (every? #(= "https://hephaistox.fr/#organization" (get-in % ["worksFor" "@id"])) people))
      (let [html (slurp (str "resources/public/" page))]
        (is (every? #(every? (fn [url] (str/includes? html (str "href=\"" url "\"")))
                             (get % "sameAs"))
                    people)
            "each profile the data names is also a link of the page")))))
