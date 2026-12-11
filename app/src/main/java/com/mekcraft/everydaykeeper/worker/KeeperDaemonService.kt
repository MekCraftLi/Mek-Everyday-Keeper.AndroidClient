package com.mekcraft.everydaykeeper.worker

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mekcraft.everydaykeeper.MainActivity
import com.mekcraft.everydaykeeper.collector.CaptureStatus
import com.mekcraft.everydaykeeper.collector.ShizukuScreenshotBridge
import com.mekcraft.everydaykeeper.data.local.SettingsStore
import com.mekcraft.everydaykeeper.data.remote.EmbeddedWgManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class DaemonRuntimeStatus(
    val running: Boolean = false,
    val tickCount: Long = 0L,
    val lastTickAtMs: Long = 0L,
    val capturedCount: Long = 0L,
    val lastCaptureDetail: String = "尚未触发定时采样",
    val lastError: String = "",
)

object DaemonStateHolder {
    private val _state = MutableStateFlow(DaemonRuntimeStatus())
    val state: StateFlow<DaemonRuntimeStatus> = _state

    fun update(transform: (DaemonRuntimeStatus) -> DaemonRuntimeStatus) {
        _state.value = transform(_state.value)
    }
}

class KeeperDaemonService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tickMutex = Mutex()
    private val stopped = AtomicBoolean(false)
    private var loopJob: Job? = null
    @Volatile
    private var lastTickElapsedMs: Long = -1L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopLoopAndSelf()
            return START_NOT_STICKY
        }

        stopped.set(false)
        val settings = SettingsStore(this).load()
        val intervalMs = (settings.screenshotIntervalSec.coerceIn(15, 3600)) * 1000L
        val notif = buildNotification("定时采样已启动（每 ${settings.screenshotIntervalSec}s）")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        DaemonStateHolder.update { it.copy(running = true) }
        scope.launch { EmbeddedWgManager.ensureStarted(applicationContext) }
        scope.launch {
            runCatching {
                ShizukuScreenshotBridge.ensureWatchdog(
                    packageName = packageName,
                    serviceComponent = "$packageName/${KeeperDaemonService::class.java.name}",
                    intervalSec = 30,
                )
            }
        }

        if (intent?.action == ACTION_TICK) {
            scope.launch {
                runTickGuarded(minGapMs = intervalMs / 2)
            }
        }

        if (loopJob?.isActive != true) {
            loopJob = scope.launch {
                var first = intent?.action != ACTION_TICK
                while (isActive && !stopped.get()) {
                    val curSettings = SettingsStore(this@KeeperDaemonService).load()
                    val curIntervalMs = (curSettings.screenshotIntervalSec.coerceIn(15, 3600)) * 1000L
                    if (first) {
                        first = false
                        runTickGuarded(minGapMs = 0L)
                    } else {
                        runTickGuarded(minGapMs = (curIntervalMs * 3L) / 4L)
                    }
                    delay(curIntervalMs)
                }
            }
        }
        return START_STICKY
    }

    private suspend fun runTickGuarded(minGapMs: Long) {
        if (stopped.get()) return
        tickMutex.withLock {
            if (stopped.get()) return
            val settings = SettingsStore(this@KeeperDaemonService).load()
            val intervalMs = (settings.screenshotIntervalSec.coerceIn(15, 3600)) * 1000L
            val nowElapsed = SystemClock.elapsedRealtime()
            if (lastTickElapsedMs >= 0L && (nowElapsed - lastTickElapsedMs) < minGapMs) {
                return
            }
            lastTickElapsedMs = nowElapsed

            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MekKeeper:DaemonTick")
            wl?.setReferenceCounted(false)
            runCatching { wl?.acquire(35_000L) }
            try {
                val summary = SyncWorker.runOnce(
                    this@KeeperDaemonService,
                    captureTimedScreenshot = settings.timedScreenshotEnabled,
                )
                val cap = summary.timedCapture
                val capTxt = cap?.detail ?: if (settings.timedScreenshotEnabled) "未触发" else "已关闭定时截屏"
                val errTxt = summary.errors.joinToString("; ")
                DaemonStateHolder.update { cur ->
                    cur.copy(
                        running = true,
                        tickCount = cur.tickCount + 1,
                        lastTickAtMs = System.currentTimeMillis(),
                        capturedCount = cur.capturedCount + if (cap?.status == CaptureStatus.CAPTURED) 1 else 0,
                        lastCaptureDetail = capTxt,
                        lastError = errTxt,
                    )
                }
                val hhmmss = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                updateNotification("$hhmmss · $capTxt · 上传统计:事件${summary.eventsSynced}/媒体${summary.assetsSynced + summary.assetsDeduped}")
            } catch (t: Throwable) {
                DaemonStateHolder.update { cur ->
                    cur.copy(
                        running = true,
                        tickCount = cur.tickCount + 1,
                        lastTickAtMs = System.currentTimeMillis(),
                        lastError = t.message ?: t.javaClass.simpleName,
                    )
                }
            } finally {
                runCatching { if (wl?.isHeld == true) wl.release() }
                if (!stopped.get()) {
                    scheduleNextAlarm(applicationContext, intervalMs)
                }
            }
        }
    }

    private fun stopLoopAndSelf() {
        stopped.set(true)
        cancelNextAlarm(applicationContext)
        EmbeddedWgManager.stop()
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { ShizukuScreenshotBridge.stopWatchdog() }
        }
        loopJob?.cancel()
        loopJob = null
        DaemonStateHolder.update { it.copy(running = false) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val settings = SettingsStore(this).load()
        val intervalMs = (settings.screenshotIntervalSec.coerceIn(15, 3600)) * 1000L
        if (!stopped.get()) {
            scheduleNextAlarm(applicationContext, intervalMs)
        }
        stopSelf()
    }

    override fun onDestroy() {
        if (stopped.get()) {
            cancelNextAlarm(applicationContext)
        }
        loopJob?.cancel()
        scope.cancel()
        DaemonStateHolder.update { it.copy(running = false) }
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "后台定时采集与每分钟截屏服务",
                NotificationManager.IMPORTANCE_LOW,
            )
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(content: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Mek Everyday Keeper 运行中")
            .setContentText(content)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pi)
            .build()
    }

    private fun updateNotification(content: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(content))
    }

    companion object {
        private const val CHANNEL_ID = "keeper_daemon_channel"
        private const val NOTIF_ID = 1001
        private const val TICK_REQ_CODE = 1002
        private const val ACTION_STOP = "com.mekcraft.everydaykeeper.ACTION_STOP_DAEMON"
        const val ACTION_TICK = "com.mekcraft.everydaykeeper.ACTION_TICK_DAEMON"

        private fun tickPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, DaemonAlarmReceiver::class.java).apply {
                action = ACTION_TICK
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getBroadcast(context, TICK_REQ_CODE, intent, flags)
        }

        fun scheduleNextAlarm(context: Context, intervalMs: Long) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val triggerAt = SystemClock.elapsedRealtime() + intervalMs
            val pi = tickPendingIntent(context)
            runCatching {
                val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
                if (canExact) {
                    am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            }.onFailure {
                runCatching { am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi) }
            }
        }

        fun cancelNextAlarm(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            runCatching { am.cancel(tickPendingIntent(context)) }
        }

        fun start(context: Context) {
            val intent = Intent(context, KeeperDaemonService::class.java)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, KeeperDaemonService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
