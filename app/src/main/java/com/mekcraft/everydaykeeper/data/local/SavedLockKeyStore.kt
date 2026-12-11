package com.mekcraft.everydaykeeper.data.local

import android.content.Context
import com.mekcraft.everydaykeeper.core.blelock.LockProtocol
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class SavedLockKey(
    val id: String,
    val label: String,
    val lockMac: String,
    val protocol: LockProtocol,
    val lockData: String,
    val aesKeyHex: String? = null,
    val validFromMs: Long? = null,
    val validUntilMs: Long? = null,
    val isAdmin: Boolean = false,
    val savedAtMs: Long = System.currentTimeMillis(),
)

@Serializable
data class UnlockLogEntry(
    val id: String,
    val lockLabel: String,
    val lockMac: String,
    val protocol: LockProtocol,
    val unlockedAtMs: Long,
    val success: Boolean,
    val message: String,
    val batteryPct: Int? = null,
    val totalMs: Long = 0L,
)

/**
 * Local-only keychain for user-imported door lock `lockData` credentials
 * and unlock timestamp history. Stored privately in app SharedPreferences.
 */
class SavedLockKeyStore(context: Context) {
    private val prefs = context.getSharedPreferences("keeper_ble_lock_keys", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun loadAll(): List<SavedLockKey> {
        val raw = prefs.getString("keys_json", null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<SavedLockKey>>(raw) }
            .getOrDefault(emptyList())
            .sortedByDescending { it.savedAtMs }
    }

    fun upsert(key: SavedLockKey): List<SavedLockKey> {
        val cur = loadAll().filterNot {
            it.id == key.id || (it.lockMac.isNotBlank() && it.lockMac.equals(key.lockMac, ignoreCase = true))
        }
        val next = listOf(key) + cur
        prefs.edit().putString("keys_json", json.encodeToString(next)).apply()
        return next
    }

    fun delete(id: String): List<SavedLockKey> {
        val next = loadAll().filterNot { it.id == id }
        prefs.edit().putString("keys_json", json.encodeToString(next)).apply()
        return next
    }

    fun loadUnlockLogs(): List<UnlockLogEntry> {
        val raw = prefs.getString("unlock_logs_json", null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<UnlockLogEntry>>(raw) }
            .getOrDefault(emptyList())
            .sortedByDescending { it.unlockedAtMs }
    }

    fun appendUnlockLog(entry: UnlockLogEntry): List<UnlockLogEntry> {
        val next = (listOf(entry) + loadUnlockLogs()).take(100)
        prefs.edit().putString("unlock_logs_json", json.encodeToString(next)).apply()
        return next
    }
}
