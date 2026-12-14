(ns kmetia.smoke)

(defn -main [& _]
  (let [host #?(:jank :native :default :other)]
    (assert (= :native host))
    (println "ClojureNative smoke passed:" host)))
