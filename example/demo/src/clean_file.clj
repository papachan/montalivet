(ns clean-file
  (:require [io.github.papachan.montalivet :as m]
            [clojure.java.io :as io]))

(defn read-html
  "Content of `source` as a UTF-8 string. `source` is the name of a
  resource on the classpath, such as \"word.html\", or the path of a file."
  [source]
  (let [in (io/file source)]
    (slurp in :encoding "UTF-8")))

(defn clean-word
  "Cleans the Word HTML string `html`, one paragraph per line. `opts` are
  passed to `clean` on top of `{:preset :word :pretty-print true}`.
  Pretty-printing reformats whitespace itself, so to compare whitespace
  options pass `:pretty-print false` too."
  ([html] (clean-word html {}))
  ([html opts]
   (m/clean html (merge {:preset :word :pretty-print true} opts))))

(defn report
  "Sizes of `before` and `after` in UTF-8 bytes, the share saved, and the
  number of paragraphs left."
  [^String before ^String after]
  (let [size #(count (.getBytes ^String % "UTF-8"))
        b    (size before)
        a    (size after)]
    {:bytes-before b
     :bytes-after  a
     :saved        (String/format java.util.Locale/ROOT "%.1f%%"
                                  (to-array [(if (zero? b) 0.0 (* 100.0 (/ (- b a) b)))]))
     :paragraphs   (count (re-seq #"<p>" after))}))

(defn clean-word-file!
  "Cleans the Word HTML in `source` (a resource name or a file path),
  writes the result to `target` and returns a size report."
  ([source target] (clean-word-file! source target {}))
  ([source target opts]
   (let [html (read-html source)
         out  (clean-word html opts)]
     (spit target out :encoding "UTF-8")
     (assoc (report html out) :target target))))