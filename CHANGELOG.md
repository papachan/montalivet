## Changelog

This is a history of changes to [montalivet](https://github.com/papachan/montalivet).

#### 0.1.6 - 2026-12-25

* Added `inner-html`, which returns the markup inside an element, without
  the element's own tag.
* Added `own-text`, which returns the text directly inside an element,
  without the text of its child elements.
* Added `whole-text`, which returns the text of an element and its children
  with whitespace kept, and each `<br>` as a newline.
* Added `raw-text`, which returns the text directly inside an element with
  whitespace kept and special characters escaped.
* Added `data`, which returns the contents of a `<script>` or `<style>`
  element.
* Added `title`, which returns the title of a document, or `nil` when it has
  none.
* Added `tag-name`, `classes`, `has-class?` and `id`, which read the tag
  name, the class names and the id of an element.
* `escape-html` and `unescape-html` now return nil when given nil.
  `escape-html` used to return `""`, and `unescape-html` used to throw.
* **Changed:** without `:base-uri`, `parse` now uses the `file:` URL of a
  `File` or a `Path` as its base URI, such as `file:///home/me/page.html`. It
  used to be the plain path, which is not a URL, so `abs-url` returned `nil`
  for relative links. They now resolve to `file:` URLs, and `base-uri` returns
  the URL instead of the path. Pass `:base-uri ""` to have no base URI.

#### 0.1.5 - 2026-11-30

* Added the `:remove-empty` option to `clean`, which also removes the
  elements left with no content after cleaning, such as the empty
  paragraphs of HTML exported from Word. An inline element holding only
  whitespace is unwrapped instead, so the words around it stay apart.
  Table cells are kept.
* Added the `:collapse-whitespace` option to `clean`, which collapses
  whitespace the way a browser renders it. `&nbsp;` and `<pre>` are kept.
* Added the `:preset` option to `clean`, with the `:word` preset for HTML
  exported from Microsoft Word:
  `{:remove-tags [:span] :remove-empty true :collapse-whitespace true}`.

#### 0.1.4 - 2026-11-19

* Added `valid?`, which tells whether an HTML string contains nothing that
  `clean` would remove. It takes the safelist options of `clean`.
* Added `unescape-html`, which decodes HTML entities, with the
  `:in-attribute` option.
* Added `abs-url`, which returns an attribute as an absolute URL, or `nil`
  when it cannot be resolved.
* Added `base-uri`, which returns the base URI of a document or element, or
  `nil` when it has none.

#### 0.1.3 - 2026-11-11

* `parse` now accepts a `java.io.File`, a `java.nio.file.Path` or a
  `java.io.InputStream` as well as a string. Any other input throws an
  `ex-info`.
* Added the `:base-uri` and `:charset` options to `parse`.
* Added `parse-fragment`, which parses a string as a fragment of a document
  body.
* Added `version`, which returns the version of montalivet, and
  `jsoup-version`, which returns the version of jsoup found on the classpath.
* Updated jsoup from 1.23.2 to 1.24.1.

#### 0.1.2 - 2026-10-06

* Added `select` and `select-one`, which find elements of a document with a
  CSS selector.
* Added `text`, `attr`, `attrs` and `outer-html` to read the matched elements.

#### 0.1.1 - 2026-10-05

* Added `clean`, which removes unsafe markup from an HTML string using a jsoup
  safelist. Options: `:safelist` (`:none`, `:simple-text`, `:basic`,
  `:basic-with-images`, `:relaxed`), `:add-tags`, `:remove-tags`,
  `:add-attributes`, `:remove-attributes`, `:base-uri`,
  `:preserve-relative-links`, `:pretty-print` and `:escape-mode`.
* Updated jsoup from 1.18.1 to 1.23.2. The output of `clean` can differ
  between jsoup versions. For example, the `rel="nofollow"` attribute is no
  longer added to links that keep a valid `href`.

#### 0.1.0 - 2026-10-02

* First release: a Clojure wrapper around [jsoup](https://jsoup.org/).
* Added `parse`, which parses an HTML string into a jsoup `Document`, with the
  `:pretty-print` and `:escape-mode` (`:base`, `:xhtml`, `:extended`) options.
* Added `body-html`, which returns the inner HTML of a document body.
* Added `escape-html`, which escapes a string for use as HTML text.
