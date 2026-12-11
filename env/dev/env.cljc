(ns env "Environment development")

(def env :dev)

(def cors-parameters
  [:access-control-allow-origin
   [#".*hephaistox.com$" #".*hephaistox.fr$" #".*hephaistox.pl$" #".*cleverapps.io$" #".*192.168.*"]
   :access-control-allow-methods
   [:get :put :post :delete]
   :access-control-allow-credentials
   "true"])

(def env-dep-middlewares
  "Middlewares added in development only: none, the code is reloaded from the REPL."
  [])
