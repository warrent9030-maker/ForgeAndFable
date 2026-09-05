Add-Type -AssemblyName System.IO.Compression
$epubPath = Join-Path $env:TEMP 'ForgeQA.epub'
$epubStream = [System.IO.File]::Open($epubPath,[System.IO.FileMode]::Create)
$zip = [System.IO.Compression.ZipArchive]::new($epubStream,[System.IO.Compression.ZipArchiveMode]::Create)
function Add-EpubEntry([string]$Name,[string]$Content) {
 $entry = $zip.CreateEntry($Name,[System.IO.Compression.CompressionLevel]::NoCompression)
 $writer = [System.IO.StreamWriter]::new($entry.Open(),[System.Text.UTF8Encoding]::new($false))
 $writer.Write($Content)
 $writer.Dispose()
}
Add-EpubEntry 'mimetype' 'application/epub+zip'
Add-EpubEntry 'META-INF/container.xml' '<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/package.opf" media-type="application/oebps-package+xml"/></rootfiles></container>'
Add-EpubEntry 'OEBPS/package.opf' '<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="bookid">urn:uuid:forge-qa-20260905</dc:identifier><dc:title>Forge QA Reader Test</dc:title><dc:creator>Forge QA</dc:creator><dc:language>en</dc:language><meta property="dcterms:modified">2026-09-05T12:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="one" href="one.xhtml" media-type="application/xhtml+xml"/><item id="two" href="two.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="one"/><itemref idref="two"/></spine></package>'
Add-EpubEntry 'OEBPS/nav.xhtml' '<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol><li><a href="one.xhtml">First Chapter</a></li><li><a href="two.xhtml">Second Chapter</a></li></ol></nav></body></html>'
foreach ($chapter in @('one','two')) {
 $paragraphs = (1..30 | ForEach-Object { "<p>Test paragraph $_ in chapter $chapter. A small lantern lit the quiet library. The reader opened a book and followed the story across the page. This original fixture checks text rendering, page navigation, font settings, bookmarks, and saved reading progress.</p>" }) -join ''
 Add-EpubEntry "OEBPS/$chapter.xhtml" "<html xmlns=`"http://www.w3.org/1999/xhtml`"><head><title>Chapter $chapter</title></head><body><h1>Chapter $chapter</h1>$paragraphs</body></html>"
}
$zip.Dispose()
$epubStream.Dispose()
