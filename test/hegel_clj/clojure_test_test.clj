(ns hegel-clj.clojure-test-test
  (:require [clojure [pprint :refer [pprint]]
                     [test :refer :all]]
            [clojure.tools.logging :refer [info warn]]
            [hegel-clj [generator :as g]
                       [clojure-test :refer [with]]
                       [core :as h]])
  (:import (java.io StringWriter)))

; This namespace is a little weird. We're going to use clojure.test to test
; clojure.test, so we actually use (test-ns-hook) as our test entrypoint, and
; then invoke clojure.test *again* from there to run specific test cases and
; assert they print the right things.
;
; We name our sub-level tests `foo-test-`, and the wrapper test `foo-test`.

(defmacro capture
  "Evaluates body, presumably running clojure.test assertions. Captures stdout,
  stderr, and clojure.test reports to strings and a vector, respectively.
  Returns a map of :out, :err, :reports."
  [& body]
  `(let [out# (StringWriter.)
         err# (StringWriter.)
         reports# (atom [])
         report# (fn ~'report [event#]
                   (case (:type event#)
                     :begin-test-var nil
                     :end-test-var   nil
                     (swap! reports# conj event#)))]
     (binding [*out*               out#
               *err*               err#
               clojure.test/report report#]
       ~@body)
     {:out (str out#)
      :err (str err#)
      :reports @reports#}))

; This test is here for us to run as a part of reverse-test
(deftest reverse-test*
  ; Generate integers of vectors
  (with {:test-cases 10, :seed 1}
    [xs (g/vector (g/integer))]
    ;(info (when (h/final?) :final)
    ;      :xs xs
    ;      (if (= (sort xs) (reverse xs))
    ;        :pass
    ;        :fail))
    ; Print out only the smallest vectors that make this fail
    (when (h/final?) (prn :final-xs xs))
    ; Is sorting the same as reversing? Clearly not, so this will fail,
    ; likely with a two-element vector of different numbers.
    (is (= (sort xs)
           (reverse xs)))))

(deftest reverse-test
  (let [{:keys [out err reports]} (capture (reverse-test*))
        res (mapv (juxt :type :expected :actual) reports)]
    ; Note that we only tell clojure.test about the shrunk case.
    ;(pprint res)
    ; I'm not sure why Hegel runs several final cases here
    (is (= '[[:fail
              (= (sort xs) (reverse xs))
              (not (= (-13129 8191 93150831) (93150831 8191 -13129)))]
             [:fail
              (= (sort xs) (reverse xs))
              (not (= (-13129 8191 93150831) (93150831 8191 -13129)))]
             [:fail
              (= (sort xs) (reverse xs))
              (not (= (-13129 8191 93150831) (93150831 8191 -13129)))]
             [:fail
              (= (sort xs) (reverse xs))
              (not (= (-13129 8191 93150831) (93150831 8191 -13129)))]
             [:fail (= (sort xs) (reverse xs)) (not (= (0 1) (1 0)))]]
           res))
    (is (= ":final-xs [-13129 8191 93150831]
:final-xs [-13129 8191 93150831]
:final-xs [-13129 8191 93150831]
:final-xs [-13129 8191 93150831]
:final-xs [0 1]\n"
           out))
    (is (= "" err))))

; This test is also a test we run as a part of the real test
(deftest gen-failure-test*
  (with {:test-cases 10, :seed 1}
        ; This generator throws, which prevents us from evaluating any of the body
        [x (g/composite (/ 1 0))]
        ; This is the real bug we're hoping to catch
        (is (= 1 2))))

(deftest gen-failure-test
  (let [{:keys [out err reports]} (capture (gen-failure-test*))
        reps (mapv (juxt :type :expected :actual) reports)]
    ; We should have a single report for the exception
    (is (= 1 (count reps)))
    (let [[type expected actual] (first reps)]
      (is (= :error type))
      (is (= nil expected))
      (is (instance? ArithmeticException actual)))
    (is (= "" out))
    (is (= "" err))))

(defn test-ns-hook
  "Main entrypoint for tests. The other deftests don't get called directly; we
  run them in a little sandbox to make sure they fail, but fail in specific ways."
  []
  (reverse-test)
  (gen-failure-test))
