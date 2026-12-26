package com.agentchat.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID
import kotlin.math.max

/** Импорт вложений: фото сжимаются и кладутся во внутреннее хранилище, файлы с кодом читаются как текст. */
object Attachments {
    private const val MAX_SIDE = 1568
    private const val MAX_TEXT_BYTES = 400_000

    fun import(ctx: Context, uri: Uri): Result<Attachment> = runCatching {
        val cr = ctx.contentResolver
        val mime = cr.getType(uri).orEmpty()
        val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"

        if (mime.startsWith("image/")) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
            val bmp = cr.openInputStream(uri)!!.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: error("Не удалось прочитать изображение")
            val k = MAX_SIDE.toFloat() / max(bmp.width, bmp.height)
            val out = if (k < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true) else bmp
            val id = UUID.randomUUID().toString()
            val dir = File(ctx.filesDir, "attachments").apply { mkdirs() }
            val f = File(dir, "$id.jpg")
            f.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            Attachment(id = id, name = name, kind = "image", path = f.absolutePath)
        } else {
            val bytes = cr.openInputStream(uri)!!.use { it.readBytes() }
            if (bytes.size > MAX_TEXT_BYTES) error("Файл «$name» слишком большой (макс. ${MAX_TEXT_BYTES / 1000} КБ)")
            if (bytes.take(4000).any { it.toInt() == 0 }) error("«$name» — бинарный файл, поддерживаются картинки и текст/код")
            Attachment(name = name, kind = "text", text = String(bytes, Charsets.UTF_8))
        }
    }
}
