package com.forgeandfable.domain.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.core.graphics.createBitmap
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class PdfPageBitmap(
    val pageNumber: Int,
    val totalPages: Int,
    val bitmap: Bitmap,
)

@Singleton
class PdfPageRenderer @Inject constructor() {
    suspend fun pageCount(filePath: String): Int = withContext(Dispatchers.IO) {
        openRenderer(filePath).use { holder -> holder.renderer.pageCount }
    }

    suspend fun renderPage(
        filePath: String,
        pageNumber: Int,
        maxBitmapWidth: Int = 1600,
    ): PdfPageBitmap = withContext(Dispatchers.IO) {
        openRenderer(filePath).use { holder ->
            val pageCount = holder.renderer.pageCount
            require(pageCount > 0) { "PDF contains no pages." }
            val clampedPage = PdfPaging.clampPage(pageNumber, pageCount)
            holder.renderer.openPage(clampedPage - 1).use { page ->
                val scale = (maxBitmapWidth.toFloat() / page.width).coerceAtMost(2f).coerceAtLeast(1f)
                val width = (page.width * scale).toInt().coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val pixels = IntArray(width * height)
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                val contentBounds = PdfContentCropPolicy.findBounds(width, height, pixels)
                val displayBitmap = contentBounds?.let { bounds ->
                    Bitmap.createBitmap(
                        bitmap,
                        bounds.left,
                        bounds.top,
                        bounds.width,
                        bounds.height,
                    ).also { bitmap.recycle() }
                } ?: bitmap
                PdfPageBitmap(clampedPage, pageCount, displayBitmap)
            }
        }
    }

    private fun openRenderer(filePath: String): RendererHolder {
        val file = File(filePath)
        require(file.exists()) { "PDF file was not found." }
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return RendererHolder(descriptor, PdfRenderer(descriptor))
    }

    private class RendererHolder(
        private val descriptor: ParcelFileDescriptor,
        val renderer: PdfRenderer,
    ) : AutoCloseable {
        override fun close() {
            renderer.close()
            descriptor.close()
        }
    }
}
