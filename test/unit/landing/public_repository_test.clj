(ns landing.public-repository-test
  "The repository is public, and so is its whole history: neither names a resource of the site at its host
  (socle:REQ-SEC-021). The history was rewritten once to remove them (#316): run before every push, this keeps
  one from coming back."
  (:require
   [clojure.java.io :as io]
   [clojure.string  :as str]
   [clojure.test    :refer [deftest is testing]])
  (:import (java.lang ProcessBuilder$Redirect)))

(def host-identifier
  "What Clever Cloud names an application, an add-on, an organisation or a user with, the address of an application
  and of a database."
  #"(?i)\b(?:app|addon|orga|user|mysql|postgresql|redis|cellar|bucket)[-_][0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}|\b[a-z0-9]{15,}-(?:mysql|postgresql|redis)\.services\.clever-cloud\.com")

(defn- git-lines
  "Calls `f` with the lines git prints for `args`; fails when git does."
  [f & args]
  (let [process (-> (ProcessBuilder. ^java.util.List (into ["git"] args))
                    (.redirectError ProcessBuilder$Redirect/INHERIT)
                    .start)
        result (with-open [r (io/reader (.getInputStream process))] (f (line-seq r)))]
    (is (zero? (.waitFor process)) (str "git " (str/join " " args)))
    result))

(defn- places
  "Where `lines`, of `git log -p` or `git diff`, name a resource of the host: the commit and the file, never the
  identifier."
  [lines]
  (:found (reduce (fn [{:keys [commit file]
                        :as state}
                       line]
                    (cond
                      (str/starts-with? line "commit ")
                      (assoc state :commit (subs line 7) :file "its message")
                      (str/starts-with? line "diff --git ")
                      (assoc state :file (last (str/split line #" b/")))
                      (re-find host-identifier line) (update state :found conj [commit file])
                      :else state))
                  {:commit "not committed"
                   :found #{}}
                  lines)))

(deftest a-host-identifier-is-recognized-test
  (let [id (random-uuid)]
    (doseq [text [(str "https://app-" id ".cleverapps.io/version")
                  (str "app_" id)
                  (str "\"addon_" id "\"")
                  (str "orga_" id)
                  (str "b"
                       (subs (str/replace (str id) "-" "") 0 19)
                       "-mysql.services.clever-cloud.com")]]
      (is (= #{["c1" "a.md"]} (places ["commit c1" "diff --git a/a.md b/a.md" (str "+" text)]))
          text)
      (is (= #{["c1" "its message"]} (places ["commit c1" (str "    " text)])) text)))
  (doseq [text [(str "new Xk(\"" (random-uuid) "\")")
                "app-xxxxxxxx.cleverapps.io"
                "(str id \"-mysql.services.clever-cloud.com\")"]]
    (is (empty? (places ["commit c1" "diff --git a/a.md b/a.md" (str "+" text)])) text)))

(deftest no-host-identifier-in-the-repository-nor-its-history-test
  (testing "the commits up to this one, their messages included"
    (is (empty? (git-lines places "log" "-p" "--no-color" "--no-ext-diff" "HEAD"))
        "a commit names a resource of the host: remove it from that commit before any push"))
  (testing "the changes not committed yet"
    (is (empty? (git-lines places "diff" "--no-color" "--no-ext-diff" "HEAD")))))
