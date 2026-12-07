package com.mekcraft.everydaykeeper.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.mekcraft.everydaykeeper.data.local.AgentSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class RouteType {
    LAN_GATEWAY,
    TAILSCALE,
    WIREGUARD_RELAY,
    WIREGUARD_SAKURAFRP,
    CUSTOM,
}

data class RouteCandidate(
    val id: String,
    val name: String,
    val subtitle: String,
    val type: RouteType,
    val baseUrl: String,
    val priority: Int,
    val wifiOnly: Boolean = false,
)

data class RouteProbeStatus(
    val candidate: RouteCandidate,
    val reachable: Boolean,
    val rttMs: Long? = null,
    val mode: String = "",
    val error: String = "",
    val probedAtMs: Long = 0L,
)

data class RouteState(
    val activeRoute: RouteCandidate? = null,
    val pinnedRouteId: String? = null,
    val statuses: List<RouteProbeStatus> = emptyList(),
    val probing: Boolean = false,
    val lastProbedAtMs: Long = 0L,
)

object RouteManager {
    private const val PROBE_TTL_MS = 300_000L // 5 min
    private val probeMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val fastHttp = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .callTimeout(3, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(RouteState())
    val state: StateFlow<RouteState> = _state

    fun defaultCandidates(context: Context, settings: AgentSettings): List<RouteCandidate> {
        val embedded = EmbeddedWgManager.configuredTunnelMap(context)
        val relayEmb = embedded["relay"]
        val sakuraEmb = embedded["sakurafrp"]

        val list = mutableListOf(
            RouteCandidate(
                id = "rk3506-lan",
                name = "RK3506 家庭网关",
                subtitle = "192.168.10.142",
                type = RouteType.LAN_GATEWAY,
                baseUrl = "http://192.168.10.142:8780",
                priority = 1,
                wifiOnly = true,
            ),
            RouteCandidate(
                id = "tailscale-p2p",
                name = "Tailscale P2P",
                subtitle = "100.77.106.126",
                type = RouteType.TAILSCALE,
                baseUrl = "http://100.77.106.126:8780",
                priority = 2,
                wifiOnly = false,
            ),
            RouteCandidate(
                id = "wg-relay",
                name = if (relayEmb != null) "WireGuard Relay (内置)" else "WireGuard Relay",
                subtitle = if (relayEmb != null) "内置用户态 · ${relayEmb.second}" else "外部 WG · 192.168.99.3",
                type = RouteType.WIREGUARD_RELAY,
                baseUrl = if (relayEmb != null) "http://${relayEmb.first}" else "http://192.168.99.3:8780",
                priority = 3,
                wifiOnly = false,
            ),
            RouteCandidate(
                id = "wg-sakurafrp",
                name = if (sakuraEmb != null) "WireGuard SakuraFrp (内置)" else "WireGuard SakuraFrp",
                subtitle = if (sakuraEmb != null) "内置用户态 · ${sakuraEmb.second}" else "外部 WG · 10.88.0.1",
                type = RouteType.WIREGUARD_SAKURAFRP,
                baseUrl = if (sakuraEmb != null) "http://${sakuraEmb.first}" else "http://10.88.0.1:8780",
                priority = 4,
                wifiOnly = false,
            ),
        )
        val custom = settings.baseUrl.trim().trimEnd('/')
        if (custom.isNotBlank() && list.none { it.baseUrl.equals(custom, ignoreCase = true) }) {
            list.add(
                RouteCandidate(
                    id = "custom",
                    name = "自定义地址",
                    subtitle = custom.removePrefix("http://").removePrefix("https://"),
                    type = RouteType.CUSTOM,
                    baseUrl = custom,
                    priority = 5,
                    wifiOnly = false,
                )
            )
        }
        return list
    }

    fun setPinnedRoute(routeId: String?) {
        val cur = _state.value
        val pinnedCandidate = if (routeId != null) {
            cur.statuses.firstOrNull { it.candidate.id == routeId }?.candidate
        } else null
        _state.value = cur.copy(
            pinnedRouteId = routeId,
            activeRoute = pinnedCandidate ?: pickBest(cur.statuses, routeId),
        )
    }

    suspend fun resolveBaseUrl(context: Context, settings: AgentSettings): String {
        withContext(Dispatchers.IO) { EmbeddedWgManager.ensureStarted(context.applicationContext) }
        val cur = _state.value
        val candidates = defaultCandidates(context, settings)
        if (cur.pinnedRouteId != null) {
            val pinned = candidates.firstOrNull { it.id == cur.pinnedRouteId }
            if (pinned != null) return pinned.baseUrl
        }
        val now = System.currentTimeMillis()
        if (cur.activeRoute != null && (now - cur.lastProbedAtMs) < PROBE_TTL_MS) {
            return cur.activeRoute.baseUrl
        }
        val best = probeAll(context, settings, force = false)
        return best?.baseUrl ?: settings.baseUrl
    }

    suspend fun markFailedAndFailover(
        context: Context,
        settings: AgentSettings,
        failedUrl: String,
    ): String? {
        val best = probeAll(context, settings, force = true)
        if (best != null && !best.baseUrl.equals(failedUrl, ignoreCase = true)) {
            return best.baseUrl
        }
        return null
    }

    suspend fun probeAll(
        context: Context,
        settings: AgentSettings,
        force: Boolean = true,
    ): RouteCandidate? = probeMutex.withLock {
        val cur = _state.value
        val now = System.currentTimeMillis()
        if (!force && cur.activeRoute != null && (now - cur.lastProbedAtMs) < PROBE_TTL_MS) {
            return cur.activeRoute
        }
        _state.value = cur.copy(probing = true)
        withContext(Dispatchers.IO) { EmbeddedWgManager.ensureStarted(context.applicationContext) }
        val candidates = defaultCandidates(context, settings)
        val onWifi = isWifiConnected(context)
        val results = coroutineScope {
            candidates.map { cand ->
                async(Dispatchers.IO) {
                    if (cand.wifiOnly && !onWifi) {
                        RouteProbeStatus(
                            candidate = cand,
                            reachable = false,
                            error = "非 Wi-Fi",
                            probedAtMs = System.currentTimeMillis(),
                        )
                    } else {
                        probeSingle(cand, settings.authToken)
                    }
                }
            }.awaitAll()
        }
        val winner = pickBest(results, _state.value.pinnedRouteId)
        _state.value = _state.value.copy(
            activeRoute = winner,
            statuses = results,
            probing = false,
            lastProbedAtMs = System.currentTimeMillis(),
        )
        winner
    }

    private fun pickBest(statuses: List<RouteProbeStatus>, pinnedId: String?): RouteCandidate? {
        if (pinnedId != null) {
            val pinned = statuses.firstOrNull { it.candidate.id == pinnedId && it.reachable }
            if (pinned != null) return pinned.candidate
        }
        return statuses
            .filter { it.reachable }
            .minWithOrNull(
                compareBy<RouteProbeStatus> { effectiveRank(it) }
                    .thenBy { it.rttMs ?: Long.MAX_VALUE }
            )?.candidate
    }

    private fun effectiveRank(s: RouteProbeStatus): Int = when (s.candidate.type) {
        RouteType.LAN_GATEWAY -> 1
        RouteType.TAILSCALE -> if (s.mode == "relay") 5 else 2
        RouteType.WIREGUARD_RELAY -> 3
        RouteType.WIREGUARD_SAKURAFRP -> 4
        RouteType.CUSTOM -> 6
    }

    private fun probeSingle(cand: RouteCandidate, token: String): RouteProbeStatus {
        val t0 = System.nanoTime()
        return try {
            val req = Request.Builder()
                .url("${cand.baseUrl.trimEnd('/')}/api/v1/net/probe")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            fastHttp.newCall(req).execute().use { resp ->
                val rttMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                if (!resp.isSuccessful) {
                    return RouteProbeStatus(
                        candidate = cand,
                        reachable = false,
                        rttMs = rttMs,
                        error = "HTTP ${resp.code}",
                        probedAtMs = System.currentTimeMillis(),
                    )
                }
                val body = resp.body?.string().orEmpty()
                val mode = runCatching {
                    json.parseToJsonElement(body).jsonObject["tailscale"]
                        ?.jsonObject?.get("mode")?.jsonPrimitive?.content.orEmpty()
                }.getOrDefault("")
                RouteProbeStatus(
                    candidate = cand,
                    reachable = true,
                    rttMs = rttMs,
                    mode = mode,
                    probedAtMs = System.currentTimeMillis(),
                )
            }
        } catch (t: Throwable) {
            val reason = when {
                t.message?.contains("timeout", ignoreCase = true) == true -> "超时"
                t.message?.contains("refused", ignoreCase = true) == true -> "拒绝连接"
                t.message?.contains("unreachable", ignoreCase = true) == true -> "不可达"
                else -> "离线"
            }
            RouteProbeStatus(
                candidate = cand,
                reachable = false,
                error = reason,
                probedAtMs = System.currentTimeMillis(),
            )
        }
    }

    private fun isWifiConnected(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }.getOrDefault(false)
    }
}
