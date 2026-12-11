package com.mekcraft.everydaykeeper.collector

import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import com.mekcraft.everydaykeeper.BuildConfig
import com.mekcraft.everydaykeeper.IShizukuCaptureService
import com.mekcraft.everydaykeeper.core.privacy.PrivacyFilter
import com.mekcraft.everydaykeeper.core.ulid.Ulid
import com.mekcraft.everydaykeeper.data.local.KeeperDao
import com.mekcraft.everydaykeeper.data.local.LocalAssetEntity
import com.mekcraft.everydaykeeper.data.local.SyncCursorEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

object DHashUtil {
    fun computeFromLuma9x8(luma9x8: IntArray): Long {
        require(luma9x8.size == 9 * 8) { "luma grid must be 9x8 (72 values)" }
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            val rowOff = y * 9
            for (x in 0 until 8) {
                if (luma9x8[rowOff + x] < luma9x8[rowOff + x + 1]) {
                    hash = hash or (1L shl bit)
                }
                bit++
            }
        }
        return hash
    }

    fun computeFromBitmap(bitmap: Bitmap): Long {
        val scaled = Bitmap.createScaledBitmap(bitmap, 9, 8, true)
        val grid = IntArray(9 * 8)
        for (y in 0 until 8) {
            for (x in 0 until 9) {
                val px = scaled.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                grid[y * 9 + x] = (r * 30 + g * 59 + b * 11) / 100
            }
        }
        if (scaled !== bitmap) scaled.recycle()
        return computeFromLuma9x8(grid)
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)
}

enum class CaptureStatus {
    CAPTURED,
    SKIPPED_SCREEN_OFF,
    SKIPPED_LOCKED,
    SKIPPED_PRIVACY,
    SKIPPED_UNCHANGED,
    NO_SHIZUKU,
    NO_PERMISSION,
    FAILED,
}

data class TimedCaptureResult(
    val status: CaptureStatus,
    val detail: String,
    val assetId: String? = null,
)

object ShizukuScreenshotBridge {
    @Volatile
    private var service: IShizukuCaptureService? = null

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, ShizukuCaptureUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("screencap")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    fun isShizukuAvailable(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasShizukuPermission(): Boolean =
        isShizukuAvailable() &&
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
                .getOrDefault(false)

    suspend fun capturePng(targetFile: File): Int {
        val svc = ensureService() ?: return -10
        val pfd = ParcelFileDescriptor.open(
            targetFile,
            ParcelFileDescriptor.MODE_CREATE or
                ParcelFileDescriptor.MODE_TRUNCATE or
                ParcelFileDescriptor.MODE_WRITE_ONLY,
        )
        return withContext(Dispatchers.IO) {
            try {
                pfd.use { svc.capturePngToFd(it) }
            } catch (_: Throwable) {
                service = null
                -11
            }
        }
    }

    suspend fun ensureWatchdog(
        packageName: String,
        serviceComponent: String,
        intervalSec: Int = 30,
    ): Int {
        if (!hasShizukuPermission()) return -12
        val svc = ensureService() ?: return -10
        return withContext(Dispatchers.IO) {
            try {
                svc.ensureWatchdog(packageName, serviceComponent, intervalSec)
            } catch (_: Throwable) {
                service = null
                -11
            }
        }
    }

    suspend fun stopWatchdog(): Int {
        if (!hasShizukuPermission()) return -12
        val svc = ensureService() ?: return -10
        return withContext(Dispatchers.IO) {
            try {
                svc.stopWatchdog()
            } catch (_: Throwable) {
                service = null
                -11
            }
        }
    }

    suspend fun getBluetoothDiagnostics(): String? {
        if (!hasShizukuPermission()) return null
        val svc = ensureService() ?: return null
        return withContext(Dispatchers.IO) {
            try {
                svc.bluetoothDiagnostics
            } catch (_: Throwable) {
                service = null
                null
            }
        }
    }

    suspend fun copyBtsnoop(targetFile: File): Int {
        if (!hasShizukuPermission()) return -12
        val svc = ensureService() ?: return -10
        val pfd = ParcelFileDescriptor.open(
            targetFile,
            ParcelFileDescriptor.MODE_CREATE or
                ParcelFileDescriptor.MODE_TRUNCATE or
                ParcelFileDescriptor.MODE_WRITE_ONLY,
        )
        return withContext(Dispatchers.IO) {
            try {
                pfd.use { svc.copyBtsnoopToFd(it) }
            } catch (_: Throwable) {
                service = null
                -11
            }
        }
    }

    private suspend fun ensureService(): IShizukuCaptureService? {
        val current = service
        if (current != null && current.asBinder().pingBinder()) {
            return current
        }
        val deferred = CompletableDeferred<IShizukuCaptureService?>()
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val iface = binder?.let { IShizukuCaptureService.Stub.asInterface(it) }
                service = iface
                deferred.complete(iface)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
            }
        }
        return try {
            withContext(Dispatchers.Main) {
                Shizuku.bindUserService(userServiceArgs, conn)
            }
            withTimeoutOrNull(8_000L) { deferred.await() }
        } catch (_: Throwable) {
            null
        }
    }
}

class TimedScreenshotCollector(
    private val context: Context,
    private val dao: KeeperDao,
    private val privacyFilter: PrivacyFilter = PrivacyFilter(),
) {
    companion object {
        const val LAST_DHASH_CURSOR = "last_timed_screenshot_dhash"
        const val SHOT_DIR_NAME = "captured_shots"
        const val DHASH_SKIP_THRESHOLD = 4
    }

    suspend fun captureIfEligible(nowMs: Long = System.currentTimeMillis()): TimedCaptureResult {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isInteractive) {
            return TimedCaptureResult(CaptureStatus.SKIPPED_SCREEN_OFF, "息屏状态跳过截屏")
        }
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km != null && km.isKeyguardLocked) {
            return TimedCaptureResult(CaptureStatus.SKIPPED_LOCKED, "锁屏界面跳过截屏")
        }

        val fgPkg = resolveForegroundPackage(nowMs)
        if (!fgPkg.isNullOrBlank()) {
            if (privacyFilter.evaluate(fgPkg) != PrivacyFilter.Action.KEEP) {
                return TimedCaptureResult(CaptureStatus.SKIPPED_PRIVACY, "隐私黑名单应用 ($fgPkg) 跳过截屏")
            }
        }

        if (!ShizukuScreenshotBridge.isShizukuAvailable()) {
            return TimedCaptureResult(CaptureStatus.NO_SHIZUKU, "Shizuku 服务未运行")
        }
        if (!ShizukuScreenshotBridge.hasShizukuPermission()) {
            return TimedCaptureResult(CaptureStatus.NO_PERMISSION, "未授予 Shizuku 权限")
        }

        val shotsDir = File(context.filesDir, SHOT_DIR_NAME).apply { mkdirs() }
        val tmpPng = File(context.cacheDir, "tmp_screencap.png")
        val rc = ShizukuScreenshotBridge.capturePng(tmpPng)
        if (rc != 0 || !tmpPng.exists() || tmpPng.length() == 0L) {
            tmpPng.delete()
            return TimedCaptureResult(CaptureStatus.FAILED, "Shizuku screencap 失败 (rc=$rc)")
        }

        val bmp = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(tmpPng.absolutePath)
        }
        tmpPng.delete()
        if (bmp == null) {
            return TimedCaptureResult(CaptureStatus.FAILED, "截屏 PNG 解码失败")
        }

        return try {
            val dhash = DHashUtil.computeFromBitmap(bmp)
            val prevDHash = dao.getCursor(LAST_DHASH_CURSOR)
            if (prevDHash != null && DHashUtil.hammingDistance(prevDHash, dhash) <= DHASH_SKIP_THRESHOLD) {
                return TimedCaptureResult(CaptureStatus.SKIPPED_UNCHANGED, "画面静止未变化 (dHash 相似)，跳过")
            }

            val assetId = Ulid.generate(nowMs)
            val useWebp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            val ext = if (useWebp) "webp" else "jpg"
            val mime = if (useWebp) "image/webp" else "image/jpeg"
            val outFile = File(shotsDir, "$assetId.$ext")

            withContext(Dispatchers.IO) {
                FileOutputStream(outFile).use { fos ->
                    val fmt = if (useWebp) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.JPEG
                    bmp.compress(fmt, 82, fos)
                }
            }

            val sha256 = withContext(Dispatchers.IO) {
                val md = MessageDigest.getInstance("SHA-256")
                outFile.inputStream().use { inp ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        md.update(buf, 0, n)
                    }
                }
                md.digest().joinToString("") { "%02x".format(it) }
            }

            val entity = LocalAssetEntity(
                id = assetId,
                contentUri = Uri.fromFile(outFile).toString(),
                kind = "screenshot",
                sha256 = sha256,
                mimeType = mime,
                sizeBytes = outFile.length(),
                width = bmp.width,
                height = bmp.height,
                capturedAt = nowMs,
                synced = false,
            )
            dao.insertAssets(listOf(entity))
            dao.putCursor(SyncCursorEntity(LAST_DHASH_CURSOR, dhash))

            TimedCaptureResult(
                status = CaptureStatus.CAPTURED,
                detail = "已捕获 ${bmp.width}×${bmp.height} (${outFile.length() / 1024} KB)",
                assetId = assetId,
            )
        } finally {
            bmp.recycle()
        }
    }

    private fun resolveForegroundPackage(nowMs: Long): String? {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        return runCatching {
            val events = usm.queryEvents(nowMs - 10 * 60_000L, nowMs)
            val ev = UsageEvents.Event()
            var latestPkg: String? = null
            var latestTs = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(ev)
                if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED && ev.timeStamp >= latestTs) {
                    latestTs = ev.timeStamp
                    latestPkg = ev.packageName
                }
            }
            latestPkg
        }.getOrNull()
    }
}
