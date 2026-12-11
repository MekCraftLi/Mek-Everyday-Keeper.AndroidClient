package com.mekcraft.everydaykeeper.core.blelock

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin RFC 1761 Bluetooth HCI Snoop (`btsnoop_hci.log` / `.cfa`) parser.
 * Extracts ACL -> L2CAP (CID 0x0004 ATT) GATT Write/Notify events, discovers
 * handle-to-UUID mappings, reassembles chunked BLE lock frames, and runs
 * [BleLockProtocolAnalyzer] across the full session.
 */
object BtsnoopParser {

    private val MAGIC = "btsnoop\u0000".toByteArray(Charsets.US_ASCII)
    // Standard Android/BlueZ btsnoop epoch delta (0000-01-01 -> 1970-01-01 in microseconds)
    const val BTSNOOP_EPOCH_DELTA_US: Long = 0x00dcddb30f2f8000L

    private data class AttChunk(
        val timestampMs: Long,
        val direction: FrameDirection,
        val handle: Int,
        val uuid: String?,
        val payload: ByteArray,
    )

    private class L2capAssembler(
        val expectedLen: Int,
        val cid: Int,
        val timestampMs: Long,
        val direction: FrameDirection,
    ) {
        val buf = ByteArrayOutputStream()
        fun append(bytes: ByteArray, off: Int, len: Int) {
            buf.write(bytes, off, len)
        }
        fun isComplete(): Boolean = buf.size() >= expectedLen
    }

    fun parse(
        input: InputStream,
        sourceName: String = "btsnoop_hci.log",
        aesKeyBytes: ByteArray? = null,
        sm4KeyBytes: ByteArray? = null,
        maxBytes: Int = 32 * 1024 * 1024,
    ): BtsnoopAnalysisResult {
        val all = readBounded(input, maxBytes)
        return parseBytes(all, sourceName, aesKeyBytes, sm4KeyBytes)
    }

    fun parseBytes(
        data: ByteArray,
        sourceName: String = "btsnoop_hci.log",
        aesKeyBytes: ByteArray? = null,
        sm4KeyBytes: ByteArray? = null,
    ): BtsnoopAnalysisResult {
        val warnings = mutableListOf<String>()
        if (data.size < 16) {
            return emptyResult(sourceName, listOf("文件过小 (${data.size}B)，不是有效的 BTSnoop 日志"))
        }
        for (i in 0 until 8) {
            if (data[i] != MAGIC[i]) {
                return emptyResult(sourceName, listOf("文件魔数不匹配 (非 RFC 1761 btsnoop\\0 格式)"))
            }
        }

        val hdr = ByteBuffer.wrap(data, 0, 16).order(ByteOrder.BIG_ENDIAN)
        val version = hdr.getInt(8)
        val datalink = hdr.getInt(12)
        if (version != 1) {
            warnings.add("非标准 btsnoop 版本号: $version (期望 1)")
        }
        if (datalink != 1002 && datalink != 1001) {
            warnings.add("datalink=$datalink，按 HCI UART (1002) 兼容解析")
        }

        var pos = 16
        var totalRecords = 0
        var aclPackets = 0
        var attEvents = 0

        val handleToUuid = linkedMapOf<Int, String>()
        val l2capAssemblers = mutableMapOf<Pair<Int, FrameDirection>, L2capAssembler>()
        val rawAttChunks = mutableListOf<AttChunk>()

        while (pos + 24 <= data.size) {
            val recHdr = ByteBuffer.wrap(data, pos, 24).slice().order(ByteOrder.BIG_ENDIAN)
            val inclLen = recHdr.getInt(4)
            val flags = recHdr.getInt(8)
            val tsUs = recHdr.getLong(16)
            pos += 24

            if (inclLen < 0 || pos + inclLen > data.size) {
                warnings.add("第 ${totalRecords + 1} 条记录在偏移 $pos 处截断，停止后续读取")
                break
            }

            totalRecords++
            val tsMs = if (tsUs > BTSNOOP_EPOCH_DELTA_US) {
                (tsUs - BTSNOOP_EPOCH_DELTA_US) / 1000L
            } else {
                0L
            }
            val isReceived = (flags and 0x01) != 0
            val isCmdOrEvent = (flags and 0x02) != 0
            val direction = if (isReceived) FrameDirection.LOCK_TO_APP else FrameDirection.APP_TO_LOCK

            val pktStart: Int
            val pktLen: Int
            val isAcl: Boolean

            if (datalink == 1001) {
                isAcl = !isCmdOrEvent
                pktStart = pos
                pktLen = inclLen
            } else {
                // HCI UART H4 (1002): first byte is packet indicator (0x02 = ACL Data)
                isAcl = inclLen >= 5 && (data[pos].toInt() and 0xFF) == 0x02
                pktStart = pos + 1
                pktLen = inclLen - 1
            }

            if (isAcl && pktLen >= 4) {
                aclPackets++
                val handleFlags = u16Le(data, pktStart)
                val connHandle = handleFlags and 0x0FFF
                val pbFlag = (handleFlags ushr 12) and 0x03
                val aclLen = u16Le(data, pktStart + 2)
                val payloadStart = pktStart + 4
                val avail = minOf(aclLen, pktLen - 4)

                if (avail > 0) {
                    val key = connHandle to direction
                    if (pbFlag == 0x01) {
                        // Continuation L2CAP fragment
                        val asm = l2capAssemblers[key]
                        if (asm != null) {
                            asm.append(data, payloadStart, avail)
                            if (asm.isComplete()) {
                                l2capAssemblers.remove(key)
                                if (asm.cid == 0x0004) {
                                    attEvents++
                                    processAttPdu(
                                        pdu = asm.buf.toByteArray().copyOf(asm.expectedLen),
                                        timestampMs = asm.timestampMs,
                                        direction = asm.direction,
                                        handleToUuid = handleToUuid,
                                        outChunks = rawAttChunks,
                                    )
                                }
                            }
                        }
                    } else if (avail >= 4) {
                        // First L2CAP fragment
                        val l2capLen = u16Le(data, payloadStart)
                        val l2capCid = u16Le(data, payloadStart + 2)
                        val l2capDataStart = payloadStart + 4
                        val l2capDataLen = avail - 4
                        if (l2capDataLen >= l2capLen) {
                            if (l2capCid == 0x0004 && l2capLen > 0) {
                                attEvents++
                                val pdu = data.copyOfRange(l2capDataStart, l2capDataStart + l2capLen)
                                processAttPdu(pdu, tsMs, direction, handleToUuid, rawAttChunks)
                            }
                        } else if (l2capLen > 0) {
                            val asm = L2capAssembler(l2capLen, l2capCid, tsMs, direction)
                            asm.append(data, l2capDataStart, l2capDataLen)
                            l2capAssemblers[key] = asm
                        }
                    }
                }
            }

            pos += inclLen
        }

        val frames = reassembleAndDecode(rawAttChunks, handleToUuid, aesKeyBytes, sm4KeyBytes)
        val detectedProtocols = frames.map { it.protocol }
            .filter { it != LockProtocol.UNKNOWN }
            .distinct()
            .ifEmpty {
                // Infer from discovered UUIDs even if no frames matched
                val uuids = handleToUuid.values.map { BleLockProtocolAnalyzer.normalizeShortUuid(it) }.toSet()
                buildList {
                    if ("1910" in uuids || "FFF4" in uuids) add(LockProtocol.TTLOCK)
                    if ("AFF0" in uuids || "AFF1" in uuids || "AFF2" in uuids) add(LockProtocol.ZFLK)
                    if ("FFF0" in uuids) add(LockProtocol.QMLOCKER)
                }
            }

        val timestamps = frames.mapNotNull { it.timestampMs }.filter { it > 0L }
        val durationMs = if (timestamps.size >= 2) timestamps.max() - timestamps.min() else 0L
        val passCount = frames.count { it.checksumValid == true }
        val failCount = frames.count { it.checksumValid == false }
        val findings = BleLockProtocolAnalyzer.auditSecurity(emptyList(), frames)

        val handleMapStr = linkedMapOf<String, String>()
        handleToUuid.forEach { (h, uuid) ->
            val short = BleLockProtocolAnalyzer.normalizeShortUuid(uuid)
            val hint = BleLockProtocolAnalyzer.protocolHintForUuid(uuid)
            handleMapStr["0x%04X".format(h)] = if (hint != null) "$short ($hint)" else short
        }

        return BtsnoopAnalysisResult(
            sourceName = sourceName,
            totalRecords = totalRecords,
            aclPackets = aclPackets,
            attEvents = attEvents,
            reassembledFrames = frames.size,
            detectedProtocols = detectedProtocols,
            discoveredHandles = handleMapStr,
            frames = frames,
            durationMs = durationMs,
            checksumPassCount = passCount,
            checksumFailCount = failCount,
            findings = findings,
            warnings = warnings,
        )
    }

    private fun processAttPdu(
        pdu: ByteArray,
        timestampMs: Long,
        direction: FrameDirection,
        handleToUuid: MutableMap<Int, String>,
        outChunks: MutableList<AttChunk>,
    ) {
        if (pdu.isEmpty()) return
        val opcode = pdu[0].toInt() and 0xFF
        when (opcode) {
            // ATT_READ_BY_TYPE_RSP (Characteristic declarations: [declHandle 2B][props 1B][valHandle 2B][UUID 2B/16B])
            0x09 -> if (pdu.size >= 2) {
                val itemLen = pdu[1].toInt() and 0xFF
                if (itemLen == 7 || itemLen == 21) {
                    var off = 2
                    while (off + itemLen <= pdu.size) {
                        val valHandle = u16Le(pdu, off + 3)
                        val uuid = if (itemLen == 7) {
                            "%04X".format(u16Le(pdu, off + 5))
                        } else {
                            formatUuid128Le(pdu, off + 5)
                        }
                        handleToUuid[valHandle] = uuid
                        off += itemLen
                    }
                }
            }
            // ATT_READ_BY_GROUP_TYPE_RSP (Primary service declarations)
            0x11 -> if (pdu.size >= 2) {
                val itemLen = pdu[1].toInt() and 0xFF
                if (itemLen == 6 || itemLen == 20) {
                    var off = 2
                    while (off + itemLen <= pdu.size) {
                        val startHandle = u16Le(pdu, off)
                        val uuid = if (itemLen == 6) {
                            "%04X".format(u16Le(pdu, off + 4))
                        } else {
                            formatUuid128Le(pdu, off + 4)
                        }
                        handleToUuid.putIfAbsent(startHandle, uuid)
                        off += itemLen
                    }
                }
            }
            // Write Request (0x12) & Write Command (0x52)
            0x12, 0x52 -> if (pdu.size > 3) {
                val handle = u16Le(pdu, 1)
                val value = pdu.copyOfRange(3, pdu.size)
                // Ignore 2-byte CCCD writes (01 00 / 02 00 / 00 00)
                if (!(value.size == 2 && (value[0].toInt() in 0..2) && value[1].toInt() == 0)) {
                    outChunks.add(
                        AttChunk(
                            timestampMs = timestampMs,
                            direction = FrameDirection.APP_TO_LOCK,
                            handle = handle,
                            uuid = handleToUuid[handle],
                            payload = value,
                        ),
                    )
                }
            }
            // Handle Value Notification (0x1B) & Indication (0x1D)
            0x1B, 0x1D -> if (pdu.size > 3) {
                val handle = u16Le(pdu, 1)
                val value = pdu.copyOfRange(3, pdu.size)
                outChunks.add(
                    AttChunk(
                        timestampMs = timestampMs,
                        direction = FrameDirection.LOCK_TO_APP,
                        handle = handle,
                        uuid = handleToUuid[handle],
                        payload = value,
                    ),
                )
            }
        }
    }

    private fun reassembleAndDecode(
        chunks: List<AttChunk>,
        handleToUuid: Map<Int, String>,
        aesKeyBytes: ByteArray?,
        sm4KeyBytes: ByteArray?,
    ): List<DecodedLockFrame> {
        val decoded = mutableListOf<DecodedLockFrame>()
        val pendingByKey = linkedMapOf<Pair<Int, FrameDirection>, MutableList<AttChunk>>()

        fun flushKey(key: Pair<Int, FrameDirection>) {
            val list = pendingByKey.remove(key) ?: return
            if (list.isEmpty()) return
            val merged = ByteArrayOutputStream()
            list.forEach { merged.write(it.payload) }
            val first = list.first()
            val uuid = first.uuid ?: handleToUuid[first.handle]
            val protoHint = when (uuid?.let { BleLockProtocolAnalyzer.normalizeShortUuid(it) }) {
                "FFF4" -> LockProtocol.TTLOCK
                "AFF1", "AFF2" -> LockProtocol.ZFLK
                else -> null
            }
            decoded.add(
                BleLockProtocolAnalyzer.decodeFrame(
                    rawBytes = merged.toByteArray(),
                    protocolHint = protoHint,
                    direction = first.direction,
                    aesKeyBytes = aesKeyBytes,
                    sm4KeyBytes = sm4KeyBytes,
                    index = decoded.size + 1,
                    timestampMs = first.timestampMs.takeIf { it > 0L },
                    attHandle = "0x%04X".format(first.handle),
                    attUuid = uuid,
                ),
            )
        }

        for (chunk in chunks) {
            val key = chunk.handle to chunk.direction
            val p = chunk.payload
            val existing = pendingByKey[key]

            val startsTtlock = p.size >= 2 && (p[0].toInt() and 0xFF) == 0x7F && (p[1].toInt() and 0xFF) == 0x5A
            val startsQm = p.size >= 4 &&
                (p[0].toInt() and 0xFF) == 0xEF &&
                (p[1].toInt() and 0xFF) == 0x01 &&
                (p[2].toInt() and 0xFF) == 0xEE &&
                (p[3].toInt() and 0xFF) == 0x02

            if (existing != null) {
                if (startsTtlock || startsQm) {
                    flushKey(key)
                    pendingByKey[key] = mutableListOf(chunk)
                } else {
                    existing.add(chunk)
                }
            } else {
                pendingByKey[key] = mutableListOf(chunk)
            }

            // Check if current buffered frame for key is now complete
            val cur = pendingByKey[key] ?: continue
            val curBytes = concatChunks(cur)
            if (isCompleteTtlock(curBytes) || isCompleteQm(curBytes)) {
                flushKey(key)
            } else if (!looksLikeMultiChunkStart(curBytes)) {
                // Single-packet protocol (e.g., ZFLK or generic GATT payload)
                flushKey(key)
            }
        }

        // Flush any remaining incomplete buffers
        pendingByKey.keys.toList().forEach { flushKey(it) }
        return decoded
    }

    private fun concatChunks(chunks: List<AttChunk>): ByteArray {
        val out = ByteArrayOutputStream()
        for (c in chunks) out.write(c.payload)
        return out.toByteArray()
    }

    private fun looksLikeMultiChunkStart(bytes: ByteArray): Boolean {
        if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0x7F && (bytes[1].toInt() and 0xFF) == 0x5A) {
            return true
        }
        if (bytes.size >= 4 &&
            (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0x01 &&
            (bytes[2].toInt() and 0xFF) == 0xEE &&
            (bytes[3].toInt() and 0xFF) == 0x02
        ) {
            return true
        }
        return false
    }

    private fun isCompleteTtlock(bytes: ByteArray): Boolean {
        if (bytes.size < 15) return false
        if ((bytes[0].toInt() and 0xFF) != 0x7F || (bytes[1].toInt() and 0xFF) != 0x5A) return false
        val dataLen = bytes[11].toInt() and 0xFF
        val expected = 15 + dataLen
        if (bytes.size < expected) return false
        val crcActual = bytes[expected - 3].toInt() and 0xFF
        return BleLockCrypto.crc8Maxim(bytes, 0, expected - 3) == crcActual
    }

    private fun isCompleteQm(bytes: ByteArray): Boolean {
        if (bytes.size < 14) return false
        if ((bytes[0].toInt() and 0xFF) != 0xEF ||
            (bytes[1].toInt() and 0xFF) != 0x01 ||
            (bytes[2].toInt() and 0xFF) != 0xEE ||
            (bytes[3].toInt() and 0xFF) != 0x02
        ) {
            return false
        }
        val encLen = BleLockCrypto.uint16Be(bytes, 8)
        return bytes.size >= encLen + 14
    }

    private fun u16Le(data: ByteArray, off: Int): Int =
        (data[off].toInt() and 0xFF) or ((data[off + 1].toInt() and 0xFF) shl 8)

    private fun formatUuid128Le(data: ByteArray, off: Int): String {
        val rev = ByteArray(16) { i -> data[off + 15 - i] }
        val h = BleLockCrypto.bytesToHex(rev)
        return "${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20, 32)}"
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < maxBytes) {
            val n = input.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (n <= 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    private fun emptyResult(sourceName: String, warnings: List<String>) = BtsnoopAnalysisResult(
        sourceName = sourceName,
        totalRecords = 0,
        aclPackets = 0,
        attEvents = 0,
        reassembledFrames = 0,
        detectedProtocols = emptyList(),
        discoveredHandles = emptyMap(),
        frames = emptyList(),
        warnings = warnings,
    )
}
