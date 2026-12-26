(ns io.github.papachan.montalivet-test
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [io.github.papachan.montalivet :as montalivet])
  (:import (java.io ByteArrayInputStream File)
           (java.nio.charset StandardCharsets)
           (java.nio.file Files)
           (org.jsoup.nodes Document)))

(deftest version-test
  (testing "version is the content of the version.edn resource"
    (is (re-matches #"\d+\.\d+\.\d+.*" (montalivet/version)))
    (is (= (montalivet/version)
           (read-string (slurp "resources/io/github/papachan/montalivet/version.edn")))))
  (testing "jsoup-version is the version of jsoup in deps.edn"
    (is (= (montalivet/jsoup-version)
           (get-in (read-string (slurp "deps.edn"))
                   [:deps 'org.jsoup/jsoup :mvn/version])))))

(deftest parse-test
  (testing "returns a jsoup Document"
    (is (instance? Document (montalivet/parse "<p>hi</p>"))))
  (testing "unknown escape mode is rejected"
    (is (thrown? clojure.lang.ExceptionInfo
                 (montalivet/parse "<p>hi</p>" {:escape-mode :nope})))))

(defn- temp-html
  "Writes `html` to a temporary file with `charset` and returns the File."
  ^File [^String html ^String charset]
  (let [f (File/createTempFile "montalivet" ".html")]
    (.deleteOnExit f)
    (Files/write (.toPath f) (.getBytes html charset)
                 ^"[Ljava.nio.file.OpenOption;" (make-array java.nio.file.OpenOption 0))
    f))

(deftest parse-input-test
  (let [html "<html><body><p>café</p><a href=\"/a\">l</a></body></html>"
        p    #(montalivet/text (montalivet/select-one % "p"))]
    (testing "a File, a Path and an InputStream give the same document as a String"
      (let [f (temp-html html "UTF-8")]
        (is (= "café" (p (montalivet/parse html))))
        (is (= "café" (p (montalivet/parse f))))
        (is (= "café" (p (montalivet/parse (.toPath f)))))
        (is (= "café" (p (montalivet/parse (ByteArrayInputStream. (.getBytes html "UTF-8"))))))))
    (testing ":charset decodes a File, a Path and an InputStream"
      (let [f (temp-html html "ISO-8859-1")]
        (is (= "café" (p (montalivet/parse f {:charset "ISO-8859-1"}))))
        (is (= "café" (p (montalivet/parse (.toPath f) {:charset StandardCharsets/ISO_8859_1}))))
        (is (= "café" (p (montalivet/parse (ByteArrayInputStream. (.getBytes html "ISO-8859-1"))
                                                {:charset "ISO-8859-1"}))))
        (is (not= "café" (p (montalivet/parse f))))))
    (testing "without :charset, the charset of a meta tag is used"
      (let [f (temp-html (str "<html><head><meta charset=\"ISO-8859-1\"></head>"
                              "<body><p>café</p></body></html>")
                         "ISO-8859-1")]
        (is (= "café" (p (montalivet/parse f))))))
    (testing "the output options apply to every input type"
      (is (= "<p>café</p><a href=\"/a\">l</a>"
             (montalivet/body-html (montalivet/parse (temp-html html "UTF-8") {:pretty-print false})))))
    (testing ":base-uri resolves relative links"
      (let [href #(montalivet/abs-url (montalivet/select-one % "a") "href")
            opts {:base-uri "https://example.com/"}]
        (is (nil? (href (montalivet/parse html))))
        (is (= "https://example.com/a" (href (montalivet/parse html opts))))
        (is (= "https://example.com/a" (href (montalivet/parse (temp-html html "UTF-8") opts))))
        (is (= "https://example.com/a" (href (montalivet/parse (.toPath (temp-html html "UTF-8")) opts))))
        (is (= "https://example.com/a"
               (href (montalivet/parse (ByteArrayInputStream. (.getBytes html "UTF-8")) opts))))))
    (testing "other input types and charsets are rejected"
      (is (thrown? clojure.lang.ExceptionInfo (montalivet/parse nil)))
      (is (thrown? clojure.lang.ExceptionInfo (montalivet/parse 42)))
      (is (thrown? clojure.lang.ExceptionInfo (montalivet/parse (.getBytes html "UTF-8"))))
      (is (thrown? clojure.lang.ExceptionInfo
                   (montalivet/parse (temp-html html "UTF-8") {:charset :utf-8}))))))

(deftest parse-fragment-test
  (testing "returns a Document whose body holds the fragment"
    (let [doc (montalivet/parse-fragment "<b>a</b><i>b</i>" {:pretty-print false})]
      (is (instance? Document doc))
      (is (= "<b>a</b><i>b</i>" (montalivet/body-html doc)))))
  (testing "head elements stay in the body, unlike with parse"
    (let [html "<title>t</title><p>x</p>"]
      (is (= html (montalivet/body-html (montalivet/parse-fragment html {:pretty-print false}))))
      (is (= "<p>x</p>" (montalivet/body-html (montalivet/parse html {:pretty-print false}))))))
  (testing "takes the :escape-mode and :base-uri options"
    (is (= "a&#xa0;b"
           (montalivet/body-html (montalivet/parse-fragment "a b" {:pretty-print false
                                                                       :escape-mode  :xhtml}))))
    (is (= "https://example.com/a"
           (-> (montalivet/parse-fragment "<a href=\"/a\">l</a>" {:base-uri "https://example.com/"})
               (montalivet/select-one "a")
               (.absUrl "href")))))
  (testing "only a string is accepted"
    (is (thrown? clojure.lang.ExceptionInfo (montalivet/parse-fragment nil)))
    (is (thrown? clojure.lang.ExceptionInfo
                 (montalivet/parse-fragment (File. "x.html"))))))

(deftest body-html-test
  (testing "without pretty print the markup is untouched"
    (is (= "<p>hi</p>"
           (-> (montalivet/parse "<p>hi</p>" {:pretty-print false})
               montalivet/body-html))))
  (testing "html fragments are wrapped into a body"
    (is (= "<b>a</b><i>b</i>"
           (-> (montalivet/parse "<b>a</b><i>b</i>" {:pretty-print false})
               montalivet/body-html)))))

(deftest escape-html-test
  (testing "special characters are escaped"
    (is (= "&lt;b&gt;a &amp; b&lt;/b&gt;"
           (montalivet/escape-html "<b>a & b</b>"))))
  (testing "plain text is unchanged"
    (is (= "hello" (montalivet/escape-html "hello"))))
  (testing "non-breaking space is escaped according to the escape mode"
    (is (= "a&nbsp;b" (montalivet/escape-html "a b" {:escape-mode :base})))
    (is (= "a&nbsp;b" (montalivet/escape-html "a b" {:escape-mode :extended})))
    (is (= "a&#xa0;b" (montalivet/escape-html "a b" {:escape-mode :xhtml}))))
  (testing "non-ASCII text is kept as is with the default UTF-8 charset"
    (is (= "café" (montalivet/escape-html "café" {:escape-mode :extended}))))
  (testing "nil gives nil, and an empty string stays empty"
    (is (nil? (montalivet/escape-html nil)))
    (is (nil? (montalivet/escape-html nil {:escape-mode :xhtml})))
    (is (= "" (montalivet/escape-html "")))))

(deftest unescape-html-test
  (testing "named, decimal and hexadecimal entities are decoded"
    (is (= "a < b & c" (montalivet/unescape-html "a &lt; b &amp; c")))
    (is (= "\u00a92024 \u00a0x" (montalivet/unescape-html "&copy;2024 &nbsp;x")))
    (is (= "AB" (montalivet/unescape-html "&#x41;&#66;"))))
  (testing "unknown entities and plain text are unchanged"
    (is (= "&bogus;" (montalivet/unescape-html "&bogus;")))
    (is (= "hello" (montalivet/unescape-html "hello")))
    (is (= "" (montalivet/unescape-html ""))))
  (testing "nil gives nil"
    (is (nil? (montalivet/unescape-html nil)))
    (is (nil? (montalivet/unescape-html nil {:in-attribute true}))))
  (testing ":in-attribute keeps an entity without ; that is followed by ="
    (is (= "a=1\u00a9=2" (montalivet/unescape-html "a=1&copy=2")))
    (is (= "a=1&copy=2" (montalivet/unescape-html "a=1&copy=2" {:in-attribute true}))))
  (testing "it reverses escape-html"
    (doseq [s    ["<b>a & b</b>" "1 < 2 > 0" "a\u00a0b \"q\" 'x'" "caf\u00e9"]
            mode [:base :xhtml :extended]]
      (is (= s (montalivet/unescape-html (montalivet/escape-html s {:escape-mode mode})))))))

(deftest round-trip-test
  (testing "the original java snippet: parse, no pretty print, escape body"
    (let [doc (montalivet/parse "<p>1 < 2</p>"
                                {:pretty-print false :escape-mode :extended})]
      (is (= "<p>1 &lt; 2</p>" (montalivet/body-html doc)))
      (is (= "&lt;p&gt;1 &amp;lt; 2&lt;/p&gt;"
             (montalivet/escape-html (montalivet/body-html doc)))))))

(def page
  (str "<html><body>"
       "<div id=\"a\" class=\"x y\"><a href=\"/1\" title=\"one\">One</a><a href=\"/2\">Two</a></div>"
       "<p>Hi &amp; bye</p>"
       "</body></html>"))

(deftest select-test
  (let [doc (montalivet/parse page)]
    (testing "returns a vector of the matching elements in document order"
      (let [links (montalivet/select doc "a")]
        (is (vector? links))
        (is (= ["One" "Two"] (map montalivet/text links)))))
    (testing "supports CSS attribute selectors"
      (is (= ["/1" "/2"] (map #(montalivet/attr % :href) (montalivet/select doc "a[href]"))))
      (is (= ["One"] (map montalivet/text (montalivet/select doc "a[title=one]")))))
    (testing "an empty vector when nothing matches"
      (is (= [] (montalivet/select doc "table"))))
    (testing "can search inside an element"
      (let [div (montalivet/select-one doc "div")]
        (is (= ["One"] (map montalivet/text (montalivet/select div "a:first-child"))))
        (is (= ["/1"]
               (->> (montalivet/select div "a:first-child")
                    (map #(montalivet/attr % :href)))))))
    (testing "Expect an exception with an invalid or empty selector"
      (is (thrown? Exception (montalivet/select doc "a[")))
      (is (thrown? Exception (montalivet/select doc ""))))))

(deftest select-one-test
  (let [doc (montalivet/parse page)]
    (testing "returns the first match"
      (is (= "One" (montalivet/text (montalivet/select-one doc "a")))))
    (testing "returns nil when nothing matches"
      (is (nil? (montalivet/select-one doc "table"))))))

(deftest element-readers-test
  (let [doc (montalivet/parse page)
        a   (montalivet/select-one doc "a")
        div (montalivet/select-one doc "div")]
    (testing "text decodes entities"
      (is (= "Hi & bye" (montalivet/text (montalivet/select-one doc "p")))))
    (testing "attr accepts a string or a keyword and gives nil when absent"
      (is (= "one" (montalivet/attr a "title")))
      (is (= "one" (montalivet/attr a :title)))
      (is (nil? (montalivet/attr a :nope))))
    (testing "attrs returns a keyword map"
      (is (= {:id "a" :class "x y"} (montalivet/attrs div)))
      (is (= {} (montalivet/attrs (montalivet/select-one doc "p")))))
    (testing "abs-url resolves against the base URI, and gives nil when it cannot"
      (let [doc               (montalivet/parse (str "<a href=\"/x\">a</a><a>b</a>"
                                                     "<a href=\"https://o.com/y\">c</a><img src=\"i.png\">")
                                                {:base-uri "https://example.com/docs/"})
            [x no-href other] (montalivet/select doc "a")
            img               (montalivet/select-one doc "img")]
        (is (= "https://example.com/x" (montalivet/abs-url x :href)))
        (is (= "https://example.com/x" (montalivet/abs-url x "href")))
        (is (= "https://o.com/y" (montalivet/abs-url other :href)))
        (is (= "https://example.com/docs/i.png" (montalivet/abs-url img :src)))
        (is (nil? (montalivet/abs-url no-href :href)))
        (is (nil? (montalivet/abs-url x :src)))
        (is (nil? (montalivet/abs-url a :href)) "relative link and no base URI")
        (is (= ["https://example.com/x" "https://o.com/y"]
               (keep #(montalivet/abs-url % :href) (montalivet/select doc "a")))
            "keep drops the links without a URL")))
    (testing "outer-html includes the element's own tag"
      (is (= "<a href=\"/1\" title=\"one\">One</a>" (montalivet/outer-html a))))))

(deftest own-text-test
  (let [own-text (fn [html query]
                   (-> (montalivet/parse html)
                       (montalivet/select-one query)
                       montalivet/own-text))]
    (testing "skips the text of child elements"
      (is (= "Hello now!" (own-text "<p>Hello <b>there</b> now!</p>" "p"))))
    (testing "decodes entities and collapses whitespace"
      (is (= "a & b" (own-text "<p>  a   &amp;  <b>x</b> b </p>" "p"))))
    (testing "an empty string when the element has no text of its own"
      (is (= "" (own-text "<p><b>Hi</b></p>" "p")))
      (is (= "" (own-text "<p></p>" "p"))))
    (testing "skips a script or style inside the element"
      (is (= "Price: $20"
             (own-text "<div>Price: <script>var x = 1;</script>$20</div>" "div")))
      (is (= "Price: $20"
             (own-text "<div>Price: <style>b { color: red }</style>$20</div>" "div"))))
    (testing "a script or style has no text of its own, its contents are data"
      (is (= "" (own-text "<script>var x = 1;</script>" "script")))
      (is (= "" (own-text "<style>b { color: red }</style>" "style"))))))

(deftest whole-text-test
  (let [whole-text (fn [html query]
                     (-> (montalivet/parse html)
                         (montalivet/select-one query)
                         montalivet/whole-text))]
    (testing "a br becomes a newline"
      (is (= "12 Main St\nParis" (whole-text "<p>12 Main St<br>Paris</p>" "p"))))
    (testing "keeps whitespace, decodes entities and includes the children"
      (is (= "  a   &  x b " (whole-text "<p>  a   &amp;  <b>x</b> b </p>" "p"))))
    (testing "an empty element gives an empty string"
      (is (= "" (whole-text "<p></p>" "p"))))
    (testing "skips the contents of script and style"
      (is (= "ab" (whole-text "<div>a<script>var x = 1;</script>b</div>" "div")))
      (is (= "" (whole-text "<style>b { color: red }</style>" "style"))))))

(deftest raw-text-test
  (let [raw-text (fn [html query & [opts]]
                   (-> (montalivet/parse html (or opts {}))
                       (montalivet/select-one query)
                       montalivet/raw-text))]
    (testing "keeps whitespace and escaping, and skips child elements"
      (is (= "  a   &amp;   b " (raw-text "<p>  a   &amp;  <b>x</b> b </p>" "p"))))
    (testing "quotes are left alone"
      (is (= "say \"hi\" &lt;b&gt;" (raw-text "<p>say \"hi\" &lt;b&gt;</p>" "p"))))
    (testing "entities are written again, following :escape-mode"
      (is (= "&amp;" (raw-text "<p>&#38;</p>" "p")))
      (is (= "\u00a9" (raw-text "<p>&copy;</p>" "p")))
      (is (= "a&nbsp;b" (raw-text "<p>a&nbsp;b</p>" "p")))
      (is (= "a&#xa0;b" (raw-text "<p>a&nbsp;b</p>" "p" {:escape-mode :xhtml}))))
    (testing "escapes like inner-html"
      (doseq [mode [:base :xhtml :extended]]
        (let [p (-> (montalivet/parse "<p>a&nbsp;&lt;&copy; &quot;&eacute;&amp;</p>"
                                      {:escape-mode mode :pretty-print false})
                    (montalivet/select-one "p"))]
          (is (= (montalivet/inner-html p) (montalivet/raw-text p)) mode))))
    (testing "an empty string when the element has no text of its own"
      (is (= "" (raw-text "<p><b>Hi</b></p>" "p")))
      (is (= "" (raw-text "<script>var x = 1;</script>" "script")))
      (is (= "" (raw-text "<style>b { color: red }</style>" "style"))))
    (testing "does not change the document"
      (let [doc    (montalivet/parse "<div>  a <p>b</p> c </div>")
            before (montalivet/outer-html doc)]
        (montalivet/raw-text (montalivet/select-one doc "div"))
        (is (= before (montalivet/outer-html doc)))))))

(deftest data-test
  (let [data (fn [html query]
               (-> (montalivet/parse html)
                   (montalivet/select-one query)
                   montalivet/data))]
    (testing "the contents of a script or style, unchanged"
      (is (= "\n if (a < b && c) {}\n"
             (data "<script>\n if (a < b && c) {}\n</script>" "script")))
      (is (= "a > b { color: red }"
             (data "<style>a > b { color: red }</style>" "style")))
      (is (= "{\"a\": \"x &amp; y\"}"
             (data "<script type=\"application/ld+json\">{\"a\": \"x &amp; y\"}</script>"
                   "script"))
          "entities are not decoded"))
    (testing "on another element, the scripts, styles and comments inside it"
      (is (= "var x;b {} note "
             (data "<div>a<script>var x;</script><p><style>b {}</style></p><!-- note --></div>"
                   "div"))))
    (testing "an empty string when there is no data"
      (is (= "" (data "<p>Hi</p>" "p")))
      (is (= "" (data "<script src=\"a.js\"></script>" "script"))))))

(deftest title-test
  (testing "decodes entities and normalises whitespace"
    (is (= "A & B"
           (montalivet/title (montalivet/parse "<title>  A &amp;\n  B </title><p>x</p>")))))
  (testing "nil when the title is absent or empty"
    (is (nil? (montalivet/title (montalivet/parse "<p>x</p>"))))
    (is (nil? (montalivet/title (montalivet/parse "<title> </title>")))))
  (testing "the title of an svg is not the title of the document"
    (is (nil? (montalivet/title (montalivet/parse "<svg><title>Icon</title></svg>"))))))

(deftest tag-and-class-readers-test
  (let [el (fn [html query]
             (montalivet/select-one (montalivet/parse html) query))]
    (testing "tag-name is a lowercase keyword"
      (is (= :div (montalivet/tag-name (el "<DIV>x</DIV>" "div"))))
      (is (= :my-tag (montalivet/tag-name (el "<my-tag>x</my-tag>" "my-tag"))))
      (is (= [:h1 :p] (map montalivet/tag-name
                           (montalivet/select (montalivet/parse "<h1>a</h1><p>b</p>") "h1, p")))))
    (testing "classes is a set of strings"
      (is (= #{"x" "Big"} (montalivet/classes (el "<p class=\" x  Big\n x \">a</p>" "p"))))
      (is (set? (montalivet/classes (el "<p class=\"x\">a</p>" "p")))))
    (testing "classes is an empty set when there are none"
      (is (= #{} (montalivet/classes (el "<p>a</p>" "p"))))
      (is (= #{} (montalivet/classes (el "<p class=\"\">a</p>" "p")))))
    (testing "has-class? takes a string or a keyword, in any case"
      (let [p (el "<p class=\"x Big\">a</p>" "p")]
        (is (true? (montalivet/has-class? p "x")))
        (is (true? (montalivet/has-class? p :x)))
        (is (true? (montalivet/has-class? p "big")))
        (is (false? (montalivet/has-class? p "bi")) "only whole names match")
        (is (false? (montalivet/has-class? (el "<p>a</p>" "p") "x")))))
    (testing "id is nil when it is absent or empty"
      (is (= "a" (montalivet/id (el "<p id=\"a\">x</p>" "p"))))
      (is (nil? (montalivet/id (el "<p>x</p>" "p"))))
      (is (nil? (montalivet/id (el "<p id=\"\">x</p>" "p")))))))

(deftest inner-html-test
  (let [doc (montalivet/parse "<div><b>A</b> &amp; <i>B</i></div><p></p>")]
    (testing "the contents without the element's own tag"
      (is (= "<b>A</b> &amp; <i>B</i>"
             (montalivet/inner-html (montalivet/select-one doc "div")))))
    (testing "an empty element gives an empty string"
      (is (= "" (montalivet/inner-html (montalivet/select-one doc "p")))))
    (testing "the body gives the same markup as body-html"
      (is (= (montalivet/body-html doc)
             (montalivet/inner-html (montalivet/select-one doc "body")))))
    (testing "a Document gives the whole document"
      (is (= (montalivet/outer-html doc) (montalivet/inner-html doc)))))
  (testing "script contents are not escaped"
    (is (= "if (a < b && c) {}"
           (-> (montalivet/parse "<script>if (a < b && c) {}</script>")
               (montalivet/select-one "script")
               montalivet/inner-html))))
  (testing "follows the :pretty-print option of parse"
    (is (= "<p>a</p><p>b</p>"
           (-> (montalivet/parse "<div><p>a</p><p>b</p></div>" {:pretty-print false})
               (montalivet/select-one "div")
               montalivet/inner-html)))))

(deftest base-uri-test
  (let [html "<p><a href=\"y\">y</a></p>"]
    (testing "nil when the document has no base URI"
      (is (nil? (montalivet/base-uri (montalivet/parse html))))
      (is (nil? (montalivet/base-uri (montalivet/parse-fragment html))))
      (is (nil? (montalivet/base-uri (montalivet/parse (ByteArrayInputStream. (.getBytes html "UTF-8")))))))
    (testing "the :base-uri option of parse and parse-fragment"
      (is (= "https://example.com/"
             (montalivet/base-uri (montalivet/parse html {:base-uri "https://example.com/"}))))
      (is (= "https://example.com/f/"
             (montalivet/base-uri (montalivet/parse-fragment html {:base-uri "https://example.com/f/"})))))
    (testing "an element has the base URI of its document"
      (is (= "https://example.com/"
             (-> (montalivet/parse html {:base-uri "https://example.com/"})
                 (montalivet/select-one "a")
                 montalivet/base-uri))))
    (testing "a File or a Path without :base-uri gives the file: URL of the file"
      (let [f   (temp-html html "UTF-8")
            url (str (.toUri (.toPath f)))]
        (is (str/starts-with? url "file:///"))
        (is (= url (montalivet/base-uri (montalivet/parse f))))
        (is (= url (montalivet/base-uri (montalivet/parse (.toPath f)))))
        (is (= "https://example.com/"
               (montalivet/base-uri (montalivet/parse f {:base-uri "https://example.com/"})))))))
  (testing "relative links of a File or a Path resolve to file: URLs"
    (let [f    (temp-html (str "<a href=\"b.html\">b</a><a href=\"/about\">about</a>"
                               "<a href=\"https://o.com/\">o</a>")
                          "UTF-8")
          b    (str (.toURL (.toUri (.resolveSibling (.toPath f) "b.html"))))
          urls (fn [input opts]
                 (mapv #(montalivet/abs-url % :href)
                       (montalivet/select (montalivet/parse input opts) "a")))]
      (is (= [b "file:/about" "https://o.com/"] (urls f {})))
      (is (= [b "file:/about" "https://o.com/"] (urls (.toPath f) {})))
      (is (= [nil nil "https://o.com/"] (urls f {:base-uri ""}))
          "an empty :base-uri turns it off")))
  (testing "a <base href> tag replaces it, and abs-url follows it"
    (let [doc (montalivet/parse (str "<html><head><base href=\"https://b.com/x/\"></head>"
                                     "<body><a href=\"y\">y</a></body></html>"))]
      (is (= "https://b.com/x/" (montalivet/base-uri doc)))
      (is (= "https://b.com/x/y" (montalivet/abs-url (montalivet/select-one doc "a") :href)))))
  (testing "a relative <base href> is resolved against :base-uri"
    (is (= "https://example.com/x/"
           (montalivet/base-uri
             (montalivet/parse "<html><head><base href=\"/x/\"></head><body></body></html>"
                               {:base-uri "https://example.com/a/"}))))))

(deftest clean-test
  (testing "scripts and event handlers are removed with the default :basic safelist"
    (is (= "<p>Hi <b>there</b></p>"
           (montalivet/clean "<p onclick=\"x()\">Hi <script>alert(1)</script><b>there</b></p>"))))
  (testing "javascript: links lose their href"
    (is (= "<a rel=\"nofollow\">l</a>"
           (montalivet/clean "<a href=\"javascript:alert(1)\">l</a>"
                             {:base-uri "https://example.com/"}))))
  (testing ":none keeps only the text"
    (is (= "x" (montalivet/clean "<section class=\"c\"><b>x</b></section>" {:safelist :none}))))
  (testing "relative links are resolved against :base-uri"
    (is (= "<a href=\"https://example.com/a\">l</a>"
           (montalivet/clean "<a href=\"/a\">l</a>" {:base-uri "https://example.com/"}))))
  (testing "relative links can be preserved when a :base-uri is given"
    (is (= "<a href=\"/a\">l</a>"
           (montalivet/clean "<a href=\"/a\">l</a>"
                             {:base-uri "https://example.com/" :preserve-relative-links true}))))
  (testing "extra tags and attributes can be allowed"
    (is (= "<section class=\"c\"><b>x</b></section>"
           (montalivet/clean "<section class=\"c\"><b>x</b></section>"
                             {:add-tags [:section] :add-attributes {:section [:class]}})))
    (is (= "<p class=\"k\">x</p>"
           (montalivet/clean "<p class=\"k\">x</p>" {:add-attributes {:all [:class]}}))))
  (testing "tags and attributes can be removed"
    (is (= "x" (montalivet/clean "<b>x</b>" {:remove-tags [:b]})))
    (is (= "<a rel=\"nofollow\">l</a>"
           (montalivet/clean "<a href=\"https://example.com/\">l</a>"
                             {:remove-attributes {:a [:href]}}))))
  (testing "pretty-print is off by default and can be enabled"
    (is (= "<p>x</p>" (montalivet/clean "<p>x</p>")))
    (is (string? (montalivet/clean "<div><p>x</p></div>" {:safelist :relaxed :pretty-print true}))))
  (testing "an unknown safelist is rejected"
    (is (thrown? clojure.lang.ExceptionInfo
                 (montalivet/clean "<p>x</p>" {:safelist :nope}))))
  (testing "empty elements are kept by default"
    (is (= "<p>x</p><p></p><i></i>" (montalivet/clean "<p>x</p><p></p><i></i>"))))
  (testing ":remove-empty removes elements with no content"
    (is (= "<p>x</p>"
           (montalivet/clean "<p>x</p><p></p><p>  </p><p>&nbsp;</p><i></i>"
                             {:remove-empty true}))))
  (testing ":remove-empty removes parents left empty by the removal"
    (is (= "<p>x</p>"
           (montalivet/clean "<p>x<i></i></p><p><b><i>&nbsp;</i></b></p>"
                             {:remove-empty true}))))
  (testing ":remove-empty keeps the space of a whitespace-only inline element"
    (is (= "<p>Roland Barthes</p>"
           (montalivet/clean "<p>Roland<b> </b>Barthes</p>" {:remove-empty true})))
    (is (= "<p>Roland&nbsp;Barthes</p>"
           (montalivet/clean "<p>Roland<span><i>&nbsp;</i></span>Barthes</p>"
                             {:remove-empty true}))))
  (testing ":remove-empty keeps void elements and what holds them"
    (is (= "<p>a<br>b</p><p><br></p><p><img src=\"https://example.com/a.png\"></p>"
           (montalivet/clean "<p>a<br>b</p><p><br></p><p><img src=\"https://example.com/a.png\"></p>"
                             {:safelist :basic-with-images :remove-empty true}))))
  (testing ":remove-empty keeps empty table cells"
    (is (= "<table><tbody><tr><td></td><td>x</td></tr></tbody></table>"
           (montalivet/clean "<table><tr><td></td><td>x</td></tr></table>"
                             {:safelist :relaxed :remove-empty true}))))
  (testing ":remove-empty removes a <br> at the end of a block with content"
    (is (= "<p>a</p>" (montalivet/clean "<p>a<br></p>" {:remove-empty true})))
    (is (= "<p>a</p>" (montalivet/clean "<p>a<br><br></p>" {:remove-empty true})))
    (testing "and leaves the whitespace around it to :collapse-whitespace"
      (is (= "<p>a\n </p>" (montalivet/clean "<p>a<br>\n </p>" {:remove-empty true})))
      (is (= "<p>a </p>" (montalivet/clean "<p>a<b><i><br> </i></b></p>" {:remove-empty true})))
      (is (= "<p>a</p>" (montalivet/clean "<p>a<b><i><br> </i></b></p>"
                                          {:remove-empty true :collapse-whitespace true})))))
  (testing ":remove-empty keeps a <br> that shows"
    (is (= "<p>a<br>b</p>" (montalivet/clean "<p>a<br>b</p>" {:remove-empty true})))
    (is (= "<p>a<br>&nbsp;</p>" (montalivet/clean "<p>a<br>&nbsp;</p>" {:remove-empty true})))
    (is (= "<p><br></p>" (montalivet/clean "<p><br></p>" {:remove-empty true})))
    (is (= "<p><br><br></p>" (montalivet/clean "<p><br><br></p>" {:remove-empty true})))
    (is (= "<p>a<br></p>" (montalivet/clean "<p>a<br></p>"))))
  (testing ":remove-empty does not double a space that is already there"
    (is (= "<p>Hello <i>x</i></p>"
           (montalivet/clean "<p>Hello <b> </b><i>x</i></p>" {:remove-empty true})))
    (is (= "<p><i>x</i> world</p>"
           (montalivet/clean "<p><i>x</i><b> </b> world</p>" {:remove-empty true}))))
  (testing "whitespace is kept as it is by default"
    (is (= "<p> a  b </p>" (montalivet/clean "<p> a  b </p>"))))
  (testing ":collapse-whitespace collapses runs of whitespace into one space"
    (is (= "<p>a b<span> </span>c</p>"
           (montalivet/clean "<p>a  \n\t b<span>  </span>c</p>" {:collapse-whitespace true}))))
  (testing ":collapse-whitespace drops a space that follows another, across tags"
    (is (= "<p>Hello <i>x</i> world</p>"
           (montalivet/clean "<p>Hello <i> x</i> world</p>" {:collapse-whitespace true})))
    (is (= "<p><b>a </b>b</p>"
           (montalivet/clean "<p><b>a </b> b</p>" {:collapse-whitespace true}))))
  (testing ":collapse-whitespace trims block edges and around <br>, and drops space between blocks"
    (is (= "<p>a</p><p>b<br>c</p>"
           (montalivet/clean "\n<p>  a  </p>\n  <p>b <br> c</p>\n" {:collapse-whitespace true}))))
  (testing ":collapse-whitespace keeps &nbsp; and the text of <pre>"
    (is (= "<p>a&nbsp; b</p><pre>  x\n   y </pre>"
           (montalivet/clean "<p>a&nbsp;  b</p><pre>  x\n   y </pre>" {:collapse-whitespace true}))))
  (testing ":collapse-whitespace keeps the space after an image"
    (is (= "<p><img src=\"https://example.com/a.png\"> caption</p>"
           (montalivet/clean "<p><img src=\"https://example.com/a.png\">  caption</p>"
                             {:safelist :basic-with-images :collapse-whitespace true}))))
  (testing "empty input gives an empty string"
    (is (= "" (montalivet/clean "")))))

(deftest clean-preset-dirty-html-from-word-test
  (testing "Word HTML: :remove-tags [:span] and :remove-empty leave plain paragraphs"
    (is (= "<p>Hello <i>clean html</i></p>"
           (montalivet/clean (str "<p><meta content=\"Word.Document\" name=\"ProgId\">"
                                  "<span><!--[if gte mso 9]><xml><w:WordDocument/></xml><![endif]--></span></p>"
                                  "<p class=\"MsoNormal\"><span lang=\"ES\" style=\"font-size:11pt\">"
                                  "Hello <i style=\"\">clean html</i></span><span><o:p></o:p></span></p>"
                                  "<p class=\"MsoNormal\"><span><o:p>&nbsp;</o:p></span></p>")
                             {:remove-tags [:span] :remove-empty true}))))
  (testing ":preset :word is :remove-tags [:span], :remove-empty and :collapse-whitespace"
    (let [word "<p class=\"MsoNormal\"><span lang=\"ES\">Hello <span> </span><i>clean html</i></span><i><o:p></o:p></i></p><p><span><o:p>&nbsp;</o:p></span></p>"]
      (is (= "<p>Hello <i>clean html</i></p>" (montalivet/clean word {:preset :word})))
      (is (= (montalivet/clean word {:remove-tags [:span] :remove-empty true :collapse-whitespace true})
             (montalivet/clean word {:preset :word})))))
  (testing "Word HTML is indented with newlines, which :preset :word collapses"
    (is (= "<p>Hello <i>clean html</i></p><p>Bye</p>"
           (montalivet/clean "\n  <p class=\"MsoNormal\">\n    <span>Hello\n      </span>\n    <i>clean   html</i>\n  </p>\n  <p>Bye </p>\n"
                             {:preset :word}))))
  (let [word (str "<p class=\"MsoNormal\"><span lang=\"ES\">Hola <i></i></span><o:p></o:p></p>"
                  "<p class=\"MsoNormal\"><span><o:p>&nbsp;</o:p></span></p>")]
    (testing ":preset :word drops an empty inline element and the space before it"
      (is (= "<p>Hola</p>" (montalivet/clean word {:preset :word})))
      (is (= "<p>Hola mundo</p>"
             (montalivet/clean "<p class=\"MsoNormal\"><span lang=\"ES\">Hola <i></i> mundo</span></p>"
                               {:preset :word}))))
    (testing "options passed with a preset replace its values"
      (is (= "<p>Hola </p>"
             (montalivet/clean word {:preset :word :collapse-whitespace false})))
      (is (= "<p>Hola<i></i></p><p>&nbsp;</p>"
             (montalivet/clean word {:preset :word :remove-empty false})))
      (is (= "<p>Hola <i></i></p><p>&nbsp;</p>"
             (montalivet/clean word {:preset :word :collapse-whitespace false :remove-empty false})))))
  (testing "tags passed with a preset add to its tags"
    (is (= "<p>a b</p>"
           (montalivet/clean "<p><span>a</span> <i>b</i></p>" {:preset :word :remove-tags [:i]}))))
  (testing ":preset :word leaves a plain paragraph when Word ends it with a nested <br>"
    (let [word (str "<p class=\"MsoPlainText\"><span style=\"font-size: small;\">"
                    "<span lang=\"ES-TRAD\" style=\"font-family: \" trebuchet=\"\">"
                    "Two different kinds of trouble, ain't it, one you end up dead, the other dead and in hell."
                    "</span></span><span style=\"font-size: small;\">"
                    "<span lang=\"ES-TRAD\" style=\"font-family: \" trebuchet=\"\"><br />\n</span></span></p>")
          out  (montalivet/clean word {:preset :word})]
      (is (= "<p>Two different kinds of trouble, ain't it, one you end up dead, the other dead and in hell.</p>"
             out))
      (is (empty? (montalivet/select (montalivet/parse-fragment out) "p *"))
          "the paragraph has no nested tags")))
  (testing "an unknown preset is rejected"
    (is (thrown? clojure.lang.ExceptionInfo
                 (montalivet/clean "<p>x</p>" {:preset :nope})))))

(deftest valid?-test
  (testing "markup allowed by the default :basic safelist is valid"
    (is (true? (montalivet/valid? "<p>Hi <b>there</b></p>")))
    (is (true? (montalivet/valid? "<a href=\"https://example.com/\">l</a>")))
    (is (true? (montalivet/valid? "plain text")))
    (is (true? (montalivet/valid? ""))))
  (testing "anything clean would remove is not valid"
    (is (false? (montalivet/valid? "<p onclick=\"x()\">Hi</p>")))
    (is (false? (montalivet/valid? "<script>alert(1)</script>")))
    (is (false? (montalivet/valid? "<a href=\"javascript:alert(1)\">l</a>")))
    (is (false? (montalivet/valid? "<section>x</section>"))))
  (testing "a full document is not valid"
    (is (false? (montalivet/valid? "<html><body><p>x</p></body></html>"))))
  (testing "relative links are only valid with :preserve-relative-links"
    (is (false? (montalivet/valid? "<a href=\"/a\">l</a>")))
    (is (true? (montalivet/valid? "<a href=\"/a\">l</a>" {:preserve-relative-links true}))))
  (testing "it takes the safelist options of clean"
    (is (false? (montalivet/valid? "<b>x</b>" {:safelist :none})))
    (is (true? (montalivet/valid? "<section class=\"c\">x</section>"
                                  {:add-tags [:section] :add-attributes {:section [:class]}})))
    (is (false? (montalivet/valid? "<b>x</b>" {:remove-tags [:b]})))
    (is (thrown? clojure.lang.ExceptionInfo (montalivet/valid? "x" {:safelist :nope}))))
  (testing "the output of clean is valid with the same options"
    (let [html "<p onclick=\"x()\">Hi <script>1</script><a href=\"https://e.com/\">l</a></p>"]
      (is (false? (montalivet/valid? html)))
      (is (true? (montalivet/valid? (montalivet/clean html)))))))