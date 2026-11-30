package com.forgeandfable.domain.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Lens ux-2026-10-27-1: imported PDFs were named after the file. */
class PdfDocumentInfoTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun inlineInfoDictionaryInTheTrailerIsRead() {
        // How lens's 12-page test PDF is written.
        val info = PdfDocumentInfo.read(pdf("trailer\n<< /Size 28 /Root 1 0 R /Info << /Title (Test PDF) >> >>"))

        assertEquals("Test PDF", info?.title)
        assertNull(info?.author)
    }

    @Test
    fun referencedInfoObjectWithEscapesAndUtf16IsRead() {
        val file = pdf(
            trailer = "trailer\n<< /Size 3 /Root 1 0 R /Info 2 0 R >>",
            // \220 is PDFDocEncoding's right single quote; "\" + newline continues the line.
            objects = "2 0 obj\n<< /Producer (x) /Title (Alice\\220s \\(Annotated\\)\\\n Adventures) " +
                "/Author <FEFF004C0065007700690073 00200043006100720072006F006C006C> >>\nendobj\n",
        )

        val info = PdfDocumentInfo.read(file)

        assertEquals("Alice’s (Annotated) Adventures", info?.title)
        assertEquals("Lewis Carroll", info?.author)
    }

    @Test
    fun nestedDictionariesDoNotLendTheirKeys() {
        val file = pdf("trailer\n<< /Info << /Custom << /Title (Wrong) >> /Author <5269676874>>> >>")

        val info = PdfDocumentInfo.read(file)

        assertNull(info?.title)
        assertEquals("Right", info?.author)
    }

    @Test
    fun noInfoEmptyValuesEncryptionOrNotAPdfGiveNull() {
        assertNull(PdfDocumentInfo.read(pdf("trailer\n<< /Size 3 /Root 1 0 R >>")))
        assertNull(PdfDocumentInfo.read(pdf("trailer\n<< /Info << /Title () /Author <> >> >>")))
        assertNull(PdfDocumentInfo.read(pdf("trailer\n<< /Encrypt 5 0 R /Info << /Title (Secret) >> >>")))
        assertNull(PdfDocumentInfo.read(temp.newFile("notes.pdf").apply { writeText("just text") }))
    }

    private fun pdf(trailer: String, objects: String = ""): File =
        temp.newFile("doc-${System.nanoTime()}.pdf").apply {
            writeBytes(
                "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n$objects$trailer\nstartxref\n9\n%%EOF\n"
                    .toByteArray(Charsets.ISO_8859_1),
            )
        }
}
