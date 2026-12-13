package com.mekcraft.everydaykeeper.data.local

import android.content.Context
import android.os.Build

data class AgentSettings(
    val baseUrl: String,
    val authToken: String,
    val deviceId: String,
    val deviceName: String,
    val wifiOnlyMedia: Boolean,
    val timedScreenshotEnabled: Boolean = true,
    val screenshotIntervalSec: Int = 60,
    val daemonEnabled: Boolean = true,
    val albumSyncEnabled: Boolean = true,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("keeper_settings", Context.MODE_PRIVATE)

    fun load(): AgentSettings {
        val defaultModel = Build.MODEL?.ifBlank { "Android" } ?: "Android"
        val defaultId = "android-" + defaultModel.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        return AgentSettings(
            baseUrl = prefs.getString("base_url", "http://100.77.106.126:8780") ?: "http://100.77.106.126:8780",
            authToken = prefs.getString("auth_token", "") ?: "",
            deviceId = prefs.getString("device_id", defaultId) ?: defaultId,
            deviceName = prefs.getString("device_name", defaultModel) ?: defaultModel,
            wifiOnlyMedia = prefs.getBoolean("wifi_only_media", true),
            timedScreenshotEnabled = prefs.getBoolean("timed_screenshot_enabled", true),
            screenshotIntervalSec = prefs.getInt("screenshot_interval_sec", 60).coerceIn(15, 3600),
            daemonEnabled = prefs.getBoolean("daemon_enabled", true),
            albumSyncEnabled = prefs.getBoolean("album_sync_enabled", true),
        )
    }

    fun save(s: AgentSettings) {
        prefs.edit()
            .putString("base_url", s.baseUrl.trim().trimEnd('/'))
            .putString("auth_token", s.authToken.trim())
            .putString("device_id", s.deviceId.trim())
            .putString("device_name", s.deviceName.trim())
            .putBoolean("wifi_only_media", s.wifiOnlyMedia)
            .putBoolean("timed_screenshot_enabled", s.timedScreenshotEnabled)
            .putInt("screenshot_interval_sec", s.screenshotIntervalSec.coerceIn(15, 3600))
            .putBoolean("daemon_enabled", s.daemonEnabled)
            .putBoolean("album_sync_enabled", s.albumSyncEnabled)
            .apply()
    }
}
