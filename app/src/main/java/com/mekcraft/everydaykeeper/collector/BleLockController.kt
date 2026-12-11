package com.mekcraft.everydaykeeper.collector

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import com.mekcraft.everydaykeeper.core.blelock.BleLockCrypto
import com.mekcraft.everydaykeeper.core.blelock.BleLockFrameBuilder
import com.mekcraft.everydaykeeper.core.blelock.BleLockProtocolAnalyzer
import com.mekcraft.everydaykeeper.core.blelock.DecodedLockFrame
import com.mekcraft.everydaykeeper.core.blelock.FrameDirection
import com.mekcraft.everydaykeeper.core.blelock.LockProtocol
import com.mekcraft.everydaykeeper.core.blelock.TtlockKeyMaterial
import com.mekcraft.everydaykeeper.data.local.SavedLockKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

data class LockUnlockResult(
    val success: Boolean,
    val message: String,
    val lockMac: String,
    val protocol: LockProtocol,
    val batteryPct: Int? = null,
    val connectRttMs: Long = 0L,
    val totalMs: Long = 0L,
    val frames: List<DecodedLockFrame> = emptyList(),
)

/**
 * Performs active BLE door-lock unlock using user-saved `lockData` credentials
 * (TTLock V3 full challenge-response + auto time-calibration; ZFLK AFF1/AFF2),
 * capturing every sent/received frame for automatic communication report generation.
 */
object BleLockController {

    private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

    @SuppressLint("MissingPermission")
    suspend fun unlock(
        context: Context,
        savedKey: SavedLockKey,
        overrideBleAddress: String? = null,
        onProgress: (String) -> Unit = {},
    ): LockUnlockResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val targetAddr = (overrideBleAddress?.takeIf { it.isNotBlank() } ?: savedKey.lockMac).trim().uppercase()

        if (!BleLockScanner.hasBlePermissions(context)) {
            return@withContext LockUnlockResult(
                success = false,
                message = "缺少蓝牙权限 (BLUETOOTH_SCAN / BLUETOOTH_CONNECT)",
                lockMac = targetAddr,
                protocol = savedKey.protocol,
            )
        }
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = mgr?.adapter
        if (adapter == null || !adapter.isEnabled) {
            return@withContext LockUnlockResult(
                success = false,
                message = "系统蓝牙未开启",
                lockMac = targetAddr,
                protocol = savedKey.protocol,
            )
        }

        // Stop active scan before GATT connection to avoid Android BLE 133 errors
        BleLockScanner.stopScan(context)

        return@withContext when (savedKey.protocol) {
            LockProtocol.TTLOCK -> unlockTtlock(context, adapter, savedKey, targetAddr, startMs, onProgress)
            LockProtocol.ZFLK -> unlockZflk(context, adapter, savedKey, targetAddr, startMs, onProgress)
            else -> LockUnlockResult(
                success = false,
                message = "当前一键开锁支持 TTLock (KJX/YD) 与 ZFLK 协议，${savedKey.protocol.displayName} 暂仅支持通信解析",
                lockMac = targetAddr,
                protocol = savedKey.protocol,
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun unlockTtlock(
        context: Context,
        adapter: android.bluetooth.BluetoothAdapter,
        savedKey: SavedLockKey,
        targetAddr: String,
        startMs: Long,
        onProgress: (String) -> Unit,
    ): LockUnlockResult {
        val keyMat = BleLockFrameBuilder.parseTtlockKeyMaterial(savedKey.lockData).getOrElse { err ->
            return LockUnlockResult(
                success = false,
                message = "lockData 解析失败：${err.message}",
                lockMac = targetAddr,
                protocol = LockProtocol.TTLOCK,
            )
        }

        val remote = runCatching { adapter.getRemoteDevice(targetAddr) }.getOrElse {
            return LockUnlockResult(
                success = false,
                message = "无效门锁 MAC 地址: $targetAddr",
                lockMac = targetAddr,
                protocol = LockProtocol.TTLOCK,
            )
        }

        val recordedFrames = mutableListOf<DecodedLockFrame>()
        val servicesReady = CompletableDeferred<Result<BluetoothGatt>>()
        val descriptorWaiter = AtomicReference<CompletableDeferred<Boolean>?>(null)
        val writeWaiter = AtomicReference<CompletableDeferred<Boolean>?>(null)
        val notifyWaiter = AtomicReference<CompletableDeferred<ByteArray>?>(null)
        val rxBuf = ByteArrayOutputStream()
        val rxDebugChunks = mutableListOf<String>()
        var connectedMs = startMs
        var gattRef: BluetoothGatt? = null

        fun onNotifyBytes(chunk: ByteArray) {
            synchronized(rxBuf) {
                rxDebugChunks.add(BleLockCrypto.bytesToHex(chunk))
                if (chunk.size >= 2 && (chunk[0].toInt() and 0xFF) == 0x7F && (chunk[1].toInt() and 0xFF) == 0x5A) {
                    rxBuf.reset()
                }
                rxBuf.write(chunk)
                val cur = rxBuf.toByteArray()
                if (cur.size >= 15 &&
                    (cur[0].toInt() and 0xFF) == 0x7F &&
                    (cur[1].toInt() and 0xFF) == 0x5A
                ) {
                    val expectedLen = 15 + (cur[11].toInt() and 0xFF)
                    if (cur.size >= expectedLen) {
                        val crcActual = cur[expectedLen - 3].toInt() and 0xFF
                        val crcCalc = BleLockCrypto.crc8Maxim(cur, 0, expectedLen - 3)
                        if (crcActual == crcCalc) {
                            val full = cur.copyOf(expectedLen)
                            rxBuf.reset()
                            notifyWaiter.getAndSet(null)?.complete(full)
                        }
                    }
                }
            }
        }

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    if (!servicesReady.isCompleted) {
                        servicesReady.complete(Result.failure(IllegalStateException("BLE 连接失败 (GATT status=$status)")))
                    }
                    return
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    connectedMs = System.currentTimeMillis()
                    onProgress("已连接门锁，正在发现 GATT 服务…")
                    if (!gatt.discoverServices()) {
                        servicesReady.complete(Result.failure(IllegalStateException("discoverServices 失败")))
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (!servicesReady.isCompleted) {
                        servicesReady.complete(Result.failure(IllegalStateException("服务发现前门锁断开连接")))
                    }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    servicesReady.complete(Result.success(gatt))
                } else {
                    servicesReady.complete(Result.failure(IllegalStateException("服务发现失败 (status=$status)")))
                }
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                descriptorWaiter.getAndSet(null)?.complete(status == BluetoothGatt.GATT_SUCCESS)
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) {
                writeWaiter.getAndSet(null)?.complete(status == BluetoothGatt.GATT_SUCCESS)
            }

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                val v = characteristic.value ?: return
                onNotifyBytes(v)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                onNotifyBytes(value)
            }
        }

        try {
            onProgress("正在连接 TTLock ($targetAddr)…")
            gattRef = remote.connectGatt(context.applicationContext, false, callback, BluetoothDevice.TRANSPORT_LE)
            val gattRes = withTimeoutOrNull(12_000L) { servicesReady.await() }
                ?: return LockUnlockResult(
                    success = false,
                    message = "连接门锁超时 (12s)，请靠近门锁后重试",
                    lockMac = targetAddr,
                    protocol = LockProtocol.TTLOCK,
                    connectRttMs = System.currentTimeMillis() - startMs,
                    totalMs = System.currentTimeMillis() - startMs,
                )

            val gatt = gattRes.getOrElse { err ->
                return LockUnlockResult(
                    success = false,
                    message = err.message ?: "连接门锁失败",
                    lockMac = targetAddr,
                    protocol = LockProtocol.TTLOCK,
                    connectRttMs = System.currentTimeMillis() - startMs,
                    totalMs = System.currentTimeMillis() - startMs,
                )
            }
            val connectRtt = (connectedMs - startMs).coerceAtLeast(0L)

            val service = gatt.services.firstOrNull {
                BleLockProtocolAnalyzer.normalizeShortUuid(it.uuid.toString()) == "1910"
            } ?: return LockUnlockResult(
                success = false,
                message = "未找到 TTLock 主服务 (0x1910)",
                lockMac = targetAddr,
                protocol = LockProtocol.TTLOCK,
                connectRttMs = connectRtt,
                totalMs = System.currentTimeMillis() - startMs,
            )

            val writeChar = service.characteristics.firstOrNull {
                BleLockProtocolAnalyzer.normalizeShortUuid(it.uuid.toString()) == "FFF2"
            }
            val notifyChar = service.characteristics.firstOrNull {
                BleLockProtocolAnalyzer.normalizeShortUuid(it.uuid.toString()) == "FFF4"
            }
            if (writeChar == null || notifyChar == null) {
                return LockUnlockResult(
                    success = false,
                    message = "0x1910 缺少特征值 (FFF2=${writeChar != null}, FFF4=${notifyChar != null})",
                    lockMac = targetAddr,
                    protocol = LockProtocol.TTLOCK,
                    connectRttMs = connectRtt,
                    totalMs = System.currentTimeMillis() - startMs,
                )
            }

            onProgress("正在开启 FFF4 通知订阅…")
            if (!enableNotification(gatt, notifyChar, descriptorWaiter)) {
                return LockUnlockResult(
                    success = false,
                    message = "开启 FFF4 Notify 失败",
                    lockMac = targetAddr,
                    protocol = LockProtocol.TTLOCK,
                    connectRttMs = connectRtt,
                    totalMs = System.currentTimeMillis() - startMs,
                )
            }
            delay(80)

            suspend fun sendAndWait(frame: ByteArray, stepLabel: String): Result<ByteArray> {
                onProgress(stepLabel)
                synchronized(rxBuf) { rxBuf.reset() }
                val waiter = CompletableDeferred<ByteArray>()
                notifyWaiter.set(waiter)

                recordedFrames.add(
                    BleLockProtocolAnalyzer.decodeFrame(
                        rawBytes = frame,
                        protocolHint = LockProtocol.TTLOCK,
                        direction = FrameDirection.APP_TO_LOCK,
                        aesKeyBytes = keyMat.aesKey,
                        index = recordedFrames.size + 1,
                        timestampMs = System.currentTimeMillis(),
                        attUuid = "FFF2",
                    ),
                )

                val chunks = BleLockFrameBuilder.splitChunks(frame, 20)
                for (chunk in chunks) {
                    val ok = writeChunk(gatt, writeChar, chunk, writeWaiter)
                    if (!ok) {
                        notifyWaiter.set(null)
                        return Result.failure(IllegalStateException("写入 FFF2 失败 ($stepLabel)"))
                    }
                    delay(20)
                }

                val resp = withTimeoutOrNull(6_000L) { waiter.await() }
                    ?: run {
                        notifyWaiter.set(null)
                        val rxInfo = synchronized(rxBuf) {
                            if (rxDebugChunks.isEmpty()) "未收到任何 FFF4 Notify 字节"
                            else "收到原始 FFF4=${rxDebugChunks.joinToString("+")}"
                        }
                        return Result.failure(IllegalStateException("等待门锁响应超时 ($stepLabel | $rxInfo)"))
                    }

                recordedFrames.add(
                    BleLockProtocolAnalyzer.decodeFrame(
                        rawBytes = resp,
                        protocolHint = LockProtocol.TTLOCK,
                        direction = FrameDirection.LOCK_TO_APP,
                        aesKeyBytes = keyMat.aesKey,
                        index = recordedFrames.size + 1,
                        timestampMs = System.currentTimeMillis(),
                        attUuid = "FFF4",
                    ),
                )

                val encZone = resp.copyOfRange(12, resp.size - 3)
                val plain = runCatching { BleLockCrypto.aesCbcDecrypt(encZone, keyMat.aesKey, keyMat.aesKey) }
                    .getOrElse { return Result.failure(IllegalStateException("门锁回包 AES 解密失败")) }
                return Result.success(plain)
            }

            suspend fun authenticateAndGetRandom(bypassTimeWindow: Boolean): Result<Pair<Int, Long>> {
                val authFrame = if (keyMat.adminPwdNum != null) {
                    BleLockFrameBuilder.buildCheckAdminFrame(keyMat)
                } else {
                    BleLockFrameBuilder.buildCheckUserTimeFrame(keyMat, bypassTimeWindow)
                }
                val label = if (keyMat.adminPwdNum != null) "管理员身份验证 (0x41)…" else "用户时效验证 (0x55)…"
                val plain = sendAndWait(authFrame, label).getOrElse { return Result.failure(it) }
                if (plain.size < 2) return Result.failure(IllegalStateException("身份验证回包过短"))
                val ok = (plain[1].toInt() and 0xFF) == 1
                if (!ok) {
                    val errCode = if (plain.size >= 3) plain[2].toInt() and 0xFF else -1
                    return Result.success(errCode to 0L)
                }
                if (plain.size < 6) return Result.failure(IllegalStateException("身份验证回包缺少 4B 随机数"))
                val random = BleLockCrypto.uint32Be(plain, 2)
                return Result.success(0 to random)
            }

            // Step 1: Authenticate & fetch 4-byte challenge random
            var (authErr, random) = authenticateAndGetRandom(bypassTimeWindow = false).getOrElse { err ->
                return LockUnlockResult(
                    success = false,
                    message = err.message ?: "身份验证失败",
                    lockMac = targetAddr,
                    protocol = LockProtocol.TTLOCK,
                    connectRttMs = connectRtt,
                    totalMs = System.currentTimeMillis() - startMs,
                    frames = recordedFrames,
                )
            }

            // Auto time-calibration fallback when lock clock drifted (EKEY_EXPIRED=14 or UNEFFECT_EKEY=17)
            if (authErr == 14 || authErr == 17) {
                onProgress("检测到门锁时钟偏差 (code=$authErr)，自动校准门锁时间…")
                val (calErr, calRnd) = authenticateAndGetRandom(bypassTimeWindow = true).getOrElse { err ->
                    return LockUnlockResult(
                        success = false,
                        message = "校时身份验证失败：${err.message}",
                        lockMac = targetAddr,
                        protocol = LockProtocol.TTLOCK,
                        connectRttMs = connectRtt,
                        totalMs = System.currentTimeMillis() - startMs,
                        frames = recordedFrames,
                    )
                }
                if (calErr != 0) {
                    return LockUnlockResult(
                        success = false,
                        message = "钥匙已过期或未生效 (code=$authErr)，校时重试仍失败 (code=$calErr)",
                        lockMac = targetAddr,
                        protocol = LockProtocol.TTLOCK,
                        connectRttMs = connectRtt,
                        totalMs = System.currentTimeMillis() - startMs,
                        frames = recordedFrames,
                    )
                }
                // Send 0x30 CHECK_RANDOM
                val checkRndPlain = sendAndWait(
                    BleLockFrameBuilder.buildCheckRandomFrame(keyMat, calRnd),
                    "校验校时随机数 (0x30)…",
                ).getOrElse { err ->
                    return LockUnlockResult(
                        success = false,
                        message = err.message ?: "随机数校验失败",
                        lockMac = targetAddr,
                        protocol = LockProtocol.TTLOCK,
                        connectRttMs = connectRtt,
                        totalMs = System.currentTimeMillis() - startMs,
                        frames = recordedFrames,
                    )
                }
                if (checkRndPlain.size < 2 || (checkRndPlain[1].toInt() and 0xFF) != 1) {
                    return LockUnlockResult(
                        success = false,
                        message = "门锁校时随机数校验被拒绝",
                        lockMac = targetAddr,
                        protocol = LockProtocol.TTLOCK,
                        connectRttMs = connectRtt,
                        totalMs = System.currentTimeMillis() - startMs,
                        frames = recordedFrames,
                    )
                }
                // Send 0x43 CORRECT_LOCK_TIME
                sendAndWait(
                    BleLockFrameBuilder.buildCorrectTimeFrame(keyMat, System.currentTimeMillis()),
                    "写入校准时间 (0x43)…",
                ).getOrElse { err ->
                    return LockUnlockResult(
                        success = false,
                        message = err.message ?: "时间校准失败",
                        lockMac = targetAddr,
                        protocol = LockProtocol.TTLOCK,
                        connectRttMs = connectRtt,
                        totalMs = System.currentTimeMillis() - startMs,
                        frames = recordedFrames,
                    )
                }
                // Retry normal auth
                val retry = authenticateAndGetRandom(bypassTimeWindow = false).getOrElse { err ->
                    return LockUnlockResult(
                        success = false,
                        message = err.message ?: "校时后重新验证失败",
                        lockMac = targetAddr,
                        protocol = LockProtocol.TTLOCK,
                        connectRttMs = connectRtt,
                        totalMs = System.currentTimeMillis() - startMs,
                        frames = recordedFrames,
                    )
                }
                authErr = retry.first
                random = retry.second
            }

            if (authErr != 0) {
                return LockUnlockResult(
                    success = false,
                    message = "门锁拒绝身份验证 (TTLock errorCode=$authErr)",
                    lockMac = targetAddr,
                    protocol = LockProtocol.TTLOCK,
                    connectRttMs = connectRtt,
                    totalMs = System.currentTimeMillis() - startMs,
                    frames = recordedFrames,
                )
            }

            // Step 2: Send 0x47 UNTTLOCK
            val unlockFrame = BleLockFrameBuilder.buildUnlockFrame(keyMat, random, System.currentTimeMillis())
            val unlockResp = sendAndWait(unlockFrame, "发送加密开锁指令 (0x47)…").getOrElse { err ->
                return LockUnlockResult(
                    success = false,
                    message = err.message ?: "开锁指令发送失败",
                    lockMac = targetAddr,
                    protocol = LockProtocol.TTLOCK,
                    connectRttMs = connectRtt,
                    totalMs = System.currentTimeMillis() - startMs,
                    frames = recordedFrames,
                )
            }

            val totalMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            if (unlockResp.size >= 2 && (unlockResp[1].toInt() and 0xFF) == 1) {
                val battery = if (unlockResp.size >= 3) (unlockResp[2].toInt() and 0xFF).takeIf { it in 0..100 } else null
                return LockUnlockResult(
                    success = true,
                    message = "已开锁，请推门进入 (${totalMs}ms" + (battery?.let { " · 电量 $it%" } ?: "") + ")",
                    lockMac = targetAddr,
                    protocol = LockProtocol.TTLOCK,
                    batteryPct = battery,
                    connectRttMs = connectRtt,
                    totalMs = totalMs,
                    frames = recordedFrames,
                )
            } else {
                val errCode = if (unlockResp.size >= 3) unlockResp[2].toInt() and 0xFF else -1
                return LockUnlockResult(
                    success = false,
                    message = "门锁返回开锁失败 (errorCode=$errCode)",
                    lockMac = targetAddr,
                    protocol = LockProtocol.TTLOCK,
                    connectRttMs = connectRtt,
                    totalMs = totalMs,
                    frames = recordedFrames,
                )
            }
        } finally {
            runCatching { gattRef?.disconnect() }
            runCatching { gattRef?.close() }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun unlockZflk(
        context: Context,
        adapter: android.bluetooth.BluetoothAdapter,
        savedKey: SavedLockKey,
        targetAddr: String,
        startMs: Long,
        onProgress: (String) -> Unit,
    ): LockUnlockResult {
        val payload = runCatching { BleLockCrypto.hexToBytes(savedKey.lockData) }.getOrElse { err ->
            return LockUnlockResult(
                success = false,
                message = "ZFLK lockData Hex 无效：${err.message}",
                lockMac = targetAddr,
                protocol = LockProtocol.ZFLK,
            )
        }
        val remote = runCatching { adapter.getRemoteDevice(targetAddr) }.getOrElse {
            return LockUnlockResult(
                success = false,
                message = "无效门锁 MAC 地址: $targetAddr",
                lockMac = targetAddr,
                protocol = LockProtocol.ZFLK,
            )
        }

        val recordedFrames = mutableListOf<DecodedLockFrame>()
        val servicesReady = CompletableDeferred<Result<BluetoothGatt>>()
        val descriptorWaiter = AtomicReference<CompletableDeferred<Boolean>?>(null)
        val writeWaiter = AtomicReference<CompletableDeferred<Boolean>?>(null)
        val notifyWaiter = AtomicReference<CompletableDeferred<ByteArray>?>(null)
        var connectedMs = startMs
        var gattRef: BluetoothGatt? = null

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    if (!servicesReady.isCompleted) servicesReady.complete(Result.failure(IllegalStateException("BLE 连接失败 ($status)")))
                    return
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    connectedMs = System.currentTimeMillis()
                    gatt.discoverServices()
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) servicesReady.complete(Result.success(gatt))
                else servicesReady.complete(Result.failure(IllegalStateException("服务发现失败 ($status)")))
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                descriptorWaiter.getAndSet(null)?.complete(status == BluetoothGatt.GATT_SUCCESS)
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                writeWaiter.getAndSet(null)?.complete(status == BluetoothGatt.GATT_SUCCESS)
            }

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                characteristic.value?.let { notifyWaiter.getAndSet(null)?.complete(it) }
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                notifyWaiter.getAndSet(null)?.complete(value)
            }
        }

        try {
            onProgress("正在连接 ZFLK 门锁 ($targetAddr)…")
            gattRef = remote.connectGatt(context.applicationContext, false, callback, BluetoothDevice.TRANSPORT_LE)
            val gatt = withTimeoutOrNull(12_000L) { servicesReady.await() }?.getOrElse { err ->
                return LockUnlockResult(false, err.message ?: "连接失败", targetAddr, LockProtocol.ZFLK)
            } ?: return LockUnlockResult(false, "连接超时 (12s)", targetAddr, LockProtocol.ZFLK)

            val connectRtt = (connectedMs - startMs).coerceAtLeast(0L)
            val svc = gatt.services.firstOrNull { BleLockProtocolAnalyzer.normalizeShortUuid(it.uuid.toString()) == "AFF0" }
                ?: gatt.services.firstOrNull()
                ?: return LockUnlockResult(false, "未找到 ZFLK 服务", targetAddr, LockProtocol.ZFLK, connectRttMs = connectRtt)

            val writeChar = svc.characteristics.firstOrNull {
                BleLockProtocolAnalyzer.normalizeShortUuid(it.uuid.toString()) == "AFF1" ||
                    (it.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0
            }
            val notifyChar = svc.characteristics.firstOrNull {
                BleLockProtocolAnalyzer.normalizeShortUuid(it.uuid.toString()) == "AFF2" ||
                    (it.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
            }
            if (writeChar == null || notifyChar == null) {
                return LockUnlockResult(false, "缺少 AFF1/AFF2 特征值", targetAddr, LockProtocol.ZFLK, connectRttMs = connectRtt)
            }

            enableNotification(gatt, notifyChar, descriptorWaiter)
            delay(80)

            val waiter = CompletableDeferred<ByteArray>()
            notifyWaiter.set(waiter)
            recordedFrames.add(
                BleLockProtocolAnalyzer.decodeFrame(
                    rawBytes = payload,
                    protocolHint = LockProtocol.ZFLK,
                    direction = FrameDirection.APP_TO_LOCK,
                    index = 1,
                    timestampMs = System.currentTimeMillis(),
                    attUuid = "AFF1",
                ),
            )
            onProgress("正在写入 ZFLK 开锁报文 (${payload.size}B)…")
            for (chunk in BleLockFrameBuilder.splitChunks(payload, 20)) {
                if (!writeChunk(gatt, writeChar, chunk, writeWaiter)) {
                    return LockUnlockResult(false, "写入 AFF1 失败", targetAddr, LockProtocol.ZFLK, connectRttMs = connectRtt, frames = recordedFrames)
                }
                delay(20)
            }

            val resp = withTimeoutOrNull(6_000L) { waiter.await() }
                ?: return LockUnlockResult(false, "等待 AFF2 回包超时", targetAddr, LockProtocol.ZFLK, connectRttMs = connectRtt, frames = recordedFrames)

            val decodedResp = BleLockProtocolAnalyzer.decodeFrame(
                rawBytes = resp,
                protocolHint = LockProtocol.ZFLK,
                direction = FrameDirection.LOCK_TO_APP,
                index = 2,
                timestampMs = System.currentTimeMillis(),
                attUuid = "AFF2",
            )
            recordedFrames.add(decodedResp)

            val ok = decodedResp.commandCode.equals("0x0B", ignoreCase = true) && decodedResp.fields["TLV[0x02]"] == "00"
            val totalMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            return LockUnlockResult(
                success = ok,
                message = if (ok) "ZFLK 已开锁 (${totalMs}ms)" else "ZFLK 响应：${decodedResp.statusText ?: "未知状态"}",
                lockMac = targetAddr,
                protocol = LockProtocol.ZFLK,
                connectRttMs = connectRtt,
                totalMs = totalMs,
                frames = recordedFrames,
            )
        } finally {
            runCatching { gattRef?.disconnect() }
            runCatching { gattRef?.close() }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun enableNotification(
        gatt: BluetoothGatt,
        notifyChar: BluetoothGattCharacteristic,
        waiterRef: AtomicReference<CompletableDeferred<Boolean>?>,
    ): Boolean {
        if (!gatt.setCharacteristicNotification(notifyChar, true)) return false
        val cccd = notifyChar.getDescriptor(CCCD_UUID) ?: return true
        val def = CompletableDeferred<Boolean>()
        waiterRef.set(def)
        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(cccd)
        }
        if (!started) {
            waiterRef.set(null)
            return false
        }
        return withTimeoutOrNull(3_000L) { def.await() } ?: false
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeChunk(
        gatt: BluetoothGatt,
        writeChar: BluetoothGattCharacteristic,
        chunk: ByteArray,
        waiterRef: AtomicReference<CompletableDeferred<Boolean>?>,
    ): Boolean {
        val useWriteWithResp = (writeChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
        val writeType = if (useWriteWithResp) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }
        val def = CompletableDeferred<Boolean>()
        if (useWriteWithResp) waiterRef.set(def)

        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(writeChar, chunk, writeType) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            writeChar.writeType = writeType
            @Suppress("DEPRECATION")
            writeChar.value = chunk
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(writeChar)
        }
        if (!started) {
            waiterRef.set(null)
            return false
        }
        return if (useWriteWithResp) {
            withTimeoutOrNull(3_000L) { def.await() } ?: false
        } else {
            delay(35)
            true
        }
    }
}
