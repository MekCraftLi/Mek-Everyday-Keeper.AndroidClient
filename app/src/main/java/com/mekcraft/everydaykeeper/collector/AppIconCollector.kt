package com.mekcraft.everydaykeeper.collector

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Base64
import com.mekcraft.everydaykeeper.core.ulid.Ulid
import com.mekcraft.everydaykeeper.data.local.KeeperDao
import com.mekcraft.everydaykeeper.data.local.LocalSnapshotEntity
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

class AppIconCollector(
    private val context: Context,
    private val dao: KeeperDao,
) {
    suspend fun collectForPackages(
        deviceId: String,
        packageNames: Collection<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val pm = context.packageManager
        val distinct = packageNames.filter { it.isNotBlank() && !it.startsWith("[") }.distinct()
        val snapshots = mutableListOf<LocalSnapshotEntity>()

        for (pkg in distinct) {
            val key = pkg.lowercase()
            val existingHash = dao.getEntityHash("app_info", key)
            val extracted = extractPng(pm, pkg) ?: continue

            val shaHex = sha256Hex(extracted.pngBytes)
            if (existingHash == shaHex) continue

            val b64 = Base64.encodeToString(extracted.pngBytes, Base64.NO_WRAP)
            val dataJson = buildJsonObject {
                put("process_name", pkg)
                put("app_label", extracted.label)
                put("icon_data_url", "data:image/png;base64,$b64")
            }.toString()

            snapshots.add(
                LocalSnapshotEntity(
                    id = Ulid.generate(nowMs),
                    kind = "app_info",
                    deviceId = deviceId,
                    externalKey = key,
                    dataHash = shaHex,
                    dataJson = dataJson,
                    updatedAt = nowMs,
                    synced = false,
                )
            )
        }

        if (snapshots.isNotEmpty()) {
            dao.upsertEntities(snapshots)
        }
        return snapshots.size
    }

    private data class ExtractedApp(val label: String, val pngBytes: ByteArray)

    private fun extractPng(pm: PackageManager, pkg: String): ExtractedApp? {
        return runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            val label = pm.getApplicationLabel(info).toString()
            val drawable = pm.getApplicationIcon(info)
            val bmp = renderToBitmap(drawable, 48, 48)
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            ExtractedApp(label, out.toByteArray())
        }.getOrNull()
    }

    private fun renderToBitmap(drawable: Drawable, width: Int, height: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val src = drawable.bitmap
            if (src.width == width && src.height == height) {
                return src.copy(Bitmap.Config.ARGB_8888, false)
            }
        }
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bmp
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
