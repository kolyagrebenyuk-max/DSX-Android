package com.dsx.android.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.AttributionSource
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.DeadObjectException
import android.os.IBinder
import android.os.IInterface
import com.dsx.android.protocol.DualSenseOutputState
import com.dsx.android.protocol.DualSenseProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import java.lang.reflect.Method
import java.text.SimpleDateFormat
import java.time.Duration
import java.util.Date
import java.util.Locale

enum class HidTransportMode(val titleRu: String) {
    SEND_DATA("sendData (Interrupt PSM 0x13)"),
    SET_REPORT_OUTPUT("setReport OUTPUT (Control PSM 0x11)")
}

data class ShizukuBridgeStatus(
    val shizukuAvailable: Boolean = false,
    val shizukuPermissionGranted: Boolean = false,
    val shizukuUid: Int = -1,
    val hidHostBound: Boolean = false,
    val hidHostMethods: List<String> = emptyList(),
    val lastResult: String = "Не отправлялось",
    val txOkCount: Int = 0,
    val txFailCount: Int = 0,
    val lastTxOk: Boolean? = null,
    val lastTxTimeMs: Long = 0L,
    val lastTxError: String? = null,
    val backgroundBlockedByOs: Boolean = false,
    val logs: List<String> = emptyList()
)

class ShizukuHidHostBridge(private val context: Context) {

    companion object {
        private const val PROFILE_HID_HOST = 4 // BluetoothProfile.HID_HOST (@hide)
        private const val HID_REPORT_TYPE_INPUT: Byte = 1
        private const val HID_REPORT_TYPE_OUTPUT: Byte = 2
        const val ACTION_HID_REPORT = "android.bluetooth.input.profile.action.REPORT"
        const val EXTRA_HID_REPORT = "android.bluetooth.BluetoothHidHost.extra.REPORT"
        private const val SHELL_UID = 2000
        private const val SHELL_PACKAGE = "com.android.shell"
        private const val MAX_LOGS = 120
    }

    private val _status = MutableStateFlow(ShizukuBridgeStatus())
    val status: StateFlow<ShizukuBridgeStatus> = _status.asStateFlow()

    /** Serializes all IBluetoothHidHost IPC transactions so parallel coroutines never race on btif_hh */
    private val hidSendLock = Any()

    @Volatile
    private var hidHostProxyObject: BluetoothProfile? = null

    @Volatile
    private var rawHidHostBinder: IBinder? = null

    @Volatile
    private var shizukuHidHostService: Any? = null

    @Volatile
    private var consecutiveFailures = 0

    @Volatile
    private var lastSilentErrorLogMs = 0L

    @Volatile
    private var lastAutoRebindMs = 0L

    @Volatile
    private var reportReceiverRegistered = false

    @Volatile
    private var onIncomingInputReportListener: ((ByteArray) -> Unit)? = null

    private val hidReportReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != ACTION_HID_REPORT) return
            val bytes = intent.getByteArrayExtra(EXTRA_HID_REPORT) ?: return
            if (bytes.isNotEmpty()) {
                onIncomingInputReportListener?.invoke(bytes)
            }
        }
    }

    fun setIncomingInputReportListener(listener: ((ByteArray) -> Unit)?) {
        onIncomingInputReportListener = listener
    }

    private fun registerHidReportReceiver() {
        if (reportReceiverRegistered) return
        runCatching {
            val filter = IntentFilter(ACTION_HID_REPORT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(hidReportReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(hidReportReceiver, filter)
            }
            reportReceiverRegistered = true
        }
    }

    private fun unregisterHidReportReceiver() {
        if (!reportReceiverRegistered) return
        runCatching { context.unregisterReceiver(hidReportReceiver) }
        reportReceiverRegistered = false
    }

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        log("Shizuku binder подключён")
        refreshShizukuState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        log("Shizuku binder отключён")
        shizukuHidHostService = null
        _status.value = _status.value.copy(
            shizukuAvailable = false,
            shizukuPermissionGranted = false,
            shizukuUid = -1
        )
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            log("Ответ Shizuku на разрешение: ${if (granted) "РАЗРЕШЕНО" else "ОТКЛОНЕНО"}")
            refreshShizukuState()
            if (granted) {
                wrapHidHostBinderWithShizuku()
            }
        }

    fun start() {
        registerHidReportReceiver()
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        refreshShizukuState()
        bindBluetoothHidHostProxy()
    }

    fun stop() {
        unregisterHidReportReceiver()
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        runCatching {
            val adapter = getBluetoothAdapter()
            hidHostProxyObject?.let { adapter?.closeProfileProxy(PROFILE_HID_HOST, it) }
        }
        hidHostProxyObject = null
        rawHidHostBinder = null
        shizukuHidHostService = null
    }

    fun refreshShizukuState() {
        val available = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = available && runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val uid = if (available) runCatching { Shizuku.getUid() }.getOrDefault(-1) else -1

        _status.value = _status.value.copy(
            shizukuAvailable = available,
            shizukuPermissionGranted = granted,
            shizukuUid = uid,
            backgroundBlockedByOs = if (granted) false else _status.value.backgroundBlockedByOs
        )

        if (granted && rawHidHostBinder != null && shizukuHidHostService == null) {
            wrapHidHostBinderWithShizuku()
        }
    }

    fun requestShizukuPermission(requestCode: Int = 1001) {
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
            log("Shizuku не запущен! Запусти Shizuku через Отладку по Wi-Fi.")
            return
        }
        if (Shizuku.isPreV11()) {
            log("Версия Shizuku слишком старая (< v11).")
            return
        }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            refreshShizukuState()
            wrapHidHostBinderWithShizuku()
            return
        }
        log("Запрашиваю разрешение Shizuku...")
        Shizuku.requestPermission(requestCode)
    }

    @SuppressLint("MissingPermission")
    fun bindBluetoothHidHostProxy() {
        val adapter = getBluetoothAdapter()
        if (adapter == null) {
            log("BluetoothAdapter не найден")
            return
        }
        if (!adapter.isEnabled) {
            log("Bluetooth выключен")
            return
        }

        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                hidHostProxyObject = proxy
                log("Подключён профиль BluetoothHidHost (${proxy.javaClass.name})")
                val binder = extractBinderFromProxy(proxy)
                if (binder != null) {
                    rawHidHostBinder = binder
                    log("Получен Binder IBluetoothHidHost: ${binder.interfaceDescriptor}")
                    wrapHidHostBinderWithShizuku()
                } else {
                    log("Не удалось извлечь Binder из BluetoothHidHost proxy")
                }
            }

            override fun onServiceDisconnected(profile: Int) {
                hidHostProxyObject = null
                rawHidHostBinder = null
                shizukuHidHostService = null
                _status.value = _status.value.copy(hidHostBound = false)
                log("Профиль BluetoothHidHost отключён системой — переподключаюсь...")
            }
        }

        val ok = runCatching {
            adapter.getProfileProxy(context, listener, PROFILE_HID_HOST)
        }.onFailure {
            log("Ошибка getProfileProxy(HID_HOST): ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)

        if (!ok) {
            log("getProfileProxy(HID_HOST) вернул false")
        }
    }

    private fun extractBinderFromProxy(proxy: Any): IBinder? {
        runCatching {
            val getService = proxy.javaClass.getDeclaredMethod("getService")
            getService.isAccessible = true
            val svc = getService.invoke(proxy)
            if (svc is IInterface) return svc.asBinder()
            if (svc is IBinder) return svc
        }

        var cls: Class<*>? = proxy.javaClass
        while (cls != null && cls != Any::class.java) {
            for (field in cls.declaredFields) {
                runCatching {
                    field.isAccessible = true
                    val value = field.get(proxy) ?: return@runCatching
                    if (value is IInterface && value.asBinder().interfaceDescriptor?.contains("HidHost") == true) {
                        return value.asBinder()
                    }
                    if (value.javaClass.name.contains("ProfileConnector")) {
                        val connectorGetService = value.javaClass.getDeclaredMethod("getService")
                        connectorGetService.isAccessible = true
                        val svc = connectorGetService.invoke(value)
                        if (svc is IInterface) return svc.asBinder()
                    }
                }
            }
            cls = cls.superclass
        }
        return null
    }

    private fun wrapHidHostBinderWithShizuku() {
        val raw = rawHidHostBinder ?: return
        val canUseShizuku = runCatching {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        val targetBinder: IBinder = if (canUseShizuku) {
            log("Оборачиваю IBluetoothHidHost в ShizukuBinderWrapper (UID=${Shizuku.getUid()})")
            ShizukuBinderWrapper(raw)
        } else {
            log("Использую прямой Binder IBluetoothHidHost (без Shizuku)")
            raw
        }

        runCatching {
            val stubClass = Class.forName("android.bluetooth.IBluetoothHidHost\$Stub")
            val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
            val service = asInterface.invoke(null, targetBinder)
            shizukuHidHostService = service

            val discovered = service?.javaClass?.methods
                ?.filter { it.name in setOf("sendData", "setReport", "getReport", "getConnectedDevices") }
                ?.map { m ->
                    "${m.name}(${m.parameterTypes.joinToString(", ") { it.simpleName }}): ${m.returnType.simpleName}"
                }
                ?.distinct()
                .orEmpty()

            if (_status.value.hidHostMethods.isEmpty()) {
                discovered.forEach { log("Найден метод: $it") }
            }

            _status.value = _status.value.copy(
                hidHostBound = service != null,
                hidHostMethods = discovered
            )
        }.onFailure {
            log("Ошибка инициализации IBluetoothHidHost: ${it.javaClass.simpleName}: ${it.message}")
            _status.value = _status.value.copy(hidHostBound = false)
        }
    }

    /**
     * Sends a 78-byte DualSense 0x31 Bluetooth HID Output Report (with CRC-32).
     * Even when [silent] = true, failures and OK<->FAIL transitions are ALWAYS recorded & logged!
     */
    fun sendDualSenseReport(
        device: BluetoothDevice,
        state: DualSenseOutputState,
        transport: HidTransportMode = HidTransportMode.SEND_DATA,
        silent: Boolean = false
    ): Result<String> {
        val packet = DualSenseProtocol.buildBluetoothOutputReport(state)
        return sendRawBluetoothPacket(device, packet, transport, silent) { summary ->
            "$summary L2=${state.leftTrigger.mode.name}, R2=${state.rightTrigger.mode.name}"
        }
    }

    /**
     * Thread-safe serialized raw Bluetooth HID sender (0x31 78B / 0x32 142B / 0x36 398B).
     * Detects false/rejected returns, logs background failures (rate-limited), and auto-rebinds dead proxies!
     */
    fun sendRawBluetoothPacket(
        device: BluetoothDevice,
        packet: ByteArray,
        transport: HidTransportMode = HidTransportMode.SEND_DATA,
        silent: Boolean = false,
        detailSuffix: ((String) -> String)? = null
    ): Result<String> = synchronized(hidSendLock) {
        if (shizukuHidHostService == null && rawHidHostBinder != null) {
            wrapHidHostBinderWithShizuku()
        }
        val service = shizukuHidHostService
        if (service == null) {
            triggerAutoRebindIfAllowed("IBluetoothHidHost == null")
            val msg = "ОШИБКА: IBluetoothHidHost не подключён"
            recordTxFailure(msg, isSecurityError = false, silent = silent)
            return Result.failure(IllegalStateException(msg))
        }

        val hexPayload = DualSenseProtocol.toHexString(packet)

        return runCatching {
            val resultText = when (transport) {
                HidTransportMode.SEND_DATA -> invokeHidMethod(
                    service = service,
                    methodName = "sendData",
                    device = device,
                    reportType = null,
                    hexReport = hexPayload
                )

                HidTransportMode.SET_REPORT_OUTPUT -> invokeHidMethod(
                    service = service,
                    methodName = "setReport",
                    device = device,
                    reportType = HID_REPORT_TYPE_OUTPUT,
                    hexReport = hexPayload
                )
            }

            // CRITICAL: Android HidHostService returns async=false or "false" when it REJECTS a packet!
            val rejected = resultText.equals("false", ignoreCase = true) ||
                resultText.contains("async=false", ignoreCase = true) ||
                resultText.equals("null result", ignoreCase = true)

            if (rejected) {
                throw IllegalStateException("BT стек отклонил пакет ($resultText)")
            }

            val summary = "OK [${transport.name}]: $resultText (len=${packet.size}B)"
            val wasFailing = _status.value.lastTxOk == false
            consecutiveFailures = 0

            val cur = _status.value
            _status.value = cur.copy(
                lastResult = if (!silent || wasFailing) summary else cur.lastResult,
                txOkCount = cur.txOkCount + 1,
                lastTxOk = true,
                lastTxTimeMs = System.currentTimeMillis(),
                lastTxError = null,
                backgroundBlockedByOs = false
            )

            if (!silent) {
                log(detailSuffix?.invoke(summary) ?: summary)
                log("HEX[0..15]: ${hexPayload.take(32)}... CRC=${hexPayload.takeLast(8)}")
            } else if (wasFailing) {
                log("BT передача восстановлена: $summary")
            }
            summary
        }.onFailure { err ->
            val root = err.cause ?: err
            val isSec = root is SecurityException
            val isDead = root is DeadObjectException
            val msg = "ОШИБКА [${transport.name}]: ${root.javaClass.simpleName}: ${root.message}"

            consecutiveFailures++
            recordTxFailure(msg, isSecurityError = isSec, silent = silent)

            if (isDead || consecutiveFailures == 2 || (consecutiveFailures > 2 && consecutiveFailures % 8 == 0)) {
                if (isDead) {
                    shizukuHidHostService = null
                    rawHidHostBinder = null
                }
                triggerAutoRebindIfAllowed(root.javaClass.simpleName)
            }
        }
    }

    private fun recordTxFailure(msg: String, isSecurityError: Boolean, silent: Boolean) {
        val now = System.currentTimeMillis()
        val cur = _status.value
        val stateChangedToFail = cur.lastTxOk != false
        val shizukuGranted = cur.shizukuPermissionGranted
        val osBlocked = isSecurityError && !shizukuGranted

        _status.value = cur.copy(
            lastResult = msg,
            txFailCount = cur.txFailCount + 1,
            lastTxOk = false,
            lastTxTimeMs = now,
            lastTxError = if (osBlocked) "OriginOS заблокировал BT в фоне (нужен Shizuku)" else msg,
            backgroundBlockedByOs = cur.backgroundBlockedByOs || osBlocked
        )

        if (!silent || stateChangedToFail || (now - lastSilentErrorLogMs > 3000L)) {
            lastSilentErrorLogMs = now
            log(msg)
            if (osBlocked) {
                log("⚠ OriginOS требует привилегий для BT в фоне: включи Shizuku (UID 2000) для 100% обхода!")
            }
        }
    }

    private fun triggerAutoRebindIfAllowed(reason: String) {
        val now = System.currentTimeMillis()
        if (now - lastAutoRebindMs < 4000L) return
        lastAutoRebindMs = now
        log("Авто-переподключение BluetoothHidHost ($reason)...")
        bindBluetoothHidHostProxy()
    }

    /**
     * Lightweight silent BT HID GET_REPORT(INPUT, 0x31/0x01) request used by Engine #1
     * to read real hardware D-Pad & analog L2/R2 in the background via ACTION_REPORT broadcast.
     */
    fun requestInputReportSilent(device: BluetoothDevice, reportId: Byte = 0x31, bufferSize: Int = 78): Boolean =
        synchronized(hidSendLock) {
            val service = shizukuHidHostService ?: return false
            return runCatching {
                val method = service.javaClass.methods.firstOrNull { it.name == "getReport" } ?: return false
                val paramTypes = method.parameterTypes
                var receiverObj: Any? = null
                val args = arrayOfNulls<Any>(paramTypes.size)
                var byteIdx = 0
                for (i in paramTypes.indices) {
                    val type = paramTypes[i]
                    args[i] = when {
                        type == BluetoothDevice::class.java -> device
                        type == Byte::class.javaPrimitiveType || type == Byte::class.java -> {
                            val v = if (byteIdx == 0) HID_REPORT_TYPE_INPUT else reportId
                            byteIdx++
                            v
                        }
                        type == Int::class.javaPrimitiveType || type == Int::class.java -> bufferSize
                        type == AttributionSource::class.java -> buildShellAttributionSource()
                        type.name.endsWith("SynchronousResultReceiver") -> {
                            receiverObj = createSynchronousResultReceiver(type)
                            receiverObj
                        }
                        else -> return false
                    }
                }
                val res = method.invoke(service, *args)
                val text = if (receiverObj != null) awaitSynchronousResult(receiverObj) else (res?.toString() ?: "void")
                !text.contains("false", ignoreCase = true)
            }.getOrDefault(false)
        }

    fun probeBluetoothInputReport(device: BluetoothDevice, reportId: Byte = 0x31): Result<String> =
        synchronized(hidSendLock) {
            if (shizukuHidHostService == null && rawHidHostBinder != null) {
                wrapHidHostBinderWithShizuku()
            }
            val service = shizukuHidHostService
                ?: return Result.failure(IllegalStateException("IBluetoothHidHost не подключён"))

            return runCatching {
                val candidates = service.javaClass.methods.filter { it.name == "getReport" }
                if (candidates.isEmpty()) throw NoSuchMethodException("getReport не найден")
                val method = candidates.first()
                val paramTypes = method.parameterTypes
                var receiverObj: Any? = null
                val args = arrayOfNulls<Any>(paramTypes.size)
                var byteIdx = 0
                for (i in paramTypes.indices) {
                    val type = paramTypes[i]
                    args[i] = when {
                        type == BluetoothDevice::class.java -> device
                        type == Byte::class.javaPrimitiveType || type == Byte::class.java -> {
                            val v = if (byteIdx == 0) 1.toByte() /* INPUT */ else reportId
                            byteIdx++
                            v
                        }
                        type == Int::class.javaPrimitiveType || type == Int::class.java -> 78
                        type == AttributionSource::class.java -> buildShellAttributionSource()
                        type.name.endsWith("SynchronousResultReceiver") -> {
                            receiverObj = createSynchronousResultReceiver(type)
                            receiverObj
                        }
                        else -> throw UnsupportedOperationException("Параметр ${type.name}")
                    }
                }
                val res = method.invoke(service, *args)
                val text = if (receiverObj != null) awaitSynchronousResult(receiverObj) else (res?.toString() ?: "void")
                val summary = "getReport(0x31): $text (Примечание: поток 48кГц BT-микрофона перехватывается ядром hid-playstation)"
                log(summary)
                summary
            }.onFailure { err ->
                val root = err.cause ?: err
                log("getReport(0x31) ошибка: ${root.javaClass.simpleName}: ${root.message}")
            }
        }

    private fun invokeHidMethod(
        service: Any,
        methodName: String,
        device: BluetoothDevice,
        reportType: Byte?,
        hexReport: String
    ): String {
        val candidates = service.javaClass.methods.filter { it.name == methodName }
        if (candidates.isEmpty()) {
            throw NoSuchMethodException("Метод $methodName не найден в IBluetoothHidHost")
        }

        val method: Method = candidates.first()
        val paramTypes = method.parameterTypes
        var receiverObj: Any? = null

        val args = arrayOfNulls<Any>(paramTypes.size)
        for (i in paramTypes.indices) {
            val type = paramTypes[i]
            args[i] = when {
                type == BluetoothDevice::class.java -> device
                type == Byte::class.javaPrimitiveType || type == Byte::class.java -> reportType ?: HID_REPORT_TYPE_OUTPUT
                type == String::class.java -> hexReport
                type == AttributionSource::class.java -> buildShellAttributionSource()
                type.name.endsWith("SynchronousResultReceiver") -> {
                    receiverObj = createSynchronousResultReceiver(type)
                    receiverObj
                }
                else -> throw UnsupportedOperationException("Неизвестный параметр ${type.name} в $methodName")
            }
        }

        val directReturn = method.invoke(service, *args)

        if (receiverObj != null) {
            return awaitSynchronousResult(receiverObj)
        }
        return directReturn?.toString() ?: "void (sent)"
    }

    private fun buildShellAttributionSource(): AttributionSource {
        val shizukuGranted = runCatching {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (!shizukuGranted) {
            return context.attributionSource
        }

        val uid = runCatching { Shizuku.getUid() }.getOrDefault(SHELL_UID)
        val pkg = if (uid == 0) "root" else SHELL_PACKAGE

        return runCatching {
            AttributionSource.Builder(uid)
                .setPackageName(pkg)
                .build()
        }.getOrElse {
            log("Fallback AttributionSource: ${it.message}")
            context.attributionSource
        }
    }

    private fun createSynchronousResultReceiver(receiverClass: Class<*>): Any {
        runCatching {
            val getMethod = receiverClass.getMethod("get")
            val instance = getMethod.invoke(null)
            if (instance != null) return instance
        }
        val ctor = receiverClass.getDeclaredConstructor()
        ctor.isAccessible = true
        return ctor.newInstance()
    }

    private fun awaitSynchronousResult(receiver: Any): String {
        return runCatching {
            val awaitMethod = receiver.javaClass.getMethod("awaitResultNoInterrupt", Duration::class.java)
            val result = awaitMethod.invoke(receiver, Duration.ofMillis(1200))
                ?: return "null result"
            val getValueMethod = result.javaClass.getMethod("getValue", Any::class.java)
            val value = getValueMethod.invoke(result, false)
            "async=$value"
        }.getOrElse { err ->
            val cause = err.cause ?: err
            throw cause
        }
    }

    private fun getBluetoothAdapter(): BluetoothAdapter? {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter
    }

    fun log(message: String) {
        val stamped = "[${timeFormat.format(Date())}] $message"
        val updated = (_status.value.logs + stamped).takeLast(MAX_LOGS)
        _status.value = _status.value.copy(logs = updated)
    }

    fun clearLogs() {
        _status.value = _status.value.copy(logs = emptyList())
    }
}
