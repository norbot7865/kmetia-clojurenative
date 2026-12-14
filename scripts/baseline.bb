(require '[clojure.test :as test]
         '[kmet.srce.test-kernel]
         '[kmet.sklop.test-core])

(let [results (mapv test/run-tests '[kmet.srce.test-kernel kmet.sklop.test-core])]
  (when-not (every? #(and (pos? (:test %)) (test/successful? %)) results)
    (System/exit 1)))
