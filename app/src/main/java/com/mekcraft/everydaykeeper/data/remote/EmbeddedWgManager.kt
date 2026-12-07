package com.mekcraft.everydaykeeper.data.remote

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

object EmbeddedWgManager {
    private const val CONFIG_FILE_NAME = "wg_tunnels.json"
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var proc: Process? = null

    @Volatile
    private var lastLogLine: String = ""

    fun configFile(context: Context): File = File(context.filesDir, CONFIG_FILE_NAME)

    fun configuredTunnelMap(context: Context): Map<String, Pair<String, String>> {
        val f = configFile(context)
        if (!f.exists() || f.length() == 0L) return emptyMap()
        return runCatching {
            val root = json.parseToJsonElement(f.readText()).jsonObject
            val arr = root["tunnels"]?.jsonArray ?: return emptyMap()
            buildMap {
                for (el in arr) {
                    val obj = el.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.content.orEmpty()
                    val listen = obj["listen"]?.jsonPrimitive?.content.orEmpty()
                    val endpoint = obj["endpoint"]?.jsonPrimitive?.content.orEmpty()
                    val priv = obj["private_key"]?.jsonPrimitive?.content.orEmpty()
                    if (name.isNotBlank() && listen.isNotBlank() && priv.isNotBlank()) {
                        put(name, listen to endpoint)
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun isRunning(): Boolean = proc?.isAlive == true

    fun lastLog(): String = lastLogLine

    fun ensureStarted(context: Context): Boolean {
        synchronized(lock) {
            if (proc?.isAlive == true) return true
            val tunnels = configuredTunnelMap(context)
            if (tunnels.isEmpty()) return false

            val bin = File(context.applicationInfo.nativeLibraryDir, "libwgproxy.so")
            if (!bin.exists()) {
                lastLogLine = "libwgproxy.so not found in ${context.applicationInfo.nativeLibraryDir}"
                return false
            }
            val cfg = configFile(context)
            return runCatching {
                val p = ProcessBuilder(bin.absolutePath, "--config", cfg.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                proc = p
                Thread({
                    runCatching {
                        p.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { line -> lastLogLine = line }
                        }
                    }
                }, "wgproxy-log").apply { isDaemon = true }.start()
                Thread.sleep(350)
                p.isAlive
            }.getOrElse { err ->
                lastLogLine = "start failed: ${err.message}"
                false
            }
        }
    }

    fun restart(context: Context): Boolean {
        stop()
        return ensureStarted(context)
    }

    fun stop() {
        synchronized(lock) {
            runCatching { proc?.destroy() }
            proc = null
        }
    }
}
