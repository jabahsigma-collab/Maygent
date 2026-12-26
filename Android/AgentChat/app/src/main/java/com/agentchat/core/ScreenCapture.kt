package com.agentchat.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.math.min

/**
 * Скриншот всего экрана через MediaProjection. Виртуальный дисплей создаётся один раз (Android 14 не разрешает больше),
 * а поверхность подключается только на момент снимка — поэтому постоянной записи экрана нет.
 */
class ScreenCapture(ctx: Context, private val projection: MediaProjection) {
    private val dm = ctx.resources.displayMetrics
    private val scale = min(1f, 1280f / max(dm.widthPixels, dm.heightPixels))
    private val w = max(2, (dm.widthPixels * scale).toInt())
    private val h = max(2, (dm.heightPixels * scale).toInt())
    private val handler = Handler(Looper.getMainLooper())
    private val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
    private var vd: VirtualDisplay? = null
    private var pending: CompletableDeferred<Bitmap?>? = null
    var alive = true; private set

    init {
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { release(stopProjection = false) }
        }, handler)
        vd = projection.createVirtualDisplay(
            "agentchat-shot", w, h, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, handler,
        )
        reader.setOnImageAvailableListener({ r ->
            val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            val d = pending
            if (d != null && !d.isCompleted) d.complete(runCatching { toBitmap(img) }.getOrNull())
            img.close()
        }, handler)
    }

    private fun toBitmap(img: Image): Bitmap {
        val p = img.planes[0]
        val rowPadding = p.rowStride - p.pixelStride * img.width
        val full = Bitmap.createBitmap(img.width + rowPadding / p.pixelStride, img.height, Bitmap.Config.ARGB_8888)
        full.copyPixelsFromBuffer(p.buffer)
        return Bitmap.createBitmap(full, 0, 0, img.width, img.height)
    }

    /** Вызывать из главного потока. */
    suspend fun capture(): Bitmap? {
        if (!alive) return null
        val d = CompletableDeferred<Bitmap?>()
        pending = d
        vd?.surface = reader.surface
        val bmp = withTimeoutOrNull(2500) { d.await() }
        runCatching { vd?.surface = null }
        pending = null
        return bmp
    }

    fun release(stopProjection: Boolean = true) {
        if (!alive) return
        alive = false
        runCatching { vd?.release() }
        runCatching { reader.close() }
        if (stopProjection) runCatching { projection.stop() }
    }
}
