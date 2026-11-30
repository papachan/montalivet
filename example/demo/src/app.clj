(ns app
  "A demo app to process files from command line"
  (:require [clojure.java.io :as io]
            [clean-file])
  (:gen-class))

(def out-dir
  "Directory the cleaned files are written to."
  "out")

(defn- usage []
  (println "Usage: clojure -M:run-m FILE...")
  (println)
  (println "Cleans each FILE of HTML exported from Microsoft Word with")
  (println "{:preset :word} and writes it to" (str out-dir "/") "with the same name.")
  (println "A FILE is a path, or the name of a resource such as word.html."))

(defn- process-file
  [source]
  (let [target (str (io/file out-dir (.getName (io/file source))))]
    (try
      (clean-file/clean-word-file! source target)
      (catch Exception e
        {:source source :error (ex-message e)}))))

(defn- print-report [source {:keys [error target bytes-before bytes-after saved paragraphs]}]
  (if error
    (println (str "FAILED " source ": " error))
    (println (format "%s -> %s  %d -> %d bytes (%s saved), %d paragraphs"
                     source target bytes-before bytes-after saved paragraphs))))

(defn -main
  "Cleans the Word HTML files named in `args` into the out directory.
  Exits with status 1 when a file fails, and 2 when no file is given."
  [& args]
  (if (empty? args)
    (do (usage)
        (System/exit 2))
    (do (.mkdirs (io/file out-dir))
        (let [reports (mapv (fn [source]
                              (doto (process-file source)
                                (->> (print-report source))))
                            args)]
          (shutdown-agents)
          (System/exit (if (some :error reports) 1 0))))))