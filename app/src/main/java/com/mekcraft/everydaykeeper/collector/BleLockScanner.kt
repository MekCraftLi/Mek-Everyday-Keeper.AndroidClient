package com.mekcraft.everydaykeeper.collector

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.mekcraft.everydaykeeper.core.blelock.BleLockProtocolAnalyzer
import com.mekcraft.everydaykeeper.core.blelock.DiscoveredLockDevice
import com.mekcraft.everydaykeeper.core.blelock.GattCharacteristicSnapshot
import com.mekcraft.everydaykeeper.core.blelock.GattInspectionResult
import com.mekcraft.everydaykeeper.core.blelock.GattServiceSnapshot
import com.mekcraft.everydaykeeper.core.blelock.LockProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

data class BleLockScanState(
    val scanning: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val devices: List<DiscoveredLockDevice> = emptyList(),
    val totalPackets: Int = 0,
    val statusMessage: String = "待命 · 点击开始扫描附近蓝牙门锁",
    val lastUpdatedMs: Long = 0L,
)

/**
 * Passive BLE scanner and strictly read-only GATT topology inspector for door locks.
 * Never writes to lock control characteristics.
 */
object BleLockScanner {

    private val _state = MutableStateFlow(BleLockScanState())
    val state: StateFlow<BleLockScanState> = _state.asStateFlow()

    private val discoveredMap = ConcurrentHashMap<String, DiscoveredLockDevice>()
    @Volatile
    private var activeCallback: ScanCallback? = null
    @Volatile
    private var packetCounter = 0

    fun hasBlePermissions(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requiredBlePermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun isBluetoothEnabled(context: Context): Boolean {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return mgr?.adapter?.isEnabled == true
    }

    @SuppressLint("MissingPermission")
    fun startScan(context: Context): Boolean {
        if (!hasBlePermissions(context)) {
            _state.value = _state.value.copy(
                scanning = false,
                statusMessage = "缺少蓝牙扫描权限，请先授权",
            )
            return false
        }
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = mgr?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _state.value = _state.value.copy(
                scanning = false,
                bluetoothEnabled = false,
                statusMessage = "系统蓝牙未开启，请打开蓝牙后重试",
            )
            return false
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            _state.value = _state.value.copy(
                scanning = false,
                bluetoothEnabled = true,
                statusMessage = "当前设备无法获取 BLE 扫描器",
            )
            return false
        }

        stopScan(context)
        discoveredMap.clear()
        packetCounter = 0

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handleScanResult(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { handleScanResult(it) }
            }

            override fun onScanFailed(errorCode: Int) {
                activeCallback = null
                _state.value = _state.value.copy(
                    scanning = false,
                    statusMessage = "BLE 扫描启动失败 (errorCode=$errorCode)",
                )
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        return try {
            scanner.startScan(null, settings, cb)
            activeCallback = cb
            _state.value = BleLockScanState(
                scanning = true,
                bluetoothEnabled = true,
                devices = emptyList(),
                totalPackets = 0,
                statusMessage = "正在监听周围 BLE 门锁广播 (TTLock / ZFLK / QMLocker)…",
                lastUpdatedMs = System.currentTimeMillis(),
            )
            true
        } catch (t: Throwable) {
            _state.value = _state.value.copy(
                scanning = false,
                statusMessage = "启动扫描异常：${t.message}",
            )
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan(context: Context) {
        val cb = activeCallback ?: return
        activeCallback = null
        runCatching {
            val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            mgr?.adapter?.bluetoothLeScanner?.stopScan(cb)
        }
        val cur = _state.value
        val lockCount = cur.devices.count { it.protocol != LockProtocol.UNKNOWN }
        _state.value = cur.copy(
            scanning = false,
            statusMessage = "扫描已停止 · 识别门锁 $lockCount 台 / 共发现 ${cur.devices.size} 台 BLE 设备",
            lastUpdatedMs = System.currentTimeMillis(),
        )
    }

    @SuppressLint("MissingPermission")
    private fun handleScanResult(result: ScanResult) {
        val device = result.device ?: return
        val address = device.address ?: return
        val record = result.scanRecord
        val name = record?.deviceName ?: runCatching { device.name }.getOrNull()
        val uuids = record?.serviceUuids?.map { it.uuid.toString().uppercase() }.orEmpty()
        val mfgMap = linkedMapOf<Int, ByteArray>()
        record?.manufacturerSpecificData?.let { sparse ->
            for (i in 0 until sparse.size()) {
                val cid = sparse.keyAt(i)
                val bytes = sparse.valueAt(i)
                if (bytes != null) mfgMap[cid] = bytes
            }
        }
        val connectable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            result.isConnectable
        } else {
            true
        }

        val now = System.currentTimeMillis()
        val analyzed = BleLockProtocolAnalyzer.analyzeAdvertisement(
            address = address,
            name = name,
            rssi = result.rssi,
            serviceUuids = uuids,
            manufacturerData = mfgMap,
            connectable = connectable,
            nowMs = now,
        )

        val prev = discoveredMap[address]
        val merged = if (prev != null) {
            val bestProto = if (analyzed.protocol != LockProtocol.UNKNOWN) analyzed.protocol else prev.protocol
            analyzed.copy(
                protocol = bestProto,
                name = if (analyzed.name != "Unnamed BLE") analyzed.name else prev.name,
                serviceUuids = (prev.serviceUuids + analyzed.serviceUuids).distinct(),
                manufacturerDataHex = prev.manufacturerDataHex + analyzed.manufacturerDataHex,
                parsedMac = analyzed.parsedMac ?: prev.parsedMac,
                batteryPct = analyzed.batteryPct ?: prev.batteryPct,
                protocolVersionLabel = analyzed.protocolVersionLabel ?: prev.protocolVersionLabel,
                isSettingMode = analyzed.isSettingMode ?: prev.isSettingMode,
                isOpenStatus = analyzed.isOpenStatus ?: prev.isOpenStatus,
                isTouchMode = analyzed.isTouchMode ?: prev.isTouchMode,
                isActivated = analyzed.isActivated ?: prev.isActivated,
                isGateway = analyzed.isGateway || prev.isGateway,
                gatewayModel = analyzed.gatewayModel ?: prev.gatewayModel,
                packetCount = prev.packetCount + 1,
                firstSeenMs = prev.firstSeenMs,
                lastSeenMs = now,
                notes = (prev.notes + analyzed.notes).distinct(),
            )
        } else {
            analyzed
        }
        discoveredMap[address] = merged
        packetCounter++

        val sorted = discoveredMap.values.sortedWith(
            compareBy<DiscoveredLockDevice> { it.protocol == LockProtocol.UNKNOWN }
                .thenByDescending { it.rssi },
        )
        val lockCount = sorted.count { it.protocol != LockProtocol.UNKNOWN }
        _state.value = BleLockScanState(
            scanning = activeCallback != null,
            bluetoothEnabled = true,
            devices = sorted,
            totalPackets = packetCounter,
            statusMessage = "已识别门锁 $lockCount 台 · 总 BLE 设备 ${sorted.size} 台 · 收到广播 $packetCounter 包",
            lastUpdatedMs = now,
        )
    }

    /**
     * Performs a strictly read-only GATT service/characteristic inspection on a discovered device.
     */
    @SuppressLint("MissingPermission")
    suspend fun inspectGattReadOnly(
        context: Context,
        address: String,
        fallbackName: String = address,
    ): GattInspectionResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!hasBlePermissions(context)) {
            return@withContext GattInspectionResult(
                address = address,
                deviceName = fallbackName,
                detectedProtocol = LockProtocol.UNKNOWN,
                connectRttMs = 0L,
                discoveryRttMs = 0L,
                error = "缺少蓝牙连接权限 (BLUETOOTH_CONNECT)",
                inspectedAtMs = now,
            )
        }
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = mgr?.adapter
        if (adapter == null || !adapter.isEnabled) {
            return@withContext GattInspectionResult(
                address = address,
                deviceName = fallbackName,
                detectedProtocol = LockProtocol.UNKNOWN,
                connectRttMs = 0L,
                discoveryRttMs = 0L,
                error = "系统蓝牙未开启",
                inspectedAtMs = now,
            )
        }

        val remote = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
            ?: return@withContext GattInspectionResult(
                address = address,
                deviceName = fallbackName,
                detectedProtocol = LockProtocol.UNKNOWN,
                connectRttMs = 0L,
                discoveryRttMs = 0L,
                error = "无效蓝牙地址: $address",
                inspectedAtMs = now,
            )

        val startMs = System.currentTimeMillis()
        var connectedMs = startMs
        val servicesReady = CompletableDeferred<Result<BluetoothGatt>>()
        val readWaiter = java.util.concurrent.atomic.AtomicReference<CompletableDeferred<ByteArray?>?>(null)
        var gattRef: BluetoothGatt? = null

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    if (!servicesReady.isCompleted) {
                        servicesReady.complete(Result.failure(IllegalStateException("GATT 连接失败 (status=$status)")))
                    }
                    return
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    connectedMs = System.currentTimeMillis()
                    if (!gatt.discoverServices()) {
                        servicesReady.complete(Result.failure(IllegalStateException("discoverServices() 返回 false")))
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (!servicesReady.isCompleted) {
                        servicesReady.complete(Result.failure(IllegalStateException("服务发现前已断开连接")))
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

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) {
                val value = if (status == BluetoothGatt.GATT_SUCCESS) characteristic.value else null
                readWaiter.getAndSet(null)?.complete(value)
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int,
            ) {
                val res = if (status == BluetoothGatt.GATT_SUCCESS) value else null
                readWaiter.getAndSet(null)?.complete(res)
            }
        }

        try {
            gattRef = remote.connectGatt(context.applicationContext, false, callback, BluetoothDevice.TRANSPORT_LE)
            val result = withTimeoutOrNull(12_000L) { servicesReady.await() }
                ?: return@withContext GattInspectionResult(
                    address = address,
                    deviceName = fallbackName,
                    detectedProtocol = LockProtocol.UNKNOWN,
                    connectRttMs = System.currentTimeMillis() - startMs,
                    discoveryRttMs = 0L,
                    error = "GATT 连接或服务发现超时 (12s)，请靠近门锁后重试",
                    inspectedAtMs = System.currentTimeMillis(),
                )

            val gatt = result.getOrElse { err ->
                return@withContext GattInspectionResult(
                    address = address,
                    deviceName = fallbackName,
                    detectedProtocol = LockProtocol.UNKNOWN,
                    connectRttMs = System.currentTimeMillis() - startMs,
                    discoveryRttMs = 0L,
                    error = err.message ?: "GATT 探测失败",
                    inspectedAtMs = System.currentTimeMillis(),
                )
            }

            val discoveryRtt = (System.currentTimeMillis() - connectedMs).coerceAtLeast(0L)
            val connectRtt = (connectedMs - startMs).coerceAtLeast(0L)

            suspend fun safeReadChar(ch: BluetoothGattCharacteristic): ByteArray? {
                if ((ch.properties and BluetoothGattCharacteristic.PROPERTY_READ) == 0) return null
                val def = CompletableDeferred<ByteArray?>()
                readWaiter.set(def)
                val ok = runCatching { gatt.readCharacteristic(ch) }.getOrDefault(false)
                if (!ok) {
                    readWaiter.set(null)
                    return null
                }
                return withTimeoutOrNull(2_000L) { def.await() }
            }

            val deviceInfo = linkedMapOf<String, String>()
            var batteryLevel: Int? = null

            val standardInfoLabels = mapOf(
                "2A24" to "Model",
                "2A25" to "Serial",
                "2A26" to "Firmware",
                "2A27" to "Hardware",
                "2A28" to "Software",
                "2A29" to "Manufacturer",
            )

            val svcSnapshots = gatt.services.map { svc ->
                val svcUuid = svc.uuid.toString().uppercase()
                val shortSvc = BleLockProtocolAnalyzer.normalizeShortUuid(svcUuid)
                val chars = svc.characteristics.map { ch ->
                    val chUuid = ch.uuid.toString().uppercase()
                    val shortCh = BleLockProtocolAnalyzer.normalizeShortUuid(chUuid)
                    var readStr: String? = null

                    if (shortSvc == "180A" && shortCh in standardInfoLabels) {
                        val raw = safeReadChar(ch)
                        if (raw != null && raw.isNotEmpty()) {
                            readStr = raw.toString(Charsets.UTF_8).trim('\u0000', ' ')
                            deviceInfo[standardInfoLabels[shortCh]!!] = readStr
                        }
                    } else if (shortSvc == "180F" && shortCh == "2A19") {
                        val raw = safeReadChar(ch)
                        if (raw != null && raw.isNotEmpty()) {
                            val pct = raw[0].toInt() and 0xFF
                            batteryLevel = pct
                            readStr = "$pct%"
                        }
                    }

                    GattCharacteristicSnapshot(
                        uuid = chUuid,
                        properties = formatCharProperties(ch.properties),
                        roleHint = BleLockProtocolAnalyzer.protocolHintForUuid(chUuid),
                        sampleReadValue = readStr,
                    )
                }
                GattServiceSnapshot(
                    uuid = svcUuid,
                    isPrimary = svc.type == android.bluetooth.BluetoothGattService.SERVICE_TYPE_PRIMARY,
                    protocolHint = BleLockProtocolAnalyzer.protocolHintForUuid(svcUuid),
                    characteristics = chars,
                )
            }

            val allSvcShorts = svcSnapshots.map { BleLockProtocolAnalyzer.normalizeShortUuid(it.uuid) }.toSet()
            val allCharShorts = svcSnapshots.flatMap { it.characteristics }
                .map { BleLockProtocolAnalyzer.normalizeShortUuid(it.uuid) }.toSet()

            val complianceNotes = mutableListOf<String>()
            val detected = when {
                "1910" in allSvcShorts -> {
                    val hasWrite = "FFF2" in allCharShorts
                    val hasNotify = "FFF4" in allCharShorts
                    complianceNotes.add("命中 TTLock 主服务 0x1910：Write(FFF2)=${if (hasWrite) "存在" else "缺失"} · Notify(FFF4)=${if (hasNotify) "存在" else "缺失"}")
                    if (svcSnapshots.any { it.uuid.equals(BleLockProtocolAnalyzer.TTLOCK_OTA_SERVICE_UUID, ignoreCase = true) }) {
                        complianceNotes.add("检测到 TTLock OTA 服务 (73631912-...)")
                    }
                    LockProtocol.TTLOCK
                }
                "AFF0" in allSvcShorts -> {
                    val hasWrite = "AFF1" in allCharShorts
                    val hasNotify = "AFF2" in allCharShorts
                    complianceNotes.add("命中 ZFLK 主服务 0xAFF0：Write(AFF1)=${if (hasWrite) "存在" else "缺失"} · Notify(AFF2)=${if (hasNotify) "存在" else "缺失"}")
                    LockProtocol.ZFLK
                }
                "FFF0" in allSvcShorts -> {
                    val hasWrite = "FFF2" in allCharShorts
                    complianceNotes.add("命中 0xFFF0 主服务：Write(FFF2)=${if (hasWrite) "存在" else "缺失"}（QMLocker 启明锁或全房通蓝牙电表）")
                    LockProtocol.QMLOCKER
                }
                else -> {
                    complianceNotes.add("未发现 TTLock(1910) / ZFLK(AFF0) / QMLocker(FFF0) 已知门锁服务，可能为 hxjPlugin/xzPlugin 或其它厂商协议")
                    LockProtocol.UNKNOWN
                }
            }

            GattInspectionResult(
                address = address,
                deviceName = fallbackName,
                detectedProtocol = detected,
                connectRttMs = connectRtt,
                discoveryRttMs = discoveryRtt,
                services = svcSnapshots,
                deviceInfo = deviceInfo,
                batteryLevel = batteryLevel,
                complianceNotes = complianceNotes,
                inspectedAtMs = System.currentTimeMillis(),
            )
        } finally {
            runCatching { gattRef?.disconnect() }
            runCatching { gattRef?.close() }
        }
    }

    private fun formatCharProperties(props: Int): List<String> = buildList {
        if ((props and BluetoothGattCharacteristic.PROPERTY_READ) != 0) add("READ")
        if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) add("WRITE")
        if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) add("WRITE_NR")
        if ((props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) add("NOTIFY")
        if ((props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) add("INDICATE")
    }
}
