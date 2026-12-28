(ns app
  "A demo app to process files from command line"
  (:require [clojure.java.io :as io]
            [clean-file])
  (:gen-class))

(def out-dir
  "Directory the cleaned files are written to."
  "out")

(defn- usage []
  (println "Usage: clojure -M:run-m FILE-OR-DIR...")
  (println)
  (println "Cleans each FILE of HTML exported from Microsoft Word with")
  (println "{:preset :word} and writes it to" (str out-dir "/") "with the same name.")
  (println "A DIR stands for the .html and .htm files directly inside it."))

(defn- html-file?
  [^java.io.File f]
  (and (.isFile f)
       (re-find #"(?i)\.html?$" (.getName f))))

(defn- expand-source
  "A vector of the files `source` names: `source` itself, or for a directory
  the HTML files directly inside it, sorted by name. A `source` with a
  trailing slash names a directory, so it gives [] when there is none."
  [source]
  (let [f (io/file source)]
    (cond
      (.isDirectory f)
      (->> (.listFiles f)
           (filter html-file?)
           (sort-by #(.getName ^java.io.File %))
           (mapv str))

      (re-find #"[/\\]$" source) []
      :else [source])))

(defn- process-file
  [source]
  (let [target (str (io/file out-dir (.getName (io/file source))))]
    (try
      (clean-file/clean-word-file! source target)
      (catch Exception e
        {:source source :error (ex-message e)}))))

(defn- print-report [{:keys [error target bytes-before bytes-after saved paragraphs]} source]
  (if error
    (println (str "FAILED " source ": " error))
    (println (format "%s -> %s  %d -> %d bytes (%s saved), %d paragraphs"
                     source target bytes-before bytes-after saved paragraphs))))

(defn -main
  "Cleans the Word HTML files named in `args` into the out directory. An
  argument that is a directory stands for the HTML files inside it.
  Exits with status 1 when a file fails, and 2 when there is no file."
  [& args]
  (let [sources (mapcat expand-source args)]
    (if (empty? sources)
      (do (usage)
          (System/exit 2))
      (let [_ (.mkdirs (io/file out-dir))
            reports (mapv (fn [source]
                            (doto (process-file source)
                              (print-report source)))
                          sources)]
      (shutdown-agents)
        (System/exit (if (some :error reports) 1 0))))))