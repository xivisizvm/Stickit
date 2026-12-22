package com.example.stickerbridge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.io.ByteArrayOutputStream
import java.io.File

/** Stickers live in app-private storage, so they do not appear in the gallery. */
object StickerStore {
    const val MAX = 30

    fun dir(c: Context) = File(c.filesDir, "stickers").apply { mkdirs() }

    fun list(c: Context): List<File> =
        dir(c).listFiles { f -> f.extension == "webp" }?.sortedBy { it.name } ?: emptyList()

    fun png(webp: File) = File(webp.parentFile, webp.nameWithoutExtension + ".png")

    fun tray(c: Context) = File(dir(c), "tray.icon")

    fun version(c: Context) = c.getSharedPreferences("s", 0).getInt("v", 1)

    fun save(c: Context, cutout: Bitmap): File {
        check(list(c).size < MAX) { "Pack is full ($MAX stickers)" }
        val square = fit(cutout, 512, 16f)
        var quality = 95
        var bytes: ByteArray
        do {
            val out = ByteArrayOutputStream()
            square.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)
            bytes = out.toByteArray()
            quality -= 10
        } while (bytes.size > 100 * 1024 && quality > 0)
        check(bytes.size <= 100 * 1024) { "Image too detailed to fit in 100 KB" }

        val webp = File(dir(c), "${System.currentTimeMillis()}.webp")
        webp.writeBytes(bytes)
        png(webp).outputStream().use { square.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!tray(c).exists()) {
            tray(c).outputStream().use { fit(cutout, 96, 2f).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        c.getSharedPreferences("s", 0).edit().putInt("v", version(c) + 1).apply()
        return webp
    }

    private fun fit(src: Bitmap, size: Int, margin: Float): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val scale = (size - 2 * margin) / maxOf(src.width, src.height)
        val w = src.width * scale
        val h = src.height * scale
        val left = (size - w) / 2
        val top = (size - h) / 2
        Canvas(out).drawBitmap(src, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }
}
