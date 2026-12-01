(ns hegel-clj.generator-test
  (:require [clojure [pprint :refer [pprint]]
                     [test :refer [deftest is]]]
            [clojure.tools.logging :refer [info warn]]
            [hegel-clj [core :as h]
                       [clojure-test :refer [with]]
                       [generator :as g]])
  (:import (java.nio ByteBuffer)
           (java.net InetAddress
                     Inet4Address
                     Inet6Address)
           (java.time LocalDate
                      LocalDateTime
                      LocalTime)
           (java.util.concurrent TimeUnit)))

(deftest fmap-test
  (with {:test-cases 10}
        [x (g/fmap (partial vector :meow) (g/string))]
    (is (vector? x))
    (is (= :meow (first x)))
    (is (string? (second x)))))

(deftest bind-test
  (let [s (g/bind (fn [size]
                      (g/tuple (g/vector {:size size} (g/integer))
                               (g/vector {:size size} (g/float))))
                    (g/integer {:min 1, :max 5}))]
    (with {:test-cases 10}
          [[ints floats] s]
          (is (pos? (count ints)))
          (is (= (count ints) (count floats)))
          (is (every? integer? ints))
          (is (every? float? floats))
          )))

(deftest composite-test
  (with {:test-cases 50}
    [x (g/composite
         [:hi (h/draw! (g/float))])]
    (is (vector? x))
    (is (= 2 (count x)))
    (is (= :hi (first x)))
    (is (float? (second x)))))

(deftest filter-test
  (with {:test-cases 50}
    [x (g/filter even? (g/integer))]
    (is (even? x))))

(deftest deferred-test
  (let [leaf   (g/integer 0 9)
        tree   (g/deferred)]
    (g/set-deferred! tree (g/one-of [leaf (g/vector tree)]))
    (is (= [0
            1
            [9]
            0
            [1 [] [] 1 [[2 [[]] 2 2 3 [9] 3 8 6] [9]] [] 7 7 4]]
           (h/sample {:test-cases 5, :seed 13} tree)))))

(deftest just-test
  (with {:test-cases 2}
    [x (g/just 1N)]
    (is (instance? clojure.lang.BigInt x))
    (is (= 1N x))))

(deftest one-of-test
  (with {:test-cases 5}
    [x (g/one-of [(g/boolean) (g/float)])]
    (is (or (boolean? x) (float? x)))

    (h/let [x (g/one-of [(g/list (g/integer)) (g/set (g/integer))])]
      (is (or (list? x) (set? x)))
      (is (every? integer? x)))))

(deftest sampled-from-test
  (with {:test-cases 10}
    [x (g/sampled-from [:x 9 "hi"])]
    (is (#{:x 9 "hi"} x))))

(deftest boolean-test
  (with {:test-cases 5} [g (g/boolean)]
    (is (boolean? g)))
  (is (= {true 34
          false 966}
         (frequencies
           (h/sample {:test-cases 1000
                      :seed 28}
                     (g/boolean 3/100))))))

(deftest integer-test
  (with {:test-cases 5} []
    (is (integer? (h/draw! (g/integer))))
    (is (<= 4     (h/draw! (g/integer {:min 4}))))
    (is (<= -6    (h/draw! (g/integer {:min -6 :max -3})) -3))
    (is (<= 120   (h/draw! (g/integer 120 125)) 125))))

(deftest float-test
  (let [lower (float 3.4)
        upper (float 9.34)]
    (with {:test-cases 50} []
      (is (float? (h/draw! (g/float))))
      (is (<= lower (h/draw! (g/float {:min lower :max upper})) upper))
      (is (< lower  (h/draw! (g/float {:min lower :max upper :exclude-min? true :exclude-max? true})) upper))
      (is (<= lower (h/draw! (g/float lower upper)) upper)))))

(deftest double-test
  (with {:test-cases 50} []
    (is (double? (h/draw! (g/double))))
    (is (<= 3.4 (h/draw! (g/double {:min 3.4 :max 9.34})) 9.34))
    (is (< 3.4  (h/draw! (g/double {:min 3.4 :max 9.34 :exclude-min? true :exclude-max? true})) 9.34))
    (is (<= 3.4 (h/draw! (g/double 3.4 9.34)) 9.34))))


(deftest string-test
  (with {:test-cases 50} []
    (is (string? (h/draw! (g/string))))
    (h/let [^String s (g/string {:min-size 4 :max-size 6})]
      (is (string? s))
      (is (<= 4 (.codePointCount s 0 (.length s)) 6)))))

(deftest bytes-test
  (with {:test-cases 50} [b1 (g/bytes)
                          b2 (g/bytes {:min-size 5 :max-size 10})]
    (is (bytes? b1))
    (is (bytes? b2))
    (is (<= 5 10) (alength b2))))

(deftest regex-str-test
  (with {:test-cases 10} []
    (doseq [pattern [#"abc"
                     #"\w*"
                     #"rege(x(es)?|xps?)\Z"
                     #"^[^x]{2,5}x+$"
                     #"^\"/\\$"]]
      (h/let [s (g/regex-str pattern)]
        (is (re-find pattern s))))
    (h/let [s (g/regex-str #"[0-9]+" {:full-match? true})]
      (is (re-find #"^\d+$" s)))
    ; Digits are frustrating; Python \d generates all Unicode digits by
    ; default, which is *not* what you'd expect from Java.
    (h/let [s (g/regex-str "(?a)^\\d+$")]
      (is (re-find #"^\d+$" s)))))

(deftest vector-test
  (with {:test-cases 10}
        [any    (g/vector (g/one-of [(g/float) (g/integer)]))
         short  (g/vector {:max-size 5} (g/boolean))
         long   (g/vector {:min-size 3} (g/integer))
         unique (g/vector {:min-size 3, :max-size 7, :unique? true} (g/string))]
    (is (vector? any))
    (is (every? number? any))

    (is (vector? short))
    (is (every? boolean? short))
    (is (<= (count short) 5))

    (is (vector? long))
    (is (every? integer? long))
    (is (<= 3 (count long)))

    (is (vector? unique))
    (is (every? string? unique))
    (is (distinct? unique))))

(deftest list-test
  (with {:test-cases 10}
        [any    (g/list (g/one-of [(g/float) (g/integer)]))
         short  (g/list {:max-size 5} (g/boolean))
         long   (g/list {:min-size 3} (g/integer))
         unique (g/list {:min-size 3, :max-size 7, :unique? true} (g/string))]
        (is (list? any))
        (is (every? number? any))

        (is (list? short))
        (is (every? boolean? short))
        (is (<= (count short) 5))

        (is (list? long))
        (is (every? integer? long))
        (is (<= 3 (count long)))

        (is (list? unique))
        (is (every? string? unique))
        (is (distinct? unique))))

(deftest set-test
  (with {:test-cases 10}
        [any    (g/set (g/one-of [(g/float) (g/integer)]))
         short  (g/set {:max-size 5} (g/boolean))
         long   (g/set {:min-size 3} (g/integer))]
        (is (set? any))
        (is (every? number? any))

        (is (set? short))
        (is (every? boolean? short))
        (is (<= (count short) 5))

        (is (set? long))
        (is (every? integer? long))
        (is (<= 3 (count long)))))

(deftest sorted-set-test
  (with {:test-cases 10}
        [any    (g/sorted-set (g/one-of [(g/float) (g/integer)]))
         short  (g/sorted-set {:max-size 5} (g/boolean))
         long   (g/sorted-set {:min-size 3} (g/integer))]
        (is (sorted? any))
        (is (set? any))
        (is (every? number? any))

        (is (set? short))
        (is (sorted? short))
        (is (every? boolean? short))
        (is (<= (count short) 5))

        (is (set? long))
        (is (sorted? long))
        (is (every? integer? long))
        (is (<= 3 (count long)))))

(deftest map-test
  (with {:test-cases 10}
    [m     (g/map (g/integer) (g/set (g/float)))
     small (g/map {:max-size 6} (g/string) (g/boolean))
     large (g/map {:min-size 2} (g/integer) (g/set (g/boolean)))
     ]
    (is (map? m))
    (is (every? integer? (keys m)))
    (is (every? set? (vals m)))
    (is (every? float? (mapcat val m)))

    (is (map? small))
    (is (<= (count small) 6))
    (is (every? string? (keys small)))
    (is (every? boolean? (vals small)))

    (is (map? large))
    (is (<= 2 (count large)))
    (is (every? integer? (keys large)))
    (is (every? set? (vals large)))
    (is (every? boolean? (mapcat val large)))))

(deftest sorted-map-test
  (with {:test-cases 10}
    [m     (g/sorted-map (g/integer) (g/set (g/float)))
     small (g/sorted-map {:max-size 6} (g/string) (g/boolean))
     large (g/sorted-map {:min-size 2} (g/integer) (g/set (g/boolean)))
     ]
    (is (map? m))
    (is (sorted? m))
    (is (every? integer? (keys m)))
    (is (every? set? (vals m)))
    (is (every? float? (mapcat val m)))

    (is (map? small))
    (is (sorted? small))
    (is (<= (count small) 6))
    (is (every? string? (keys small)))
    (is (every? boolean? (vals small)))

    (is (map? large))
    (is (sorted? large))
    (is (<= 2 (count large)))
    (is (every? integer? (keys large)))
    (is (every? set? (vals large)))
    (is (every? boolean? (mapcat val large)))))

(deftest tuple-test
  (with {:test-cases 10}
    [t0 (g/tuple)
     t1 (g/tuple (g/boolean))
     t2 (g/tuple (g/boolean) (g/integer))
     t3 (g/tuple (g/boolean) (g/integer) (g/string))
     t4 (g/tuple (g/boolean) (g/integer) (g/string) (g/set (g/integer)))
     t5 (g/tuple (g/boolean) (g/integer) (g/string) (g/set (g/integer)) (g/list (g/vector (g/boolean))))]
    (is (vector? t0))
    (is (vector? t1))
    (is (vector? t2))
    (is (vector? t3))
    (is (vector? t4))
    (is (vector? t5))

    (is (boolean? (t1 0)))
    (is (boolean? (t2 0)))
    (is (boolean? (t3 0)))
    (is (boolean? (t4 0)))
    (is (boolean? (t5 0)))

    (is (integer? (t2 1)))
    (is (integer? (t3 1)))
    (is (integer? (t4 1)))
    (is (integer? (t5 1)))

    (is (string? (t3 2)))
    (is (string? (t4 2)))
    (is (string? (t5 2)))

    (is (set? (t4 3)))
    (is (set? (t5 3)))
    (is (every? integer? (t4 3)))
    (is (every? integer? (t5 3)))

    (is (list? (t5 4)))
    (is (every? vector? (t5 4)))
    (is (every? boolean? (mapcat identity (t5 4))))))

(deftest hmap-test
  (with {:test-cases 10}
    [person (g/hmap {:name (g/string)
                     :age  (g/fmap (partial * 2) (g/integer 0 30))})]
    (is (map? person))
    (is (= #{:name :age} (set (keys person))))
    (is (string? (:name person)))
    (is (even? (:age person)))))

(deftest email-test
  (with {:test-cases 5} [e (g/email)]
    (is (re-find #"@" e))))

(deftest url-test
  (with {:test-cases 5} [u (g/url-str)]
    (is (re-find #"://" u))))

(deftest domain-test
  (with {:test-cases 5}
    [d (g/domain)]
    (is (re-find #"\." d))))

(defn ipv4?
  [addr]
  (instance? Inet4Address (InetAddress/getByName addr)))

(defn ipv6?
  [addr]
  (or (instance? Inet6Address (InetAddress/getByName addr))
      ; Note that ::ffff:0:0 gets mapped to v4 0.0.0.0. Thanks Java.
      (re-find #"^::ffff:" addr)))

(deftest ip-address-test
  (with {:test-cases 10}
    [a  (g/ip-address-str)
     a4 (g/ip-address-str 4)
     a6 (g/ip-address-str 6)]
    (is (or (ipv4? a) (ipv6? a)))
    (is (ipv4? a4))
    (is (ipv6? a6))))

(deftest datetime-str-test
  (with {:test-cases 10}
    [d  (g/local-date-str)
     t  (g/local-time-str)
     dt (g/local-date-time-str)]
    (is (re-find #"^[\d-]+$" d))
    (is (re-find #"^[\d:\.]+$" t))
    (is (re-find #"^[\d-]+T[\d:\.]+$" dt))))

(deftest local-date-time-test
  (with {:test-cases 10}
    [d  (g/local-date)
     t  (g/local-time)
     dt (g/local-date-time)]
    (is (instance? LocalDate d))
    (is (instance? LocalTime t))
    (is (instance? LocalDateTime dt))))

(deftest symbol-test
  (with {:test-cases 50}
        [s  (g/symbol)
         us (g/simple-symbol)
         qs (g/qualified-symbol)]
    (is (symbol? s))
    (is (simple-symbol? us))
    (is (qualified-symbol? qs))))

(deftest keyword-test
  (with {:test-cases 50}
        [k  (g/keyword)
         uk (g/simple-keyword)
         qk (g/qualified-keyword)]
    (is (keyword? k))
    (is (simple-keyword? uk))
    (is (qualified-keyword? qk))))

(deftest for-type-test
  (with {:test-cases 5}
    [i  (g/for-type Integer)
     tu (g/for-type TimeUnit)]
    (is (integer? i))
    (is (instance? TimeUnit tu))))

; When a generator throws an exception, like in composite, we want that to
; bubble up to a test failure.
(deftest generator-exception-test
  (let [buggy-gen (g/composite
                    (throw (RuntimeException. "gen bug")))
        attempts (atom 0)  ; How often did we start a case?
        completes (atom 0) ; How often did the case get to finish running?
        res (h/test! {:seed 1, :test-cases 10}
                     (swap! attempts inc)
                     (h/draw! buggy-gen)
                     (swap! completes inc)
                     (throw (RuntimeException. "real bug")))]
    (is (false? (:passed? res)))
    (is (zero? (:valid (:statistics res))))
    (is (= @attempts
           (:total (:statistics res))
           (:interesting (:statistics res))))
    (is (zero? @completes))
    (is (= "gen bug" (.getMessage (:exception (first (:failures res))))))))

