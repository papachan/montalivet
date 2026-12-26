(ns ^:no-doc io.github.papachan.montalivet.impl
  "Jsoup interop. Not part of the public API."
  (:require
   [clojure.edn :as edn]
   [clojure.java.io :as io]
   [io.github.papachan.montalivet.util :as util])
  (:import
   (org.jsoup Jsoup)
   (org.jsoup.nodes Attribute Document Document$OutputSettings
                    Element Entities Entities$EscapeMode TextNode)
   (org.jsoup.parser Parser)
   (org.jsoup.safety Cleaner Safelist)
   (org.jsoup.select NodeTraversor NodeVisitor)))

(set! *warn-on-reflection* true)

(def version
  "Version of montalivet, read from the version.edn resource. build.clj
  reads the same file."
  (delay
    (some-> (io/resource "io/github/papachan/montalivet/version.edn")
            slurp
            edn/read-string)))

(def jsoup-version
  "Version of the jsoup jar on the classpath. The jar manifest is tried
  first, then the Maven metadata, which is still there when the manifest is
  lost in an uberjar."
  (delay
    (or (some-> (.getPackage Jsoup) .getImplementationVersion)
        (util/pom-version "META-INF/maven/org.jsoup/jsoup/pom.properties"))))

(def escape-modes
  {:base     Entities$EscapeMode/base
   :xhtml    Entities$EscapeMode/xhtml
   :extended Entities$EscapeMode/extended})

(defn escape-mode
  "Returns the jsoup EscapeMode for keyword `k`."
  ^Entities$EscapeMode [k]
  (util/lookup escape-modes k :escape-mode "Unknown escape mode"))

(defn apply-output-settings!
  "Mutates the output settings of `doc` according to `opts`.
  Returns `doc`."
  ^Document [^Document doc {:keys [pretty-print escape-mode-key]
                            :or   {pretty-print true}}]
  (let [^Document$OutputSettings settings (.outputSettings doc)]
    (.prettyPrint settings (boolean pretty-print))
    (when escape-mode-key
      (.escapeMode settings (escape-mode escape-mode-key))))
  doc)

(defn- file-uri
  "Location of `path` as a URI string, e.g. \"file:///home/me/page.html\"."
  ^String [^java.nio.file.Path path]
  (str (.toUri path)))

(defn- parse-input
  "Parses `input` (a String, File, Path or InputStream) into a Document.
  Without a :charset, jsoup detects it from a BOM or a meta tag, falling
  back to UTF-8."
  ^Document [input {:keys [base-uri charset]}]
  (let [cs               (util/charset-name charset)
        ^String base-uri base-uri
        ^String base     (or base-uri "")]
    (cond
      (string? input)
      (Jsoup/parse ^String input base)

      ;; jsoup defaults to the plain path of the file. That is not a URL, so
      ;; relative links could not be resolved against it.
      (instance? java.io.File input)
      (let [^java.io.File file input]
        (Jsoup/parse file cs (or base-uri (file-uri (.toPath file)))))

      (instance? java.nio.file.Path input)
      (let [^java.nio.file.Path path input]
        (Jsoup/parse path cs (or base-uri (file-uri path))))

      (instance? java.io.InputStream input)
      (Jsoup/parse ^java.io.InputStream input cs base)

      :else
      (throw (ex-info "Invalid input for parse"
                      {:type  (type input)
                       :valid '[String java.io.File java.nio.file.Path
                                java.io.InputStream]})))))

(defn- output-opts [opts]
  (-> opts
      (select-keys [:pretty-print])
      (assoc :escape-mode-key (:escape-mode opts))))

(defn parse
  ^Document [input opts]
  (apply-output-settings! (parse-input input opts) (output-opts opts)))

(defn parse-fragment
  ^Document [html {:keys [base-uri] :as opts}]
  (when-not (string? html)
    (throw (ex-info "Invalid input for parse-fragment"
                    {:type (type html) :valid '[String]})))
  (let [^String base (or base-uri "")]
    (apply-output-settings! (Jsoup/parseBodyFragment ^String html base)
                            (output-opts opts))))

(defn body-html
  ^String [^Document doc]
  (.html (.body doc)))

(defn select
  "Elements of `el` (a Document or Element) matching the CSS `query`,
  as a vector."
  [^Element el ^String query]
  (vec (.select el query)))

(defn select-one
  "First element of `el` matching the CSS `query`, or nil."
  ^Element [^Element el ^String query]
  (.selectFirst el query))

(defn text
  ^String [^Element el]
  (.text el))

(defn own-text
  ^String [^Element el]
  (.ownText el))

(defn whole-text
  ^String [^Element el]
  (.wholeText el))

(defn raw-text
  "Text nodes directly inside `el`, escaped again and with their whitespace.
  They are copied to a scratch document without pretty-printing, so the
  document of `el` and its settings do not change."
  ^String [^Element el]
  (let [scratch (Document. "")
        holder  (.appendElement scratch "span")]
    (when-let [doc (.ownerDocument el)]
      (.outputSettings scratch (.clone (.outputSettings doc))))
    (.prettyPrint (.outputSettings scratch) false)
    (doseq [^TextNode node (.textNodes el)]
      (.appendChild holder (TextNode. (.getWholeText node))))
    (.html holder)))

(defn data
  ^String [^Element el]
  (.data el))

(defn title
  "Title of `doc`, or nil when it has none. jsoup returns \"\" then."
  ^String [^Document doc]
  (not-empty (.title doc)))

(defn attr
  "Value of attribute `k` on `el`, or nil when it is not present."
  ^String [^Element el ^String k]
  (when (.hasAttr el k)
    (.attr el k)))

(defn abs-url
  "Absolute URL of attribute `k` on `el`, or nil when the attribute is
  absent or cannot be made absolute. jsoup returns \"\" in both cases."
  ^String [^Element el ^String k]
  (not-empty (.absUrl el k)))

(defn base-uri
  "Base URI of `el`, or nil when it has none. jsoup returns \"\" then."
  ^String [^Element el]
  (not-empty (.baseUri el)))

(defn attrs
  "Attributes of `el` as a map of keyword to string."
  [^Element el]
  (persistent!
   (reduce (fn [m ^Attribute a]
             (assoc! m (keyword (.getKey a)) (.getValue a)))
           (transient {})
           (.attributes el))))

(defn tag-name
  "Lowercase tag name of `el`, as a keyword."
  [^Element el]
  (keyword (.normalName el)))

(defn classes
  "Class names of `el`, as a set of strings."
  [^Element el]
  (set (.classNames el)))

(defn has-class?
  [^Element el ^String c]
  (.hasClass el c))

(defn id
  "Id of `el`, or nil when it has none. jsoup returns \"\" then."
  ^String [^Element el]
  (not-empty (.id el)))

(defn inner-html
  ^String [^Element el]
  (.html el))

(defn outer-html
  ^String [^Element el]
  (.outerHtml el))

(defn escape-html
  ^String [^String s ^Document$OutputSettings settings]
  (Entities/escape s settings))

(defn unescape-html
  ^String [^String s {:keys [in-attribute]}]
  (Parser/unescapeEntities s (boolean in-attribute)))

(defn output-settings
  ^Document$OutputSettings [^Document doc]
  (.outputSettings doc))

(def safelists
  {:none              (fn [] (Safelist/none))
   :simple-text       (fn [] (Safelist/simpleText))
   :basic             (fn [] (Safelist/basic))
   :basic-with-images (fn [] (Safelist/basicWithImages))
   :relaxed           (fn [] (Safelist/relaxed))})

(defn- rule-tag
  "Tag name for attribute rules. jsoup uses the literal \":all\" for
  rules that apply to every tag, so `:all` maps to that."
  ^String [tag]
  (if (= :all tag) ":all" (name tag)))

(defn safelist
  "Builds a jsoup Safelist from the `:safelist` keyword and the
  customisation options in `opts`. Always returns a new, mutable Safelist."
  ^Safelist [{:keys [safelist add-tags remove-tags add-attributes
                     remove-attributes preserve-relative-links]
              :or   {safelist :basic}}]
  (let [make         (util/lookup safelists safelist :safelist "Unknown safelist")
        ^Safelist sl (make)]
    (when (seq add-tags)
      (.addTags sl (util/strings add-tags)))
    (when (seq remove-tags)
      (.removeTags sl (util/strings remove-tags)))
    (doseq [[tag attrs] add-attributes]
      (.addAttributes sl (rule-tag tag) (util/strings attrs)))
    (doseq [[tag attrs] remove-attributes]
      (.removeAttributes sl (rule-tag tag) (util/strings attrs)))
    (when preserve-relative-links
      (.preserveRelativeLinks sl true))
    sl))

(def ^:private keep-when-empty
  "Tags that :remove-empty keeps even without content: removing a table
  cell shifts the cells after it into the wrong column."
  #{"td" "th"})

(defn- void-element?
  "True for elements that never have content, such as <img> and <br>."
  [^Element el]
  (.isEmpty (.tag el)))

(defn- empty-element?
  "True when `el` has no text other than whitespace or non-breaking spaces,
  and holds no void element such as <img> or <br>. Void elements and the
  tags in `keep-when-empty` are never empty."
  [^Element el]
  (and (not (void-element? el))
       (not (contains? keep-when-empty (.normalName el)))
       (util/blank-text? (.wholeText el))
       (not-any? void-element? (.getAllElements el))))

(defn- next-to-space?
  "True when the text just before `el` ends with whitespace, or the text
  just after it starts with whitespace."
  [^Element el]
  (let [prev (.previousSibling el)
        next (.nextSibling el)]
    (or (and (instance? TextNode prev)
             (util/space-char? (last (.getWholeText ^TextNode prev))))
        (and (instance? TextNode next)
             (util/space-char? (first (.getWholeText ^TextNode next)))))))

(defn- block?
  "True when `n` is a block element, such as <p> or <div>."
  [n]
  (and (instance? Element n) (.isBlock (.tag ^Element n))))

(defn- invisible?
  "True when node `n` shows nothing: text of ordinary whitespace only, or
  an inline element holding such text and no void element. A non-breaking
  space shows, so it does not count."
  [n]
  (cond
    (instance? TextNode n) (every? util/space-char? (.getWholeText ^TextNode n))
    (instance? Element n)  (let [^Element el n]
                             (and (not (block? el))
                                  (not (void-element? el))
                                  (every? util/space-char? (.wholeText el))
                                  (not-any? void-element? (.getAllElements el))))
    :else                  false))

(defn- end-of-block
  "The block element that `el` ends, when nothing visible follows `el` up
  to the end of that block, going out through inline parents. nil
  otherwise."
  ^Element [^Element el]
  (loop [^org.jsoup.nodes.Node n el]
    (let [parent (.parent n)]
      (cond
        (not (every? invisible? (take-while some? (iterate #(.nextSibling ^org.jsoup.nodes.Node %)
                                                           (.nextSibling n)))))
        nil

        (block? parent) parent
        (nil? parent)   nil
        :else           (recur parent)))))

(defn- has-content?
  "True when `block` shows something besides <br>: text other than
  ordinary whitespace, or a void element such as <img>."
  [^Element block]
  (or (not-every? util/space-char? (.wholeText block))
      (some #(and (void-element? %) (not= "br" (.normalName ^Element %)))
            (.getAllElements block))))

(defn- remove-trailing-br!
  "Removes each <br> at the end of a block that has other content, where
  it shows nothing. A block holding only <br>, such as <p><br></p>, keeps
  it: there it makes a blank line. Goes from the last <br> to the first,
  so a run of them at the end is removed."
  [^Element body]
  (doseq [^Element br (rseq (vec (.select body "br")))]
    (when-let [block (end-of-block br)]
      (when (has-content? block)
        (.remove br)))))

(defn- remove-empty!
  "Removes the elements of `body` that have no content, after the <br> at
  the end of a block. An inline element that holds whitespace, such as
  <b> </b> between two words, is unwrapped instead, so the words stay
  apart, unless the text next to it already has a space. Goes from the
  last element to the first, so a parent left empty by its children is
  handled too."
  [^Element body]
  (remove-trailing-br! body)
  (doseq [^Element el (rseq (vec (rest (.getAllElements body))))]
    (when (empty-element? el)
      (if (and (.isInline (.tag el))
               (seq (.wholeText el))
               (not (next-to-space? el)))
        (.unwrap el)
        (.remove el)))))

(defn- collapse-whitespace!
  "Collapses whitespace in the text of `body` the way a browser renders it:
  each run of whitespace becomes one space, a space that follows another
  is dropped, and spaces at the start and end of a block element or next
  to a <br> are removed. Non-breaking spaces and the text of <pre> are
  kept as they are. Walks the nodes in document order, seeing each
  element when it opens and when it closes."
  [^Element body]
  (let [pending      (volatile! nil)  ; last text node kept, may end with a space
        after-space? (volatile! true) ; true when a leading space would be dropped
        in-pre       (volatile! 0)
        removals     (volatile! [])
        trim-end!    (fn []
                       (when-let [^TextNode t @pending]
                         (let [s (.replaceFirst (.getWholeText t) " $" "")]
                           (if (.isEmpty s)
                             (vswap! removals conj t)
                             (.text t s))))
                       (vreset! pending nil)
                       (vreset! after-space? true))
        pre?         (fn [n] (and (instance? Element n)
                                  (= "pre" (.normalName ^Element n))))]
    (NodeTraversor/traverse
     (reify NodeVisitor
       (head [_ n _depth]
         (cond
           (pre? n)                   (do (trim-end!) (vswap! in-pre inc))
           (pos? @in-pre)             nil
           (instance? TextNode n)     (let [^TextNode t n
                                            s (cond-> (util/collapse-text (.getWholeText t))
                                                @after-space? (.replaceFirst "^ " ""))]
                                        (if (.isEmpty ^String s)
                                          (vswap! removals conj t)
                                          (do (.text t s)
                                              (vreset! pending t)
                                              (vreset! after-space? (.endsWith s " ")))))
           (block? n)                 (trim-end!)
           (and (instance? Element n)
                (= "br" (.normalName ^Element n))) (trim-end!)
           (and (instance? Element n)
                (void-element? n))    (do (vreset! pending nil)
                                          (vreset! after-space? false))))
       (tail [_ n _depth]
         (cond
           (pre? n)       (do (vswap! in-pre dec)
                              (vreset! after-space? true))
           (pos? @in-pre) nil
           (block? n)     (trim-end!))))
     body)
    (doseq [^TextNode t @removals]
      (.remove t))))

(def presets
  "Options for common sources of HTML, merged under the caller's options
  by `with-preset`."
  {:word {:remove-tags [:span] :remove-empty true :collapse-whitespace true}})

(defn with-preset
  "Returns `opts` with the options of its `:preset`, if any, merged in.
  Tags and attributes in `opts` add to the preset's, and other options
  replace its values."
  [{:keys [preset] :as opts}]
  (if (nil? preset)
    opts
    (util/merge-options (util/lookup presets preset :preset "Unknown preset")
                        (dissoc opts :preset))))

(defn clean
  "Removes everything in `html` that is not allowed by the safelist
  described in `opts`. Returns a string. Does what Jsoup/clean does, with
  an extra step on the cleaned document for :remove-empty."
  ^String [^String html opts]
  (let [{:keys [base-uri pretty-print remove-empty collapse-whitespace]
         :or   {base-uri "" pretty-print false}
         :as   opts} (with-preset opts)
        ^Document$OutputSettings settings (Document$OutputSettings.)]
    (.prettyPrint settings (boolean pretty-print))
    (when-let [mode (:escape-mode opts)]
      (.escapeMode settings (escape-mode mode)))
    (let [dirty (Jsoup/parseBodyFragment html ^String base-uri)
          doc   (.clean (Cleaner. (safelist opts)) dirty)]
      (when collapse-whitespace
        (collapse-whitespace! (.body doc)))
      (when remove-empty
        (remove-empty! (.body doc)))
      (.outputSettings doc settings)
      (.html (.body doc)))))

(defn valid?
  "True when `html` contains nothing that the safelist described in `opts`
  would remove."
  [^String html opts]
  (Jsoup/isValid html (safelist opts)))