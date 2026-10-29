package com.forgeandfable.ui.components

import com.forgeandfable.data.local.entity.HighlightEntity
import com.forgeandfable.domain.reader.EpubTextLocator
import com.forgeandfable.domain.reader.HighlightColor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** A text selection read out of the chapter page: body-text offsets plus the text as the reader saw it. */
data class EpubSelection(val start: Int, val end: Int, val text: String)

/** Parses the result of `forgeReader.capture()`; null when nothing usable is selected. */
internal fun parseEpubSelection(json: String?): EpubSelection? {
    if (json.isNullOrBlank() || json == "null") return null
    val obj = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return null
    val start = obj["start"]?.jsonPrimitive?.intOrNull ?: return null
    val end = obj["end"]?.jsonPrimitive?.intOrNull ?: return null
    val text = (obj["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
    if (start < 0 || end <= start || text.isBlank()) return null
    return EpubSelection(start, end, text)
}

/**
 * Serialises a chapter's highlights for `forgeReader.render()`. Highlights made
 * by selection carry offsets; older ones typed in by hand carry only text and
 * are found by searching for it.
 */
internal fun epubHighlightsJson(highlights: List<HighlightEntity>, chapterIndex: Int): String =
    buildJsonArray {
        highlights
            .filter { it.chapterIndex == chapterIndex && it.selectedText.isNotBlank() }
            .forEach { highlight ->
                val locator = EpubTextLocator.parse(highlight.locator)
                    ?.takeIf { it.chapterIndex == chapterIndex }
                add(
                    buildJsonObject {
                        put("id", highlight.id)
                        put("text", highlight.selectedText)
                        put("fill", HighlightColor.fromId(highlight.color).cssFill)
                        if (locator != null) {
                            put("start", locator.start)
                            put("end", locator.end)
                        }
                    },
                )
            }
    }.toString()

/** Where to scroll once a chapter page is showing, instead of a plain scroll fraction. */
sealed interface EpubScrollTarget {
    fun toJson(): String

    data class Highlight(val id: Long) : EpubScrollTarget {
        override fun toJson() = buildJsonObject {
            put("type", "highlight")
            put("id", id)
        }.toString()
    }

    /** An element id inside the chapter, from a table-of-contents link. */
    data class Anchor(val id: String) : EpubScrollTarget {
        override fun toJson() = buildJsonObject {
            put("type", "anchor")
            put("id", id)
        }.toString()
    }

    /** The [ordinal]-th match of [query] in the chapter, from a search result. */
    data class TextMatch(val query: String, val ordinal: Int) : EpubScrollTarget {
        override fun toJson() = buildJsonObject {
            put("type", "match")
            put("query", query)
            put("ordinal", ordinal)
        }.toString()
    }
}

/** The sentence being read aloud, for `forgeReader.showSpeaking()`; null clears the mark. */
internal fun epubSpeakingJson(start: Int, end: Int, text: String): String =
    buildJsonObject {
        put("id", 0)
        put("start", start)
        put("end", end)
        put("text", text)
    }.toString()

/** Name the page script uses to call back into the app. */
internal const val EPUB_BRIDGE_NAME = "ForgeReaderBridge"

/**
 * The reader's own page script, injected with a per-WebView nonce. The page's
 * Content-Security-Policy only allows scripts carrying that nonce, so book
 * markup cannot run script even if something slips past [sanitizeEpubHtml].
 *
 * Offsets are positions in the concatenated text nodes of `<body>`, which is
 * what `Range.toString()` measures, so they ignore layout and stay put when the
 * reader changes font size, margins or theme. Highlight marks only wrap text
 * nodes, so they never move those offsets either.
 */
internal val EPUB_READER_SCRIPT = """
(function () {
  'use strict';
  var bridge = window.$EPUB_BRIDGE_NAME;

  function textNodes() {
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    var nodes = [];
    while (walker.nextNode()) nodes.push(walker.currentNode);
    return nodes;
  }

  function offsetOf(container, offset) {
    var range = document.createRange();
    range.setStart(document.body, 0);
    range.setEnd(container, offset);
    return range.toString().length;
  }

  function compact(text) { return text.replace(/\s+/g, ''); }

  // Body text with whitespace removed, plus where each kept character sits in the raw text.
  function compactIndex(raw) {
    var chars = [], map = [];
    for (var i = 0; i < raw.length; i++) {
      if (!/\s/.test(raw.charAt(i))) { chars.push(raw.charAt(i)); map.push(i); }
    }
    return { text: chars.join(''), map: map };
  }

  function nearest(haystack, needle, hint) {
    var best = -1, at = haystack.indexOf(needle);
    while (at !== -1) {
      if (best === -1 || Math.abs(at - hint) < Math.abs(best - hint)) best = at;
      at = haystack.indexOf(needle, at + 1);
    }
    return best;
  }

  // Raw [start, end) for a highlight: its own offsets when they still hold its
  // text, otherwise the occurrence of its text nearest where it used to be.
  function resolve(h, raw) {
    if (typeof h.start === 'number' && h.end <= raw.length &&
        compact(raw.slice(h.start, h.end)) === compact(h.text)) {
      return [h.start, h.end];
    }
    var needle = compact(h.text);
    if (!needle) return null;
    var index = compactIndex(raw);
    var hint = typeof h.start === 'number' ? index.map.findIndex(function (r) { return r >= h.start; }) : 0;
    var at = nearest(index.text, needle, Math.max(hint, 0));
    if (at === -1) at = nearest(index.text.toLowerCase(), needle.toLowerCase(), Math.max(hint, 0));
    if (at === -1) return null;
    return [index.map[at], index.map[at + needle.length - 1] + 1];
  }

  // Wraps the text in raw [start, end) in <mark> elements, one per text node.
  function wrap(start, end, decorate) {
    var pos = 0, first = null;
    textNodes().forEach(function (node) {
      var length = node.data.length, nodeStart = pos;
      pos += length;
      var from = Math.max(start, nodeStart) - nodeStart;
      var to = Math.min(end, nodeStart + length) - nodeStart;
      if (to <= from || !node.data.slice(from, to).trim()) return;
      if (from > 0) { node = node.splitText(from); to -= from; }
      if (to < node.data.length) node.splitText(to);
      var mark = document.createElement('mark');
      mark.style.color = 'inherit';
      mark.style.borderRadius = '2px';
      decorate(mark);
      node.parentNode.insertBefore(mark, node);
      mark.appendChild(node);
      if (!first) first = mark;
    });
    return first;
  }

  function highlightMark(h) {
    return function (mark) {
      mark.className = 'ff-hl';
      mark.setAttribute('data-ff-id', String(h.id));
      mark.style.background = h.fill;
    };
  }

  function speakingMark(mark) {
    mark.className = 'ff-tts';
    mark.style.background = 'rgba(128, 128, 128, 0.24)';
  }

  // Marks the sentence being read aloud and keeps it on screen.
  function showSpeaking(sentence) {
    unwrap('mark.ff-tts');
    if (!sentence) return false;
    var span = resolve(sentence, document.body.textContent);
    if (!span) return false;
    var mark = wrap(span[0], span[1], speakingMark);
    if (!mark) return false;
    var rect = mark.getBoundingClientRect();
    if (rect.top < 0 || rect.bottom > window.innerHeight) mark.scrollIntoView({ block: 'center' });
    return true;
  }

  // Body-text offset of the first text at the top of the screen, so read-aloud starts where the reader is.
  function firstVisibleOffset() {
    if (!document.caretRangeFromPoint) return null;
    var left = document.body.getBoundingClientRect().left;
    var xs = [left + 28, window.innerWidth / 2];
    for (var y = 6; y < window.innerHeight; y += 18) {
      for (var i = 0; i < xs.length; i++) {
        var range = document.caretRangeFromPoint(xs[i], y);
        if (range && range.startContainer.nodeType === Node.TEXT_NODE &&
            document.body.contains(range.startContainer)) {
          return offsetOf(range.startContainer, range.startOffset);
        }
      }
    }
    return null;
  }

  function findMark(mark) {
    mark.className = 'ff-find';
    mark.style.background = 'transparent';
    mark.style.outline = '2px solid currentColor';
    mark.style.outlineOffset = '1px';
  }

  function unwrap(selector) {
    var marks = document.querySelectorAll(selector);
    for (var i = 0; i < marks.length; i++) {
      var mark = marks[i], parent = mark.parentNode;
      while (mark.firstChild) parent.insertBefore(mark.firstChild, mark);
      parent.removeChild(mark);
    }
    document.body.normalize();
  }

  // Search folding, matching BookSearch.fold in Kotlin: per character, lower-case,
  // drop combining accents, collapse whitespace. Text inside <style> and
  // <script> is skipped, as the Kotlin side strips those elements.
  function foldedBody() {
    var chars = [], map = [], pos = 0, lastWasSpace = true;
    textNodes().forEach(function (node) {
      var data = node.data, parent = node.parentNode;
      var hidden = parent && /^(STYLE|SCRIPT)$/i.test(parent.nodeName);
      if (!hidden) {
        for (var i = 0; i < data.length; i++) {
          var c = data.charAt(i);
          if (/\s/.test(c)) {
            if (!lastWasSpace) { chars.push(' '); map.push(pos + i); lastWasSpace = true; }
            continue;
          }
          var folded = c.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
          for (var j = 0; j < folded.length; j++) { chars.push(folded.charAt(j)); map.push(pos + i); }
          lastWasSpace = false;
        }
      }
      pos += data.length;
    });
    return { text: chars.join(''), map: map };
  }

  function fold(text) {
    return text.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/\s+/g, ' ').trim();
  }

  // Outlines the ordinal-th match of query (the last one if there are fewer) and scrolls to it.
  function showMatch(query, ordinal) {
    unwrap('mark.ff-find');
    var needle = fold(query);
    if (!needle) return false;
    var body = foldedBody(), found = -1, count = 0;
    var at = body.text.indexOf(needle);
    while (at !== -1) {
      found = at;
      if (count === ordinal) break;
      count++;
      at = body.text.indexOf(needle, at + needle.length);
    }
    if (found === -1) return false;
    var mark = wrap(body.map[found], body.map[found + needle.length - 1] + 1, findMark);
    if (!mark) return false;
    mark.scrollIntoView({ block: 'center' });
    return true;
  }

  function showAnchor(id) {
    var element = document.getElementById(id) || document.getElementsByName(id)[0];
    if (!element) return false;
    element.scrollIntoView({ block: 'start' });
    return true;
  }

  function scrollToHighlight(id) {
    var mark = document.querySelector('mark.ff-hl[data-ff-id="' + String(id) + '"]');
    if (!mark) return false;
    mark.scrollIntoView({ block: 'center' });
    return true;
  }

  window.forgeReader = {
    capture: function () {
      var selection = window.getSelection();
      if (!selection || selection.isCollapsed || selection.rangeCount === 0) return null;
      var range = selection.getRangeAt(0);
      if (!document.body.contains(range.commonAncestorContainer)) return null;
      var start = offsetOf(range.startContainer, range.startOffset);
      var end = offsetOf(range.endContainer, range.endOffset);
      var text = selection.toString();
      if (end <= start || !text.trim()) return null;
      return { start: start, end: end, text: text };
    },
    clearSelection: function () {
      var selection = window.getSelection();
      if (selection) selection.removeAllRanges();
    },
    render: function (highlights) {
      unwrap('mark.ff-hl');
      var raw = document.body.textContent;
      // Longest first, so a shorter highlight inside a longer one ends up as the
      // inner mark: it shows on top and a tap on it reaches it, not its parent.
      highlights
        .map(function (h) { return { h: h, span: resolve(h, raw) }; })
        .filter(function (entry) { return entry.span; })
        .sort(function (a, b) { return (b.span[1] - b.span[0]) - (a.span[1] - a.span[0]); })
        .forEach(function (entry) { wrap(entry.span[0], entry.span[1], highlightMark(entry.h)); });
    },
    showSpeaking: showSpeaking,
    firstVisibleOffset: firstVisibleOffset,
    // Returns whether the target was found; the app falls back to a scroll fraction.
    scrollTo: function (target) {
      if (!target) return false;
      if (target.type === 'highlight') return scrollToHighlight(target.id);
      if (target.type === 'anchor') return showAnchor(target.id);
      if (target.type === 'match') return showMatch(target.query, target.ordinal);
      return false;
    }
  };

  document.addEventListener('click', function (event) {
    if (!bridge) return;
    var selection = window.getSelection();
    if (selection && !selection.isCollapsed) return;
    var target = event.target;
    var mark = target && target.closest ? target.closest('mark.ff-hl') : null;
    if (mark) {
      bridge.onHighlightTapped(mark.getAttribute('data-ff-id'));
      return;
    }
    // A plain tap on the page turns it at the edges or shows or hides the
    // reader's controls; links keep their own tap.
    var link = target && target.closest ? target.closest('a[href]') : null;
    if (!link) bridge.onPageTapped(String(event.clientX / Math.max(1, window.innerWidth)));
  });
})();
""".trimIndent()

/** Content-Security-Policy for chapter pages: our nonce'd script only, no network, no frames. */
internal fun epubContentSecurityPolicy(nonce: String): String =
    "default-src 'none'; " +
        "script-src 'nonce-$nonce'; " +
        "style-src 'unsafe-inline' https://appassets.androidplatform.net; " +
        "img-src https://appassets.androidplatform.net data:; " +
        "font-src https://appassets.androidplatform.net; " +
        "media-src 'none'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'"
