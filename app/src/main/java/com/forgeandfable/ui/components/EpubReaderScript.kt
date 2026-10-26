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

  function wrap(start, end, h) {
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
      mark.className = 'ff-hl';
      mark.setAttribute('data-ff-id', String(h.id));
      mark.style.background = h.fill;
      mark.style.color = 'inherit';
      mark.style.borderRadius = '2px';
      node.parentNode.insertBefore(mark, node);
      mark.appendChild(node);
      if (!first) first = mark;
    });
    return first;
  }

  function clear() {
    var marks = document.querySelectorAll('mark.ff-hl');
    for (var i = 0; i < marks.length; i++) {
      var mark = marks[i], parent = mark.parentNode;
      while (mark.firstChild) parent.insertBefore(mark.firstChild, mark);
      parent.removeChild(mark);
    }
    document.body.normalize();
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
      clear();
      var raw = document.body.textContent;
      // Longest first, so a shorter highlight inside a longer one ends up as the
      // inner mark: it shows on top and a tap on it reaches it, not its parent.
      highlights
        .map(function (h) { return { h: h, span: resolve(h, raw) }; })
        .filter(function (entry) { return entry.span; })
        .sort(function (a, b) { return (b.span[1] - b.span[0]) - (a.span[1] - a.span[0]); })
        .forEach(function (entry) { wrap(entry.span[0], entry.span[1], entry.h); });
    },
    scrollToHighlight: scrollToHighlight
  };

  document.addEventListener('click', function (event) {
    var target = event.target;
    var mark = target && target.closest ? target.closest('mark.ff-hl') : null;
    if (!mark || !bridge) return;
    var selection = window.getSelection();
    if (selection && !selection.isCollapsed) return;
    bridge.onHighlightTapped(mark.getAttribute('data-ff-id'));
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
