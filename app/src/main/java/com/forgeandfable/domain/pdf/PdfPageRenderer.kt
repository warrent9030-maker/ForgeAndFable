package com.forgeandfable.domain.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.core.graphics.createBitmap
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    // The open document is kept between pages: reopening it for every page
    // made each Next tap parse the whole file again. PdfRenderer allows one
    // open page at a time, so every use holds this lock. It is a Mutex, not a
    // monitor, so a render that was superseded while it waited is cancelled
    // in the queue instead of rendering a page nobody will see.
    private val lock = Mutex()
    private var open: RendererHolder? = null
    private var openPath: String? = null
    @Volatile private var releaseRequested: String? = null

    suspend fun pageCount(filePath: String): Int = withContext(Dispatchers.IO) {
        lock.withLock { rendererFor(filePath).renderer.pageCount.also { closeIfReleased() } }
    }

    /**
     * Closes [filePath] if it is the open document: now if no render is
     * running, otherwise as soon as that render finishes.
     */
    fun release(filePath: String) {
        if (lock.tryLock()) {
            try {
                if (openPath == filePath) closeOpen()
            } finally {
                lock.unlock()
            }
        } else {
            releaseRequested = filePath
        }
    }

    private fun closeIfReleased() {
        val requested = releaseRequested ?: return
        releaseRequested = null
        if (openPath == requested) closeOpen()
    }

    suspend fun renderPage(
        filePath: String,
        pageNumber: Int,
        maxBitmapWidth: Int = 1600,
    ): PdfPageBitmap = withContext(Dispatchers.IO) {
        lock.withLock {
            ensureActive()
            // A failed render may leave the document unusable; reopen next time.
            runCatching { renderLocked(filePath, pageNumber, maxBitmapWidth) }
                .onFailure { closeOpen() }
                .also { closeIfReleased() }
                .getOrThrow()
        }
    }

    private fun renderLocked(filePath: String, pageNumber: Int, maxBitmapWidth: Int): PdfPageBitmap {
        run {
            val holder = rendererFor(filePath)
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
                return PdfPageBitmap(clampedPage, pageCount, displayBitmap)
            }
        }
    }

    private fun rendererFor(filePath: String): RendererHolder {
        open?.takeIf { openPath == filePath }?.let { return it }
        closeOpen()
        return openRenderer(filePath).also {
            open = it
            openPath = filePath
        }
    }

    private fun closeOpen() {
        runCatching { open?.close() }
        open = null
        openPath = null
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
