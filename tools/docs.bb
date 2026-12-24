(ns docs
  "Writes in target/site the documentation of the commit checked out: the code read by codox, with a link to each source
  on that commit, and the Specy models of `specs/` as pages (socle:REQ-LIV-005, socle:REQ-LIV-006). A model that can't
  be converted stops it before anything is written (socle:REQ-LIV-008). `specy` must be installed."
  (:require
   [auto-build.os.cmd     :as build-cmd]
   [auto-build.tasks.docs :as build-docs]
   [babashka.fs           :as fs]
   [babashka.process      :as p]
   [clojure.string        :as str]))

(def site-dir "Ignored by git." "target/site")

(defn write-docs
  "Returns an exit code."
  [{:keys [title normalln errorln uri-str]
    :as printers}]
  (title "Documentation")
  (let [{:keys [status specy-pages]
         :as res}
        (build-docs/specy-pages {:status :success}
                                printers
                                "."
                                (str (fs/create-temp-dir {:prefix "docs"})))]
    (cond
      (not= :success status) (build-cmd/status-to-exit-code res printers "Documentation")
      (empty? specy-pages) (do (errorln "No Specy model in" (uri-str build-docs/specy-dir)) 1)
      :else (let [sha (str/trim (:out (p/shell {:out :string} "git rev-parse HEAD")))]
              (fs/delete-tree site-dir)
              (let [{:keys [exit out]} (p/shell {:continue true
                                                 :out :string
                                                 :err :out}
                                                "clojure" "-X:env-prod:codox"
                                                ":version" (pr-str sha)
                                                ":output-path" (pr-str site-dir)
                                                ":doc-files" (pr-str (vec specy-pages)))
                    ;; codox leaves out a namespace it can't load, and says nothing in its exit code
                    left-out (re-seq #"Could not generate .*" out)]
                (cond
                  (pos? exit) (do (println out) exit)
                  (seq left-out) (do (println out) (run! errorln left-out) 1)
                  :else (do (normalln "Written in" (uri-str site-dir)) 0)))))))

write-docs
