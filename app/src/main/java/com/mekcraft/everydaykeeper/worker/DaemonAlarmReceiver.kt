package com.mekcraft.everydaykeeper.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mekcraft.everydaykeeper.collector.CaptureStatus
import com.mekcraft.everydaykeeper.data.local.SettingsStore

class DaemonAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val act = intent?.action ?: return
        val isBoot = act == Intent.ACTION_BOOT_COMPLETED || act == Intent.ACTION_MY_PACKAGE_REPLACED
        if (act != KeeperDaemonService.ACTION_TICK && !isBoot) return

        val settings = SettingsStore(context).load()
        if (isBoot && !settings.daemonEnabled) return
        val intervalMs = (settings.screenshotIntervalSec.coerceIn(15, 3600)) * 1000L

        // Always re-arm the next alarm immediately so network/service delays cannot break the chain.
        KeeperDaemonService.scheduleNextAlarm(context.applicationContext, intervalMs)

        val svcIntent = Intent(context, KeeperDaemonService::class.java).apply {
            action = KeeperDaemonService.ACTION_TICK
        }
        val started = runCatching {
            ContextCompat.startForegroundService(context.applicationContext, svcIntent)
        }.isSuccess

        if (!started) {
            val req = OneTimeWorkRequestBuilder<TimedTickWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "keeper_alarm_tick",
                ExistingWorkPolicy.KEEP,
                req,
            )
        }
    }
}

class TimedTickWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val settings = SettingsStore(applicationContext).load()
        return runCatching {
            val summary = SyncWorker.runOnce(
                applicationContext,
                captureTimedScreenshot = settings.timedScreenshotEnabled,
            )
            val cap = summary.timedCapture
            val capTxt = cap?.detail ?: if (settings.timedScreenshotEnabled) "未触发" else "已关闭定时截屏"
            val errTxt = summary.errors.joinToString("; ")
            DaemonStateHolder.update { cur ->
                cur.copy(
                    tickCount = cur.tickCount + 1,
                    lastTickAtMs = System.currentTimeMillis(),
                    capturedCount = cur.capturedCount + if (cap?.status == CaptureStatus.CAPTURED) 1 else 0,
                    lastCaptureDetail = capTxt,
                    lastError = errTxt,
                )
            }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}
