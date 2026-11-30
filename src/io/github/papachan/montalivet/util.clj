(ns ^:no-doc io.github.papachan.montalivet.util
  "Helpers that do not depend on jsoup: text, options and the classpath.
  Not part of the public API."
  (:require
   [clojure.java.io :as io]))

(set! *warn-on-reflection* true)

(defn lookup
  "Value of keyword `k` in the map `m` of valid options. Throws an ex-info
  with `message` when `k` is not in `m`; its data holds `k` under
  `option` and the valid keywords under :valid."
  [m k option ^String message]
  (or (get m k)
      (throw (ex-info message {option k :valid (keys m)}))))

(defn- merge-option
  "Merges `b` into `a`: two maps are merged with their values joined, two
  sequences are joined, and any other value of `b` replaces `a`."
  [a b]
  (cond
    (and (map? a) (map? b))               (merge-with #(vec (distinct (concat %1 %2))) a b)
    (and (sequential? a) (sequential? b)) (vec (distinct (concat a b)))
    :else                                 b))

(defn merge-options
  "Merges the options map `opts` over the defaults in `base`. Lists such
  as `[:span]` and maps of lists such as `{:a [:href]}` are joined, so
  `opts` adds to `base`. Any other value in `opts` replaces the one in
  `base`."
  [base opts]
  (merge-with merge-option base opts))

(defn strings
  "Names of the keywords or strings in `coll`, as a String array."
  ^"[Ljava.lang.String;" [coll]
  (into-array String (map name coll)))

;; Text Helpers

(def nbsp
  "The non-breaking space, U+00A0 (`&nbsp;`)."
  (char 160))

(defn space-char?
  "True when `c` is ordinary whitespace. A non-breaking space is not: it
  is meant to stay."
  [c]
  (and (some? c) (Character/isWhitespace (char c))))

(defn blank-text?
  "True when `s` holds nothing but whitespace, counting non-breaking spaces
  as whitespace."
  [^String s]
  (.isBlank (.replace s ^char nbsp \space)))

(defn collapse-text
  "Collapses each run of ordinary whitespace in `s` into one space.
  Non-breaking spaces are kept."
  ^String [^String s]
  (.replaceAll s "[ \t\n\r\f]+" " "))

;; jvm classpath helpers

(defn pom-version
  "Version in the Maven pom.properties of `path` on the classpath, or nil."
  [^String path]
  (when-let [res (io/resource path)]
    (with-open [in (io/input-stream res)]
      (.getProperty (doto (java.util.Properties.) (.load in)) "version"))))

(defn charset-name
  "Name of `charset`: a string, a java.nio.charset.Charset or nil. Returns
  nil for nil and throws an ex-info for anything else."
  ^String [charset]
  (cond
    (nil? charset)                               nil
    (string? charset)                            charset
    (instance? java.nio.charset.Charset charset) (.name ^java.nio.charset.Charset charset)
    :else
    (throw (ex-info "Invalid charset" {:charset charset}))))