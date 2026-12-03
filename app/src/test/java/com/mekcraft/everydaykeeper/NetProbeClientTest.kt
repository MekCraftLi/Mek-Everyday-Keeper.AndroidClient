package com.mekcraft.everydaykeeper

import com.mekcraft.everydaykeeper.data.remote.KeeperApiClient
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetProbeClientTest {
    @Test
    fun probeNetworkParsesDirectAndSpeedCorrectly() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val infoJson = """
                {
                  "status":"ok",
                  "server_time_ms":1796285000000,
                  "client_ip":"100.109.240.13",
                  "tailscale":{
                    "detected":true,
                    "mode":"direct",
                    "peer_name":"RMX3700",
                    "cur_addr":"192.168.10.148:47125",
                    "relay":"tok",
                    "online":true
                  }
                }
            """.trimIndent()
            repeat(3) {
                server.enqueue(MockResponse().setResponseCode(200).setBody(infoJson))
            }
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(Buffer().write(ByteArray(32768) { 42 }))
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"status":"ok","received_bytes":32768,"client_ip":"100.109.240.13","tailscale":{"detected":true,"mode":"direct","peer_name":"RMX3700","cur_addr":"192.168.10.148:47125","relay":"tok","online":true}}""")
            )

            val client = KeeperApiClient()
            val res = client.probeNetwork(server.url("/").toString(), "tok-1", sampleBytes = 32768, measureBandwidth = true)
            assertTrue(res.isSuccess)
            val diag = res.getOrThrow()
            assertEquals("direct", diag.tailscale.mode)
            assertEquals("192.168.10.148:47125", diag.tailscale.curAddr)
            assertEquals("tok", diag.tailscale.relay)
            assertTrue(diag.avgRttMs >= 0.0)
            assertTrue((diag.downloadBps ?: 0.0) > 0.0)
            assertTrue((diag.uploadBps ?: 0.0) > 0.0)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun probeNetworkParsesRelayModeWhenQuickChecked() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val relayJson = """
                {
                  "status":"ok",
                  "client_ip":"100.109.240.13",
                  "tailscale":{"detected":true,"mode":"relay","peer_name":"RMX3700","cur_addr":"","relay":"hkg","online":true}
                }
            """.trimIndent()
            repeat(3) {
                server.enqueue(MockResponse().setResponseCode(200).setBody(relayJson))
            }
            val client = KeeperApiClient()
            val res = client.probeNetwork(server.url("/").toString(), "tok-1", measureBandwidth = false)
            assertTrue(res.isSuccess)
            val diag = res.getOrThrow()
            assertEquals("relay", diag.tailscale.mode)
            assertEquals("hkg", diag.tailscale.relay)
            assertEquals(null, diag.downloadBps)
            assertEquals(null, diag.uploadBps)
        } finally {
            server.shutdown()
        }
    }
}
