"""Builds the KF8 (AZW3) test fixtures next to this file.

Writes a small EPUB (three chapters, one long enough that Calibre splits it
into several KF8 fragments, a nested table of contents, one PNG image), then
converts it with Calibre's ebook-convert:

    python make_kf8_fixtures.py "C:/path/to/ebook-convert.exe"

Outputs: kf8-sample.azw3 (pure KF8) and kf8-joint.mobi (MOBI6 + KF8).
The text is original filler written for these tests.
"""
import os
import struct
import subprocess
import sys
import tempfile
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))

def red_png(size=16):
    def chunk(kind, data):
        return (struct.pack(">I", len(data)) + kind + data
                + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF))
    rows = b"".join(b"\x00" + b"\xff\x00\x00" * size for _ in range(size))
    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(rows))
            + chunk(b"IEND", b""))


PNG = red_png()

LONG_PARAGRAPHS = "\n".join(
    f"<p>Paragraph {n} of the long chapter keeps the lantern lit while the "
    f"forge cools; the smith counts hammer strokes and the fable grows by one more line.</p>"
    for n in range(1, 241)
)

CHAPTERS = [
    ("ch1.xhtml", "Chapter One: The Forge",
     '<h1 id="c1">Chapter One: The Forge</h1>\n'
     '<p>The first chapter opens at the anvil, where sparks write the opening line.</p>\n'
     '<p><img src="images/red.png" alt="A red square"/></p>\n'
     '<h2 id="c1s1">The Bellows</h2>\n<p>Air rushes in and the coals glow orange.</p>'),
    ("ch2.xhtml", "Chapter Two: The Long Night",
     '<h1 id="c2">Chapter Two: The Long Night</h1>\n' + LONG_PARAGRAPHS +
     '\n<p id="c2end">The long night ends with café au lait and the word naïve.</p>'),
    ("ch3.xhtml", "Chapter Three: The Fable",
     '<h1 id="c3">Chapter Three: The Fable</h1>\n<p>The last chapter closes the book quietly.</p>'),
]


def xhtml(title, body):
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<html xmlns="http://www.w3.org/1999/xhtml"><head><title>'
        + title + '</title></head><body>\n' + body + '\n</body></html>'
    )


def build_epub(path):
    manifest = "".join(
        f'<item id="c{i}" href="{href}" media-type="application/xhtml+xml"/>'
        for i, (href, _, _) in enumerate(CHAPTERS)
    )
    spine = "".join(f'<itemref idref="c{i}"/>' for i in range(len(CHAPTERS)))
    nav_points = (
        '<navPoint id="n1" playOrder="1"><navLabel><text>Chapter One: The Forge</text></navLabel>'
        '<content src="ch1.xhtml"/>'
        '<navPoint id="n1a" playOrder="2"><navLabel><text>The Bellows</text></navLabel>'
        '<content src="ch1.xhtml#c1s1"/></navPoint></navPoint>'
        '<navPoint id="n2" playOrder="3"><navLabel><text>Chapter Two: The Long Night</text></navLabel>'
        '<content src="ch2.xhtml"/></navPoint>'
        '<navPoint id="n3" playOrder="4"><navLabel><text>Chapter Three: The Fable</text></navLabel>'
        '<content src="ch3.xhtml"/></navPoint>'
    )
    with zipfile.ZipFile(path, "w") as z:
        z.writestr(zipfile.ZipInfo("mimetype"), "application/epub+zip")
        z.writestr("META-INF/container.xml",
                   '<?xml version="1.0"?><container version="1.0" '
                   'xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles>'
                   '<rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>'
                   '</rootfiles></container>')
        z.writestr("OEBPS/content.opf",
                   '<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="2.0" '
                   'unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">'
                   '<dc:title>Forge Fixture</dc:title><dc:creator>Test Author</dc:creator>'
                   '<dc:language>en</dc:language><dc:identifier id="id">forge-kf8-fixture</dc:identifier>'
                   '</metadata><manifest>' + manifest +
                   '<item id="img" href="images/red.png" media-type="image/png"/>'
                   '<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>'
                   '</manifest><spine toc="ncx">' + spine + '</spine></package>')
        z.writestr("OEBPS/toc.ncx",
                   '<?xml version="1.0"?><ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">'
                   '<head/><docTitle><text>Forge Fixture</text></docTitle><navMap>' + nav_points +
                   '</navMap></ncx>')
        for href, title, body in CHAPTERS:
            z.writestr("OEBPS/" + href, xhtml(title, body))
        z.writestr("OEBPS/images/red.png", PNG)


def main():
    converter = sys.argv[1]
    with tempfile.TemporaryDirectory() as work:
        epub = os.path.join(work, "kf8-sample.epub")
        build_epub(epub)
        for out, extra in (("kf8-sample.azw3", []), ("kf8-joint.mobi", ["--mobi-file-type", "both"])):
            subprocess.run([converter, epub, os.path.join(HERE, out), "--no-inline-toc", *extra], check=True)


if __name__ == "__main__":
    main()
