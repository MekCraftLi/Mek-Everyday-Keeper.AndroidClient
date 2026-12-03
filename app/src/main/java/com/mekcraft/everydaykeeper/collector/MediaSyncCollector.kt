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
import java.security.MessageDigest

class MediaSyncCollector(
    private val context: Context,
    private val dao: KeeperDao,
) {
    companion object {
        const val CURSOR_KEY = "last_screenshot_scan_sec"
    }

    suspend fun scanScreenshots(nowMs: Long = System.currentTimeMillis()): Int {
        val lastSec = dao.getCursor(CURSOR_KEY) ?: ((nowMs / 1000L) - 7 * 86400L)
        val projection = mutableListOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.DATE_ADDED,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection.add(MediaStore.Images.Media.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projection.add(MediaStore.Images.Media.DATA)
        }

        val selection = "${MediaStore.Images.Media.DATE_ADDED} > ?"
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
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val wCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val hCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)
                }

                while (cursor.moveToNext() && assets.size < 30) {
                    val dateSec = cursor.getLong(dateCol)
                    val path = cursor.getString(pathCol).orEmpty()
                    if (dateSec > maxSec) maxSec = dateSec

                    // Focus on device screenshots folder by default
                    if (!path.contains("Screenshots", ignoreCase = true)) {
                        continue
                    }

                    val mediaId = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId)
                    val sha = computeStreamSha256(uri) ?: continue

                    val capturedAtMs = dateSec * 1000L
                    assets.add(
                        LocalAssetEntity(
                            id = Ulid.generate(capturedAtMs),
                            contentUri = uri.toString(),
                            kind = "screenshot",
                            sha256 = sha,
                            mimeType = cursor.getString(mimeCol) ?: "image/png",
                            sizeBytes = cursor.getLong(sizeCol),
                            width = cursor.getInt(wCol).takeIf { it > 0 },
                            height = cursor.getInt(hCol).takeIf { it > 0 },
                            capturedAt = capturedAtMs,
                            synced = false,
                        )
                    )
                }
            }
        }

        if (assets.isNotEmpty()) {
            dao.insertAssets(assets)
        }
        if (maxSec > lastSec) {
            dao.putCursor(SyncCursorEntity(CURSOR_KEY, maxSec))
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
