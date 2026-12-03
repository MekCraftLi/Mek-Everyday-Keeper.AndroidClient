package com.mekcraft.everydaykeeper.collector

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.PowerManager
import com.mekcraft.everydaykeeper.data.local.KeeperDao
import com.mekcraft.everydaykeeper.data.local.LocalMetricEntity
import kotlin.math.max

class DeviceMetricsCollector(
    private val context: Context,
    private val dao: KeeperDao,
) {
    private var lastTrafficAtMs: Long = 0L
    private var lastRxBytes: Long = -1L
    private var lastTxBytes: Long = -1L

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

        // 3. System-wide network Rx/Tx bytes per second since last sample
        val rxNow = TrafficStats.getTotalRxBytes()
        val txNow = TrafficStats.getTotalTxBytes()
        if (rxNow >= 0 && txNow >= 0 && lastRxBytes >= 0 && lastTxBytes >= 0 && nowMs > lastTrafficAtMs) {
            val dtSec = max(0.1, (nowMs - lastTrafficAtMs) / 1000.0)
            val rxBps = max(0.0, (rxNow - lastRxBytes) / dtSec)
            val txBps = max(0.0, (txNow - lastTxBytes) / dtSec)
            samples.add(LocalMetricEntity(deviceId = deviceId, metric = "net.rx_bps", ts = nowMs, value = rxBps))
            samples.add(LocalMetricEntity(deviceId = deviceId, metric = "net.tx_bps", ts = nowMs, value = txBps))
        }
        if (rxNow >= 0 && txNow >= 0) {
            lastRxBytes = rxNow
            lastTxBytes = txNow
            lastTrafficAtMs = nowMs
        }

        if (samples.isNotEmpty()) {
            dao.insertMetrics(samples)
        }
        return samples
    }
}
