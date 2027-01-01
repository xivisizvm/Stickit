package com.example.stickerbridge

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup/restore archive helper for Stickit packs.
 * Creates standard ZIP backups ready for Google Drive `drive.appdata` upload once
 * OAuth sign-in is configured, and also lets users export/import locally today.
 */
object DriveBackupManager {
    private fun backupDir(context: Context) = File(context.cacheDir, "backups").apply { mkdirs() }
    fun backupFile(context: Context) = File(backupDir(context), "stickit-backup.zip")

    fun createBackupZip(context: Context): File {
        val outFile = backupFile(context)
        val roots = listOf(
            "stickers" to File(context.filesDir, "stickers"),
            "packs" to File(context.filesDir, "packs")
        )
        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            roots.forEach { (prefix, dir) ->
                if (!dir.exists()) return@forEach
                dir.walkTopDown().filter { it.isFile }.forEach { file ->
                    val rel = file.relativeTo(dir).path.replace(File.separatorChar, '/')
                    zip.putNextEntry(ZipEntry("$prefix/$rel"))
                    FileInputStream(file).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            val meta = File(context.filesDir, "packs_meta.json")
            if (meta.exists()) {
                zip.putNextEntry(ZipEntry("packs_meta.json"))
                FileInputStream(meta).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        AuthManager.setLastBackupNow(context)
        return outFile
    }

    fun backupUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    fun restoreFromUri(context: Context, uri: Uri): Int {
        var restoredFiles = 0
        val targetBase = context.filesDir.canonicalPath
        context.contentResolver.openInputStream(uri)?.use { stream ->
            ZipInputStream(stream).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory && (name.startsWith("stickers/") || name.startsWith("packs/") || name == "packs_meta.json")) {
                        val dest = File(context.filesDir, name)
                        if (dest.canonicalPath.startsWith(targetBase)) {
                            dest.parentFile?.mkdirs()
                            FileOutputStream(dest).use { out -> zip.copyTo(out) }
                            restoredFiles++
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        return restoredFiles
    }

    fun deleteLocalBackup(context: Context): Boolean {
        val f = backupFile(context)
        AuthManager.clearBackupTimestamp(context)
        return if (f.exists()) f.delete() else false
    }

    fun storageSummary(context: Context): Pair<Long, Long> {
        val stickersBytes = dirSize(File(context.filesDir, "stickers")) + dirSize(File(context.filesDir, "packs"))
        val cacheBytes = dirSize(context.cacheDir)
        return stickersBytes to cacheBytes
    }

    fun clearCache(context: Context): Long {
        val before = dirSize(context.cacheDir)
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        return before
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format("%.1f MB", mb)
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
