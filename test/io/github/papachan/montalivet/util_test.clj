(ns io.github.papachan.montalivet.util-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [io.github.papachan.montalivet.util :as util]))

(deftest lookup-test
  (testing "returns the value of a valid keyword"
    (is (= 1 (util/lookup {:a 1 :b 2} :a :thing "Unknown thing"))))
  (testing "throws with the message, the keyword and the valid keywords"
    (let [e (try (util/lookup {:a 1 :b 2} :c :thing "Unknown thing")
                 (catch clojure.lang.ExceptionInfo e e))]
      (is (= "Unknown thing" (ex-message e)))
      (is (= :c (:thing (ex-data e))))
      (is (= #{:a :b} (set (:valid (ex-data e))))))))

(deftest merge-options-test
  (testing "lists are joined without duplicates"
    (is (= {:remove-tags [:span :i]}
           (util/merge-options {:remove-tags [:span]} {:remove-tags [:i :span]}))))
  (testing "maps of lists are merged and their lists joined"
    (is (= {:add-attributes {:a [:href :target] :p [:class]}}
           (util/merge-options {:add-attributes {:a [:href]}}
                               {:add-attributes {:a [:target] :p [:class]}}))))
  (testing "other values replace the base, even false"
    (is (= {:remove-empty false :safelist :relaxed}
           (util/merge-options {:remove-empty true :safelist :basic}
                               {:remove-empty false :safelist :relaxed}))))
  (testing "keys only in one map are kept"
    (is (= {:a 1 :b 2} (util/merge-options {:a 1} {:b 2})))
    (is (= {:a 1} (util/merge-options {:a 1} {})))))

(deftest strings-test
  (is (= ["span" "p"] (vec (util/strings [:span "p"]))))
  (is (= [] (vec (util/strings nil)))))

(deftest space-char?-test
  (is (true? (util/space-char? \space)))
  (is (true? (util/space-char? \newline)))
  (is (true? (util/space-char? \tab)))
  (is (false? (util/space-char? util/nbsp)))
  (is (false? (util/space-char? \a)))
  (is (false? (util/space-char? nil))))

(deftest blank-text?-test
  (is (true? (util/blank-text? "")))
  (is (true? (util/blank-text? " \n\t ")))
  (is (true? (util/blank-text? (str " " util/nbsp " "))))
  (is (false? (util/blank-text? " a "))))

(deftest collapse-text-test
  (is (= " a b " (util/collapse-text "  a \n\t b\r\n")))
  (is (= (str "a" util/nbsp util/nbsp "b") (util/collapse-text (str "a" util/nbsp util/nbsp "b"))))
  (is (= "" (util/collapse-text ""))))

(deftest pom-version-test
  (is (string? (util/pom-version "META-INF/maven/org.jsoup/jsoup/pom.properties")))
  (is (nil? (util/pom-version "META-INF/maven/no/such/pom.properties"))))

(deftest charset-name-test
  (is (nil? (util/charset-name nil)))
  (is (= "ISO-8859-1" (util/charset-name "ISO-8859-1")))
  (is (= "UTF-8" (util/charset-name java.nio.charset.StandardCharsets/UTF_8)))
  (is (thrown? clojure.lang.ExceptionInfo (util/charset-name 42))))
