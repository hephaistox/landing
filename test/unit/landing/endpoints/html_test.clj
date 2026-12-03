(ns landing.endpoints.html-test
  (:require
   [clojure.test           :refer [deftest is]]
   [landing.endpoints.html :as sut]
   [reitit.ring            :as rring]))

;; ********************************************************************************
;; A handler stub

(defn- test-handler
  [_http-request]
  {:status 200
   :headers {"content-type" "text-html"
             "Access-Control-Allow-Origin" "*"}
   :body "<html><body>[:p test]</body></html>"})

(deftest test-handler-test
  (is (= {:status 200
          :headers {"content-type" "text-html"
                    "Access-Control-Allow-Origin" "*"}
          :body "<html><body>[:p test]</body></html>"}
         (test-handler {}))))

;; ********************************************************************************
;; Ring handler

(def router
  (rring/ring-handler (rring/router ["/" test-handler] {:data {:middleware sut/html-middlewares}})))

(deftest router-test
  (is (nil? (-> (router {:request-method :get
                         :uri "/"})
                :headers
                (get "Set-Cookie")))
      "No cookie is set without the visitor choosing a language")
  (is (= "DENY"
         (-> (router {:request-method :get
                      :uri "/"})
             :headers
             (get "X-Frame-Options")))
      "Is deny options added to the header? wrapper wrap-frame-options"))


