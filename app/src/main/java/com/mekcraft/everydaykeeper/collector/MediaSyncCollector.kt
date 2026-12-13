package com.mekcraft.everydaykeeper.collector

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.mekcraft.everydaykeeper.core.ulid.Ulid
import com.mekcraft.everydaykeeper.data.local.KeeperDao
import com.mekcraft.everydaykeeper.data.local.LocalAssetEntity
import com.mekcraft.everydaykeeper.data.local.SyncCursorEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.MessageDigest

data class MediaScanReport(
    val screenshotsScanned: Int = 0,
    val photosScanned: Int = 0,
)

object MediaSyncClassifier {
    fun isScreenshot(pathOrDir: String, displayName: String): Boolean {
        val normPath = pathOrDir.replace('\\', '/')
        if (normPath.contains("/Screenshots", ignoreCase = true) ||
            normPath.startsWith("Screenshots", ignoreCase = true) ||
            normPath.contains("截屏", ignoreCase = true)
        ) {
            return true
        }
        return displayName.startsWith("Screenshot_", ignoreCase = true) ||
            displayName.startsWith("截屏_", ignoreCase = true)
    }

    fun shouldSkipMedia(pathOrDir: String, displayName: String, sizeBytes: Long): Boolean {
        if (sizeBytes <= 0L) return true
        if (displayName.startsWith(".")) return true
        val norm = pathOrDir.replace('\\', '/').lowercase()
        return norm.contains("/.thumbnails") ||
            norm.contains(".thumbnails/") ||
            norm.contains("/cache/") ||
            norm.contains("android/data/") ||
            norm.contains("android/obb/") ||
            norm.contains("/.trashed")
    }

    fun extractBucket(pathOrDir: String, isFullFilePath: Boolean): String {
        val norm = pathOrDir.replace('\\', '/').trim('/')
        if (norm.isEmpty()) return "Unknown"
        val dir = if (isFullFilePath) {
            norm.substringBeforeLast('/', "")
        } else {
            norm
        }
        if (dir.isEmpty()) return "Root"
        val parts = dir.split('/').filter { it.isNotBlank() }
        return if (parts.size >= 2) {
            "${parts[parts.size - 2]}/${parts[parts.size - 1]}"
        } else {
            parts.lastOrNull() ?: "Root"
        }
    }

    fun buildMetadataJson(kind: String, bucket: String, displayName: String): String {
        val source = if (kind == "screenshot") "mediastore_screenshot" else "album"
        val obj = buildJsonObject {
            put("source", source)
            put("bucket", bucket)
            if (displayName.isNotBlank()) {
                put("display_name", displayName)
            }
        }
        return Json.encodeToString(obj)
    }
}

class MediaSyncCollector(
    private val context: Context,
    private val dao: KeeperDao,
) {
    companion object {
        const val CURSOR_KEY = "last_screenshot_scan_sec"
        const val ALBUM_CURSOR_KEY = "last_album_photo_scan_sec"
        private const val BATCH_LIMIT = 30
        private const val DEFAULT_LOOKBACK_SEC = 7 * 86400L
    }

    suspend fun scanScreenshots(nowMs: Long = System.currentTimeMillis()): Int {
        return scanKind(
            cursorKey = CURSOR_KEY,
            targetKind = "screenshot",
            nowMs = nowMs,
        )
    }

    suspend fun scanAlbumPhotos(nowMs: Long = System.currentTimeMillis()): Int {
        return scanKind(
            cursorKey = ALBUM_CURSOR_KEY,
            targetKind = "photo",
            nowMs = nowMs,
        )
    }

    suspend fun scanMedia(
        nowMs: Long = System.currentTimeMillis(),
        includeAlbumPhotos: Boolean = true,
    ): MediaScanReport {
        val shots = scanScreenshots(nowMs)
        val photos = if (includeAlbumPhotos) scanAlbumPhotos(nowMs) else 0
        return MediaScanReport(screenshotsScanned = shots, photosScanned = photos)
    }

    private suspend fun scanKind(
        cursorKey: String,
        targetKind: String,
        nowMs: Long,
    ): Int {
        val lastSec = dao.getCursor(cursorKey) ?: ((nowMs / 1000L) - DEFAULT_LOOKBACK_SEC)
        val projection = mutableListOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_TAKEN,
        )
        val useRelativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        if (useRelativePath) {
            projection.add(MediaStore.Images.Media.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projection.add(MediaStore.Images.Media.DATA)
        }

        val selectionParts = mutableListOf("${MediaStore.Images.Media.DATE_ADDED} > ?")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selectionParts.add("${MediaStore.MediaColumns.IS_PENDING} = 0")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            selectionParts.add("${MediaStore.MediaColumns.IS_TRASHED} = 0")
        }
        val selection = selectionParts.joinToString(" AND ")
        val selectionArgs = arrayOf(lastSec.toString())
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} ASC"

        val assets = mutableListOf<LocalAssetEntity>()
        var maxSec = lastSec

        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection.toTypedArray(),
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val wCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val hCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val takenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val pathCol = if (useRelativePath) {
                    cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
                }

                while (cursor.moveToNext() && assets.size < BATCH_LIMIT) {
                    val dateSec = cursor.getLong(dateCol)
                    if (dateSec > maxSec) maxSec = dateSec

                    val path = cursor.getString(pathCol).orEmpty()
                    val displayName = cursor.getString(nameCol).orEmpty()
                    val sizeBytes = cursor.getLong(sizeCol)

                    if (MediaSyncClassifier.shouldSkipMedia(path, displayName, sizeBytes)) {
                        continue
                    }

                    val isShot = MediaSyncClassifier.isScreenshot(path, displayName)
                    val detectedKind = if (isShot) "screenshot" else "photo"
                    if (detectedKind != targetKind) {
                        continue
                    }

                    val mediaId = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId)
                    val sha = computeStreamSha256(uri) ?: continue
                    if (dao.hasAssetSha256(sha) > 0) {
                        continue
                    }

                    val dateTakenMs = if (takenCol >= 0) cursor.getLong(takenCol) else 0L
                    val capturedAtMs = if (dateTakenMs > 0L) dateTakenMs else dateSec * 1000L
                    val bucket = MediaSyncClassifier.extractBucket(path, isFullFilePath = !useRelativePath)

                    assets.add(
                        LocalAssetEntity(
                            id = Ulid.generate(capturedAtMs),
                            contentUri = uri.toString(),
                            kind = detectedKind,
                            sha256 = sha,
                            mimeType = cursor.getString(mimeCol) ?: "image/jpeg",
                            sizeBytes = sizeBytes,
                            width = cursor.getInt(wCol).takeIf { it > 0 },
                            height = cursor.getInt(hCol).takeIf { it > 0 },
                            capturedAt = capturedAtMs,
                            synced = false,
                            metadataJson = MediaSyncClassifier.buildMetadataJson(
                                kind = detectedKind,
                                bucket = bucket,
                                displayName = displayName,
                            ),
                        )
                    )
                }
            }
        }

        if (assets.isNotEmpty()) {
            dao.insertAssets(assets)
        }
        if (maxSec > lastSec) {
            dao.putCursor(SyncCursorEntity(cursorKey, maxSec))
        }
        return assets.size
    }

    private fun computeStreamSha256(uri: Uri): String? {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(16384)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                }
            } ?: return null
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
