(ns fix.boom)
(def partial-def :defined-before-failure)
(when-not @@(resolve 'user/allow) (throw (ex-info "boom at load" {})))
(def ready :yes)
