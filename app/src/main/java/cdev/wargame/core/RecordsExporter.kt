package cdev.wargame.core

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import cdev.wargame.levels.LevelLoader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RecordsExporter {

    private val exportLock = Any()

    fun exportAsync(context: Context, campaignManager: CampaignManager) {
        if (!GameConfig.RECORDS_EXPORT_ENABLED) return
        val appContext = context.applicationContext
        Thread({
            exportNow(appContext, campaignManager)
        }, "RecordsExportThread").start()
    }

    fun exportNow(context: Context, campaignManager: CampaignManager) {
        if (!GameConfig.RECORDS_EXPORT_ENABLED) return
        synchronized(exportLock) {
            try {
                val installId = campaignManager.installId
                val fileName = "${GameConfig.RECORDS_EXPORT_FILE_PREFIX}_$installId.txt"
                val content = buildRecordsText(context, campaignManager, installId)
                writeToDownloads(context, fileName, content)
            } catch (_: Exception) {
            }
        }
    }

    private fun buildRecordsText(
        context: Context,
        campaignManager: CampaignManager,
        installId: String
    ): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val levels = LevelLoader.getLevelSummaries(context)
        val sb = StringBuilder(levels.size * 80 + 160)
        sb.appendLine("WarGame Records (ID: $installId)")
        sb.appendLine("Updated: $timestamp")
        sb.appendLine("======================================================================")
        for ((lvlIdx, lvlTitle) in levels) {
            val fileName = "level$lvlIdx.json"
            val bestMs = campaignManager.getBestTimeMs(lvlIdx)
            val bestMoves = campaignManager.getBestMoves(lvlIdx)
            val stars = campaignManager.getLevelStars(lvlIdx)
            val shields = campaignManager.getLevelShields(lvlIdx)
            val timeStr = bestMs?.let { campaignManager.formatTimeMs(it) } ?: "--:--.-"
            val movesStr = bestMoves?.toString() ?: "--"
            sb.appendLine(
                "$fileName | #$lvlIdx | $lvlTitle | Time: $timeStr | Moves: $movesStr | Stars: $stars/3 | Shields: $shields/3"
            )
        }
        return sb.toString()
    }

    private fun writeToDownloads(context: Context, fileName: String, text: String) {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val bytes = text.toByteArray(Charsets.UTF_8)

        val existingUri = findExistingDownloadUri(context, collection, fileName)
        if (existingUri != null) {
            val overwritten = try {
                resolver.openOutputStream(existingUri, "wt")?.use { out ->
                    out.write(bytes)
                    out.flush()
                    true
                } ?: false
            } catch (_: Exception) {
                false
            }
            if (overwritten) return
            // If overwriting failed (e.g. stale MediaStore row), remove stale row and re-insert
            try {
                resolver.delete(existingUri, null, null)
            } catch (_: Exception) {
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val newUri = resolver.insert(collection, values) ?: return
        try {
            resolver.openOutputStream(newUri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            }
            val doneValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(newUri, doneValues, null, null)
        } catch (_: Exception) {
            try {
                resolver.delete(newUri, null, null)
            } catch (_: Exception) {
            }
        }
    }

    private fun findExistingDownloadUri(
        context: Context,
        collection: Uri,
        fileName: String
    ): Uri? {
        val projection = arrayOf(MediaStore.Downloads._ID)
        val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ?"
        val selectionArgs = arrayOf(fileName)
        return context.contentResolver.query(
            collection,
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID))
                ContentUris.withAppendedId(collection, id)
            } else {
                null
            }
        }
    }
}
