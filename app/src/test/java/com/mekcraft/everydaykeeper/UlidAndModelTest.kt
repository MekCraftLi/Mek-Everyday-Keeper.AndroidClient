package com.mekcraft.everydaykeeper

import com.mekcraft.everydaykeeper.core.model.DevicePayload
import com.mekcraft.everydaykeeper.core.model.IngestEventsRequest
import com.mekcraft.everydaykeeper.core.model.WindowEventPayload
import com.mekcraft.everydaykeeper.core.ulid.Ulid
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UlidAndModelTest {
    @Test
    fun ulidIs26CharsAndValidBase32() {
        val a = Ulid.generate(1700000000000L)
        val b = Ulid.generate(1700000001000L)
        assertEquals(26, a.length)
        assertEquals(26, b.length)
        assertTrue(b > a)
        assertTrue(a.all { it in "0123456789ABCDEFGHJKMNPQRSTVWXYZ" })
    }

    @Test
    fun ingestEventsJsonMatchesServerSnakeCaseContract() {
        val req = IngestEventsRequest(
            device = DevicePayload(
                id = "android-rmx3700",
                name = "RMX3700",
                os = "android",
                lastSeenAt = 1796280000000L,
            ),
            windowEvents = listOf(
                WindowEventPayload(
                    id = Ulid.generate(),
                    deviceId = "android-rmx3700",
                    startAt = 1796279900000L,
                    endAt = 1796280000000L,
                    durationMs = 100000L,
                    processName = "com.tencent.mm",
                    windowTitle = "微信",
                    isIdle = false,
                )
            ),
        )
        val raw = Json { encodeDefaults = true }.encodeToString(req)
        assertTrue(raw.contains("\"window_events\""))
        assertTrue(raw.contains("\"device_id\":\"android-rmx3700\""))
        assertTrue(raw.contains("\"process_name\":\"com.tencent.mm\""))
        assertTrue(raw.contains("\"is_idle\":false"))
    }
}
