package com.mekcraft.everydaykeeper.collector

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.PowerManager
import com.mekcraft.everydaykeeper.data.local.KeeperDao
import com.mekcraft.everydaykeeper.data.local.LocalMetricEntity
import com.mekcraft.everydaykeeper.data.local.SyncCursorEntity
import kotlin.math.max

class DeviceMetricsCollector(
    private val context: Context,
    private val dao: KeeperDao,
) {
    companion object {
        private const val KEY_TRAFFIC_TS = "metrics_last_traffic_ts"
        private const val KEY_TRAFFIC_RX = "metrics_last_rx_bytes"
        private const val KEY_TRAFFIC_TX = "metrics_last_tx_bytes"
    }

    suspend fun collect(deviceId: String, nowMs: Long = System.currentTimeMillis()): List<LocalMetricEntity> {
        val samples = mutableListOf<LocalMetricEntity>()

        // 1. Battery level, charging state & battery temperature
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (intent != null) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level >= 0 && scale > 0) {
                val pct = (level * 100.0) / scale
                samples.add(LocalMetricEntity(deviceId = deviceId, metric = "battery.level_pct", ts = nowMs, value = pct))
            }
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = if (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL) 1.0 else 0.0
            samples.add(LocalMetricEntity(deviceId = deviceId, metric = "battery.charging", ts = nowMs, value = charging))

            val tempTenth = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            if (tempTenth != Int.MIN_VALUE) {
                samples.add(LocalMetricEntity(deviceId = deviceId, metric = "battery.temp_c", ts = nowMs, value = tempTenth / 10.0))
            }
        }

        // 2. Screen interactive state
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null) {
            samples.add(
                LocalMetricEntity(
                    deviceId = deviceId,
                    metric = "screen.on",
                    ts = nowMs,
                    value = if (pm.isInteractive) 1.0 else 0.0,
                )
            )
        }

        // 3. RAM usage
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            if (memInfo.totalMem > 0) {
                val usedBytes = max(0L, memInfo.totalMem - memInfo.availMem)
                val usedPct = (usedBytes * 100.0) / memInfo.totalMem
                val usedMb = usedBytes / (1024.0 * 1024.0)
                samples.add(LocalMetricEntity(deviceId = deviceId, metric = "mem.usage_pct", ts = nowMs, value = usedPct))
                samples.add(LocalMetricEntity(deviceId = deviceId, metric = "mem.used_mb", ts = nowMs, value = usedMb))
            }
        }

        // 4. Wi-Fi transport state (1.0 = Wi-Fi, 0.0 = Cellular/Other)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            samples.add(
                LocalMetricEntity(
                    deviceId = deviceId,
                    metric = "network.wifi",
                    ts = nowMs,
                    value = if (isWifi) 1.0 else 0.0,
                )
            )
        }

        // 5. Persisted delta network Rx/Tx bytes per second (survives across Worker/Daemon cycles)
        val rxNow = TrafficStats.getTotalRxBytes()
        val txNow = TrafficStats.getTotalTxBytes()
        if (rxNow >= 0 && txNow >= 0) {
            val prevTs = dao.getCursor(KEY_TRAFFIC_TS)
            val prevRx = dao.getCursor(KEY_TRAFFIC_RX)
            val prevTx = dao.getCursor(KEY_TRAFFIC_TX)
            if (prevTs != null && prevRx != null && prevTx != null && nowMs > prevTs && rxNow >= prevRx && txNow >= prevTx) {
                val dtSec = max(1.0, (nowMs - prevTs) / 1000.0)
                val rxBps = (rxNow - prevRx) / dtSec
                val txBps = (txNow - prevTx) / dtSec
                samples.add(LocalMetricEntity(deviceId = deviceId, metric = "net.rx_bps", ts = nowMs, value = rxBps))
                samples.add(LocalMetricEntity(deviceId = deviceId, metric = "net.tx_bps", ts = nowMs, value = txBps))
            }
            dao.putCursor(SyncCursorEntity(KEY_TRAFFIC_TS, nowMs))
            dao.putCursor(SyncCursorEntity(KEY_TRAFFIC_RX, rxNow))
            dao.putCursor(SyncCursorEntity(KEY_TRAFFIC_TX, txNow))
        }

        if (samples.isNotEmpty()) {
            dao.insertMetrics(samples)
        }
        return samples
    }
}
