(ns landing.endpoints.html
  "Helpers for html endpoint"
  (:require
   [auto-web.middleware               :refer [wrap-exception-handling]]
   [env                               :refer [env-dep-middlewares]]
   [landing.endpoints.default-handler :refer [exception-response]]
   [ring.middleware.cookies           :as ring-cookies]
   [ring.middleware.gzip              :as ring-gzip]
   [ring.middleware.x-headers         :refer [wrap-frame-options]]))

(def html-middlewares
  "Middlewares to display an html endpoint.
  The frames can't inject, files are zipped if big enough. No cookie is set: the language cookie is
  the visitor's own choice, written by `js/lang.js` only when it differs from the default.

  If in dev environment, reload is added.
  Exceptions are caught and `exception-response` is displayed instead."
  [ring-cookies/wrap-cookies
   [wrap-frame-options :deny]
   ring-gzip/wrap-gzip
   env-dep-middlewares
   [wrap-exception-handling exception-response]])


