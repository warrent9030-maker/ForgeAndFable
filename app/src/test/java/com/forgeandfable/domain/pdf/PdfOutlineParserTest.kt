package com.forgeandfable.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

class PdfOutlineParserTest {
    @Test
    fun readsNestedOutlineWithLiteralHexAndNamedDestinations() {
        val pdf = pdf(
            """
            1 0 obj << /Type /Catalog /Pages 2 0 R /Outlines 5 0 R /Dests << /preface [4 0 R /Fit] >> >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] >> endobj
            4 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] >> endobj
            5 0 obj << /Type /Outlines /First 6 0 R /Last 9 0 R /Count 4 >> endobj
            6 0 obj << /Title (Chapter One) /Parent 5 0 R /Dest [3 0 R /XYZ 0 792 null] /Next 8 0 R /First 7 0 R >> endobj
            7 0 obj << /Title (A Section) /Parent 6 0 R /Dest [3 0 R /Fit] >> endobj
            8 0 obj << /Title <FEFF0043006800610070007400650072002000540077006F> /Parent 5 0 R
                      /A << /S /GoTo /D [4 0 R /Fit] >> /Next 9 0 R >> endobj
            9 0 obj << /Title (Preface) /Parent 5 0 R /Dest /preface >> endobj
            trailer << /Root 1 0 R >>
            %%EOF
            """,
        )

        assertEquals(
            listOf(
                PdfOutlineEntry("Chapter One", pageNumber = 1, depth = 0),
                PdfOutlineEntry("A Section", pageNumber = 1, depth = 1),
                PdfOutlineEntry("Chapter Two", pageNumber = 2, depth = 0),
                PdfOutlineEntry("Preface", pageNumber = 2, depth = 0),
            ),
            PdfOutlineParser.parse(pdf, pageCount = 2),
        )
    }

    @Test
    fun resolvesStringValuedNamedDestinations() {
        val pdf = pdf(
            """
            1 0 obj << /Type /Catalog /Pages 2 0 R /Outlines 5 0 R
                      /Names << /Dests 9 0 R >> >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R >> endobj
            4 0 obj << /Type /Page /Parent 2 0 R >> endobj
            5 0 obj << /Type /Outlines /First 6 0 R /Last 6 0 R /Count 1 >> endobj
            6 0 obj << /Title (Chapter 1) /Parent 5 0 R /Dest (chapter.1) >> endobj
            9 0 obj << /Names [(chapter.1) [4 0 R /Fit]] >> endobj
            trailer << /Root 1 0 R >>
            %%EOF
            """,
        )

        assertEquals(
            listOf(PdfOutlineEntry("Chapter 1", pageNumber = 2)),
            PdfOutlineParser.parse(pdf, pageCount = 2),
        )
    }

    @Test
    fun readsAnOutlineThatLivesInACompressedObjectStream() {
        val objects = listOf(
            5 to "<< /Type /Outlines /First 6 0 R /Last 6 0 R /Count 1 >>",
            6 to "<< /Title (From Object Stream) /Parent 5 0 R /Dest [3 0 R /Fit] >>",
        )
        // An object stream holds "object number, offset" pairs at the start of
        // its data; /First is where the first object's bytes begin.
        var offset = 0
        val pairs = objects.joinToString(" ") { (number, body) ->
            "$number $offset".also { offset += body.length + 1 }
        }
        val payload = (pairs + " " + objects.joinToString(" ") { it.second }).toByteArray(Charsets.ISO_8859_1)
        val first = pairs.length + 1
        val streamData = deflate(payload)

        val out = ByteArrayOutputStream()
        fun write(text: String) = out.write(text.toByteArray(Charsets.ISO_8859_1))
        write("%PDF-1.7\n")
        write("1 0 obj << /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >> endobj\n")
        write("2 0 obj << /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >> endobj\n")
        write("3 0 obj << /Type /Page /Parent 2 0 R >> endobj\n")
        write("4 0 obj << /Type /Page /Parent 2 0 R >> endobj\n")
        write(
            "9 0 obj << /Type /ObjStm /N ${objects.size} /First $first /Filter /FlateDecode " +
                "/Length ${streamData.size} >> stream\n",
        )
        out.write(streamData)
        write("\nendstream endobj\n")
        write("trailer << /Root 1 0 R >>\n%%EOF")

        assertEquals(
            listOf(PdfOutlineEntry("From Object Stream", pageNumber = 1)),
            PdfOutlineParser.parse(out.toByteArray(), pageCount = 2),
        )
    }

    @Test
    fun aLaterRevisionOfAnObjectWins() {
        val pdf = pdf(
            """
            1 0 obj << /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R >> endobj
            5 0 obj << /Type /Outlines /First 6 0 R /Last 6 0 R /Count 1 >> endobj
            6 0 obj << /Title (Old Title) /Parent 5 0 R /Dest [3 0 R /Fit] >> endobj
            trailer << /Root 1 0 R >>
            6 0 obj << /Title (Revised Title) /Parent 5 0 R /Dest [3 0 R /Fit] >> endobj
            trailer << /Root 1 0 R /Size 10 >>
            %%EOF
            """,
        )

        assertEquals(
            listOf(PdfOutlineEntry("Revised Title", pageNumber = 1)),
            PdfOutlineParser.parse(pdf, pageCount = 1),
        )
    }

    @Test
    fun anOutlineThatPointsAtItselfStillTerminates() {
        val pdf = pdf(
            """
            1 0 obj << /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R >> endobj
            5 0 obj << /Type /Outlines /First 6 0 R /Last 6 0 R /Count 1 >> endobj
            6 0 obj << /Title (Loop) /Parent 5 0 R /Dest [3 0 R /Fit] /First 6 0 R /Next 6 0 R >> endobj
            trailer << /Root 1 0 R >>
            %%EOF
            """,
        )

        val outline = PdfOutlineParser.parse(pdf, pageCount = 1)

        assertEquals(listOf(PdfOutlineEntry("Loop", pageNumber = 1)), outline)
    }

    @Test
    fun aDocumentWithoutAnOutlineHasNoContents() {
        val pdf = pdf(
            """
            1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R >> endobj
            trailer << /Root 1 0 R >>
            %%EOF
            """,
        )

        assertEquals(emptyList<PdfOutlineEntry>(), PdfOutlineParser.parse(pdf, pageCount = 1))
    }

    @Test
    fun entriesPastTheRenderedPageCountAreDropped() {
        val pdf = pdf(
            """
            1 0 obj << /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >> endobj
            2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
            3 0 obj << /Type /Page /Parent 2 0 R >> endobj
            5 0 obj << /Type /Outlines /First 6 0 R /Last 7 0 R /Count 2 >> endobj
            6 0 obj << /Title (Real Page) /Parent 5 0 R /Dest [3 0 R /Fit] /Next 7 0 R >> endobj
            7 0 obj << /Title (Ghost Page) /Parent 5 0 R /Dest [99 0 R /Fit] >> endobj
            trailer << /Root 1 0 R >>
            %%EOF
            """,
        )

        assertEquals(
            listOf(PdfOutlineEntry("Real Page", pageNumber = 1)),
            PdfOutlineParser.parse(pdf, pageCount = 1),
        )
    }

    @Test
    fun garbageIsNotAnError() {
        assertEquals(emptyList<PdfOutlineEntry>(), PdfOutlineParser.parse(ByteArray(64), pageCount = 3))
        assertTrue(PdfOutlineParser.parse(pdf(""), pageCount = 3).isEmpty())
    }

    private fun pdf(objects: String): ByteArray = objects.trimIndent().toByteArray(Charsets.ISO_8859_1)

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(bytes)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (!deflater.finished()) {
            out.write(buffer, 0, deflater.deflate(buffer))
        }
        deflater.end()
        return out.toByteArray()
    }
}
