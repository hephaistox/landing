(ns landing.minify-test
  "The style sheets and scripts of the site, reduced by the build (tools/minify.clj, tested in auto-core, socle:REQ-SOB-004)."
  (:require
   [clojure.java.io :as io]
   [clojure.string  :as str]
   [clojure.test    :refer [deftest is testing]]))

(load-file "tools/minify.clj")

(def ^:private css (resolve 'tools.minify/css))
(def ^:private js (resolve 'tools.minify/js))

(deftest no-script-is-delivered-with-a-comment-test
  ;; REQ-LND-032: `js` takes out the lines of comment only, so a script of the site holds no other
  (doseq [^java.io.File f (file-seq (io/file "resources/public/js"))
          :when (str/ends-with? (.getName f) ".js")]
    (is (empty? (re-seq #"/\*(?!!)|(?m)(?:^|\s)//.*$" (js (slurp f)))) (str f))))

(deftest every-file-of-the-site-is-reduced-without-losing-a-rule-test
  (let [files (fn [dir re]
                (filter #(re-find re (.getName ^java.io.File %)) (file-seq (io/file dir))))
        braces (fn [text] (frequencies (filter #{\{ \}} (str/replace text #"(?s)/\*.*?\*/" ""))))]
    (doseq [f (concat (files "resources/public/css" #"\.css$")
                      (files "resources/public/fontawesome/css" #"\.css$"))
            :let [text (slurp f)]]
      (testing (str f)
        (is (= (braces text) (braces (css text))))
        (is (= (css text) (css (css text))) "reducing it again changes nothing")))
    (doseq [f (files "resources/public/js" #"\.js$")]
      (testing (str f) (is (= (js (slurp f)) (js (js (slurp f)))))))))
