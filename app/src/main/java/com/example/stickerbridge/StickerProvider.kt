package com.example.stickerbridge

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/** WhatsApp reads any Stickit sticker pack through this provider. */
class StickerProvider : ContentProvider() {
    companion object { const val PACK_ID = StickerStore.DEFAULT_PACK_ID }

    override fun onCreate() = true

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
        val c = context ?: return null
        val segments = uri.pathSegments
        return when (segments.firstOrNull()) {
            "metadata" -> {
                val requestedId = if (segments.size >= 2) segments[1] else null
                val packsToReturn = if (requestedId != null) {
                    listOfNotNull(StickerStore.pack(c, requestedId))
                } else {
                    StickerStore.packs(c)
                }
                MatrixCursor(
                    arrayOf(
                        "sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher",
                        "sticker_pack_icon", "android_play_store_link", "ios_app_download_link",
                        "sticker_pack_publisher_email", "sticker_pack_publisher_website",
                        "sticker_pack_privacy_policy_website", "sticker_pack_license_agreement_website",
                        "image_data_version", "whatsapp_will_not_cache_stickers", "animated_sticker_pack"
                    )
                ).apply {
                    packsToReturn.forEach { pack ->
                        addRow(
                            arrayOf<Any>(
                                pack.id,
                                "${c.getString(R.string.app_name)} · ${pack.name}",
                                c.getString(R.string.app_name),
                                "tray.png", "", "", "", "", "", "",
                                pack.version.toString(), 0, 0
                            )
                        )
                    }
                }
            }
            "stickers" -> {
                val packId = if (segments.size >= 2) segments[1] else PACK_ID
                MatrixCursor(
                    arrayOf("sticker_file_name", "sticker_emoji", "sticker_accessibility_text")
                ).apply {
                    StickerStore.list(c, packId).forEach {
                        addRow(arrayOf<Any>(it.name, "\uD83D\uDE00", "Custom sticker"))
                    }
                }
            }
            else -> null
        }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
        val c = context ?: throw FileNotFoundException()
        val segments = uri.pathSegments
        // Format: stickers_asset/<packId>/<fileName> (or legacy stickers_asset/<fileName>)
        val packId = if (segments.size >= 3) segments[1] else PACK_ID
        val name = uri.lastPathSegment ?: throw FileNotFoundException()
        val file: File = if (name == "tray.png") {
            StickerStore.tray(c, packId)
        } else {
            StickerStore.list(c, packId).find { it.name == name } ?: throw FileNotFoundException(name)
        }
        val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(fd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun getType(uri: Uri): String? {
        val auth = uri.authority
        val segments = uri.pathSegments
        return when (segments.firstOrNull()) {
            "metadata" -> if (segments.size == 1)
                "vnd.android.cursor.dir/vnd.$auth.metadata" else "vnd.android.cursor.item/vnd.$auth.metadata"
            "stickers" -> "vnd.android.cursor.dir/vnd.$auth.stickers"
            "stickers_asset" -> if (uri.lastPathSegment == "tray.png") "image/png" else "image/webp"
            else -> null
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
