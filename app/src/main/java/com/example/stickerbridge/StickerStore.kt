package com.example.stickerbridge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Multi-pack sticker storage (up to 30 stickers per pack).
 * Keeps Stickit 1.0.0's existing `filesDir/stickers/` folder intact as Pack 1 (`bridge1`)
 * so upgrading never loses existing stickers.
 */
object StickerStore {
    const val MAX = 30
    const val DEFAULT_PACK_ID = "bridge1"

    private const val PREFS = "s"
    private const val KEY_FAVS = "favourites"

    data class PackInfo(
        val id: String,
        val number: Int,
        val name: String,
        val version: Int
    )

    data class StickerItem(
        val packId: String,
        val file: File
    ) {
        val key: String get() = "$packId/${file.name}"
        val png: File get() = StickerStore.png(file)
    }

    private fun metaFile(c: Context) = File(c.filesDir, "packs_meta.json")
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun dir(c: Context, packId: String = DEFAULT_PACK_ID): File {
        val target = if (packId == DEFAULT_PACK_ID) {
            File(c.filesDir, "stickers")
        } else {
            File(c.filesDir, "packs/$packId")
        }
        return target.apply { mkdirs() }
    }

    fun packs(c: Context): List<PackInfo> {
        val file = metaFile(c)
        val result = mutableListOf<PackInfo>()
        if (file.exists()) {
            try {
                val arr = JSONArray(file.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    result.add(
                        PackInfo(
                            id = o.getString("id"),
                            number = o.optInt("number", i + 1),
                            name = o.optString("name", "Pack ${i + 1}"),
                            version = o.optInt("version", 1)
                        )
                    )
                }
            } catch (_: Exception) {
                result.clear()
            }
        }
        if (result.isEmpty()) {
            val legacyVer = prefs(c).getInt("v", 1)
            val initial = PackInfo(DEFAULT_PACK_ID, 1, "Pack 1", legacyVer)
            result.add(initial)
            savePacks(c, result)
        }
        return result
    }

    private fun savePacks(c: Context, list: List<PackInfo>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("number", p.number)
                    put("name", p.name)
                    put("version", p.version)
                }
            )
        }
        metaFile(c).writeText(arr.toString())
    }

    fun pack(c: Context, packId: String): PackInfo? = packs(c).find { it.id == packId }

    fun createPack(c: Context, customName: String? = null): PackInfo {
        val current = packs(c).toMutableList()
        val nextNum = (current.maxOfOrNull { it.number } ?: 0) + 1
        val id = "pack_$nextNum"
        val name = customName?.trim()?.takeIf { it.isNotEmpty() } ?: "Pack $nextNum"
        val created = PackInfo(id = id, number = nextNum, name = name, version = 1)
        current.add(created)
        savePacks(c, current)
        dir(c, id)
        return created
    }

    fun renamePack(c: Context, packId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val updated = packs(c).map { if (it.id == packId) it.copy(name = trimmed) else it }
        savePacks(c, updated)
    }

    fun bumpVersion(c: Context, packId: String = DEFAULT_PACK_ID) {
        val updated = packs(c).map {
            if (it.id == packId) it.copy(version = it.version + 1) else it
        }
        savePacks(c, updated)
        if (packId == DEFAULT_PACK_ID) {
            val v = updated.find { it.id == DEFAULT_PACK_ID }?.version ?: 1
            prefs(c).edit().putInt("v", v).apply()
        }
    }

    fun version(c: Context, packId: String = DEFAULT_PACK_ID): Int {
        return pack(c, packId)?.version ?: prefs(c).getInt("v", 1)
    }

    fun list(c: Context, packId: String = DEFAULT_PACK_ID): List<File> =
        dir(c, packId).listFiles { f -> f.extension == "webp" }?.sortedBy { it.name } ?: emptyList()

    fun listAll(c: Context): List<StickerItem> =
        packs(c).flatMap { p -> list(c, p.id).map { StickerItem(p.id, it) } }
            .sortedBy { it.file.name }

    fun recent(c: Context, limit: Int = 3): List<StickerItem> =
        listAll(c).sortedByDescending { it.file.lastModified() }.take(limit)

    fun totalStickers(c: Context): Int = packs(c).sumOf { list(c, it.id).size }

    fun png(webp: File) = File(webp.parentFile, webp.nameWithoutExtension + ".png")

    fun tray(c: Context, packId: String = DEFAULT_PACK_ID) = File(dir(c, packId), "tray.icon")

    fun favouriteKeys(c: Context): Set<String> =
        prefs(c).getStringSet(KEY_FAVS, emptySet())?.toSet() ?: emptySet()

    fun isFavourite(c: Context, item: StickerItem): Boolean =
        favouriteKeys(c).contains(item.key)

    fun toggleFavourite(c: Context, item: StickerItem): Boolean {
        val set = favouriteKeys(c).toMutableSet()
        val nowFav = if (set.contains(item.key)) {
            set.remove(item.key); false
        } else {
            set.add(item.key); true
        }
        prefs(c).edit().putStringSet(KEY_FAVS, set).apply()
        return nowFav
    }

    fun favourites(c: Context): List<StickerItem> {
        val keys = favouriteKeys(c)
        return listAll(c).filter { keys.contains(it.key) }.sortedByDescending { it.file.lastModified() }
    }

    /** Picks the target pack for a new sticker (or creates the next pack if requested pack is full). */
    fun findOrCreateAvailablePack(c: Context, preferredPackId: String? = null): PackInfo {
        if (preferredPackId != null) {
            val p = pack(c, preferredPackId)
            if (p != null && list(c, p.id).size < MAX) return p
        }
        val available = packs(c).firstOrNull { list(c, it.id).size < MAX }
        return available ?: createPack(c)
    }

    fun save(c: Context, cutout: Bitmap, packId: String = DEFAULT_PACK_ID): File {
        val targetPack = if (list(c, packId).size < MAX) packId else {
            throw IllegalStateException("Pack is full ($MAX stickers)")
        }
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

        val webp = File(dir(c, targetPack), "${System.currentTimeMillis()}.webp")
        webp.writeBytes(bytes)
        png(webp).outputStream().use { square.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val trayFile = tray(c, targetPack)
        if (!trayFile.exists()) {
            trayFile.outputStream().use { fit(cutout, 96, 2f).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        bumpVersion(c, targetPack)
        return webp
    }

    fun delete(c: Context, item: StickerItem) {
        png(item.file).delete()
        item.file.delete()
        val favs = favouriteKeys(c).toMutableSet()
        if (favs.remove(item.key)) {
            prefs(c).edit().putStringSet(KEY_FAVS, favs).apply()
        }
        // Regenerate tray icon if the pack still has stickers and tray vanished
        val remaining = list(c, item.packId)
        if (remaining.isEmpty()) {
            tray(c, item.packId).delete()
        }
        bumpVersion(c, item.packId)
    }

    fun deletePack(c: Context, packId: String) {
        if (packId == DEFAULT_PACK_ID) return // Keep Pack 1 id intact for legacy WhatsApp links
        dir(c, packId).deleteRecursively()
        val updated = packs(c).filterNot { it.id == packId }
        savePacks(c, updated)
        val favs = favouriteKeys(c).filterNot { it.startsWith("$packId/") }.toSet()
        prefs(c).edit().putStringSet(KEY_FAVS, favs).apply()
    }

    fun fit(src: Bitmap, size: Int, margin: Float): Bitmap {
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
