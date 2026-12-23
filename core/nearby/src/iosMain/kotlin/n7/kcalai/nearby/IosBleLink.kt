package n7.kcalai.nearby

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.CBATTErrorSuccess
import platform.CoreBluetooth.CBATTErrorUnlikelyError
import platform.CoreBluetooth.CBATTRequest
import platform.CoreBluetooth.CBAdvertisementDataServiceUUIDsKey
import platform.CoreBluetooth.CBAttributePermissionsReadable
import platform.CoreBluetooth.CBAttributePermissionsWriteable
import platform.CoreBluetooth.CBCentralManager
import platform.CoreBluetooth.CBCentralManagerDelegateProtocol
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBCharacteristicPropertyRead
import platform.CoreBluetooth.CBCharacteristicPropertyWrite
import platform.CoreBluetooth.CBCharacteristicWriteWithResponse
import platform.CoreBluetooth.CBManager
import platform.CoreBluetooth.CBManagerAuthorizationAllowedAlways
import platform.CoreBluetooth.CBManagerAuthorizationNotDetermined
import platform.CoreBluetooth.CBManagerStatePoweredOn
import platform.CoreBluetooth.CBMutableCharacteristic
import platform.CoreBluetooth.CBMutableService
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBPeripheralDelegateProtocol
import platform.CoreBluetooth.CBPeripheralManager
import platform.CoreBluetooth.CBPeripheralManagerDelegateProtocol
import platform.CoreBluetooth.CBService
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.create
import platform.darwin.NSObject
import platform.posix.memcpy

/**
 * Bluetooth LE у iPhone — CoreBluetooth: свой сервис в эфире ([CBPeripheralManager]) и поиск чужих
 * ([CBCentralManager]). Протокол тот же, что у Android: сервис [BLE_SERVICE], имя чтением, еда записью
 * кусками, — телефоны разных платформ друг друга понимают.
 *
 * Bluetooth iOS спрашивает сама при первом обращении, поэтому до ответа менеджеры не создаются:
 * окно появляется только на [request] — на «поделиться» или «Включить» Зёрнышку.
 */
@OptIn(ExperimentalForeignApi::class)
class IosBleLink : BleLink {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val service = CBUUID.UUIDWithString(BLE_SERVICE)
    private val nameId = CBUUID.UUIDWithString(BLE_NAME)
    private val offerId = CBUUID.UUIDWithString(BLE_OFFER)

    override fun allowed(): Boolean = CBManager.authorization == CBManagerAuthorizationAllowedAlways

    override fun canAsk(): Boolean = CBManager.authorization == CBManagerAuthorizationNotDetermined

    /** Показать системное окно Bluetooth и дождаться ответа. */
    suspend fun request() {
        if (!canAsk()) return
        withContext(Dispatchers.Main) {
            centralReady()
        }
    }

    // --- Свой сервис в эфире ------------------------------------------------------------------

    /** Держим сами: CoreBluetooth ссылается на делегата слабо, и сборщик мусора убрал бы его, пока дневник открыт. */
    private var serving: CBPeripheralManagerDelegateProtocol? = null

    override fun advertise(name: String, onChunk: suspend (String, ByteArray) -> Boolean): Flow<Unit> = callbackFlow {
        if (!allowed()) {
            send(Unit)
            awaitClose { }
            return@callbackFlow
        }
        val nameBytes = name.encodeToByteArray()
        var manager: CBPeripheralManager? = null
        val delegate = object : NSObject(), CBPeripheralManagerDelegateProtocol {
            override fun peripheralManagerDidUpdateState(peripheral: CBPeripheralManager) {
                if (peripheral.state != CBManagerStatePoweredOn) return
                val name = CBMutableCharacteristic(nameId, CBCharacteristicPropertyRead, null, CBAttributePermissionsReadable)
                val offer = CBMutableCharacteristic(offerId, CBCharacteristicPropertyWrite, null, CBAttributePermissionsWriteable)
                val mine = CBMutableService(service, true)
                mine.setCharacteristics(listOf(name, offer))
                peripheral.removeAllServices()
                peripheral.addService(mine)
            }

            override fun peripheralManager(peripheral: CBPeripheralManager, didAddService: CBService, error: NSError?) {
                if (error != null) return
                peripheral.startAdvertising(mapOf(CBAdvertisementDataServiceUUIDsKey to listOf(service)))
            }

            override fun peripheralManager(peripheral: CBPeripheralManager, didReceiveReadRequest: CBATTRequest) {
                val offset = didReceiveReadRequest.offset.toInt().coerceAtMost(nameBytes.size)
                didReceiveReadRequest.value = nameBytes.copyOfRange(offset, nameBytes.size).toNSData()
                peripheral.respondToRequest(didReceiveReadRequest, CBATTErrorSuccess)
            }

            override fun peripheralManager(peripheral: CBPeripheralManager, didReceiveWriteRequests: List<*>) {
                val requests = didReceiveWriteRequests.filterIsInstance<CBATTRequest>()
                val first = requests.firstOrNull() ?: return
                // Длинная запись приходит пачкой частей по смещениям — склеиваем в один кусок.
                val chunk = requests.sortedBy { it.offset }.fold(ByteArray(0)) { all, part -> all + (part.value?.toByteArray() ?: ByteArray(0)) }
                val from = first.central.identifier.UUIDString
                val forOffer = requests.all { it.characteristic.UUID == offerId }
                launch {
                    val ok = forOffer && onChunk(from, chunk)
                    // Ответ — один, на первый запрос пачки: так требует CoreBluetooth.
                    peripheral.respondToRequest(first, if (ok) CBATTErrorSuccess else CBATTErrorUnlikelyError)
                }
            }
        }
        serving = delegate
        manager = CBPeripheralManager(delegate, null)
        send(Unit)
        awaitClose {
            manager?.stopAdvertising()
            manager?.removeAllServices()
            manager = null
            serving = null
        }
    }

    // --- Поиск и запись ------------------------------------------------------------------------

    private var central: CBCentralManager? = null
    private val powered = MutableStateFlow(false)

    /** Найденные телефоны: подключаются по объекту из поиска. */
    private val found = mutableMapOf<String, CBPeripheral>()

    /** События подключённых телефонов — каждому своя очередь: операции с ним ждут свой ответ. */
    private val events = mutableMapOf<String, Channel<Event>>()

    /** Куда идут находки, пока идёт поиск. */
    private var discovered: ((CBPeripheral) -> Unit)? = null

    private val centralDelegate = object : NSObject(), CBCentralManagerDelegateProtocol, CBPeripheralDelegateProtocol {
        override fun centralManagerDidUpdateState(central: CBCentralManager) {
            powered.value = central.state == CBManagerStatePoweredOn
        }

        override fun centralManager(central: CBCentralManager, didDiscoverPeripheral: CBPeripheral, advertisementData: Map<Any?, *>, RSSI: NSNumber) {
            discovered?.invoke(didDiscoverPeripheral)
        }

        override fun centralManager(central: CBCentralManager, didConnectPeripheral: CBPeripheral) {
            event(didConnectPeripheral, Event.Connected(true))
        }

        @ObjCSignatureOverride
        override fun centralManager(central: CBCentralManager, didFailToConnectPeripheral: CBPeripheral, error: NSError?) {
            event(didFailToConnectPeripheral, Event.Connected(false))
        }

        @ObjCSignatureOverride
        override fun centralManager(central: CBCentralManager, didDisconnectPeripheral: CBPeripheral, error: NSError?) {
            event(didDisconnectPeripheral, Event.Connected(false))
        }

        override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) {
            val mine = peripheral.services?.firstOrNull { (it as CBService).UUID == service } as? CBService
            if (mine == null || didDiscoverServices != null) event(peripheral, Event.Ready(false))
            else peripheral.discoverCharacteristics(listOf(nameId, offerId), mine)
        }

        override fun peripheral(peripheral: CBPeripheral, didDiscoverCharacteristicsForService: CBService, error: NSError?) {
            event(peripheral, Event.Ready(error == null))
        }

        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didUpdateValueForCharacteristic: CBCharacteristic, error: NSError?) {
            event(peripheral, Event.Read(if (error == null) didUpdateValueForCharacteristic.value?.toByteArray() else null))
        }

        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didWriteValueForCharacteristic: CBCharacteristic, error: NSError?) {
            event(peripheral, Event.Wrote(error == null))
        }
    }

    private fun event(peripheral: CBPeripheral, event: Event) {
        events[peripheral.identifier.UUIDString]?.trySend(event)
    }

    /** Менеджер поиска, когда Bluetooth включён; `null` — выключен. Первое создание и показывает окно. */
    private suspend fun centralReady(): CBCentralManager? {
        val manager = central ?: CBCentralManager(centralDelegate, null).also { central = it }
        val on = withTimeoutOrNull(POWER_MS) { powered.first { it } } ?: false
        return manager.takeIf { on }
    }

    override fun scan(): Flow<List<BlePeer>> = callbackFlow {
        send(emptyList())
        val manager = if (allowed()) centralReady() else null
        if (manager == null) {
            awaitClose { }
            return@callbackFlow
        }
        val names = mutableMapOf<String, String>()
        val asking = mutableSetOf<String>()
        // Имя читается подключением — по одному телефону за раз.
        val reading = Mutex()
        discovered = { peripheral ->
            val id = peripheral.identifier.UUIDString
            found[id] = peripheral
            if (id !in names && asking.add(id)) {
                launch {
                    val name = reading.withLock { readName(manager, peripheral) }
                    if (name != null) {
                        names[id] = name
                        trySend(names.map { (key, value) -> BlePeer(key, value) })
                    }
                    asking.remove(id)
                }
            }
        }
        manager.scanForPeripheralsWithServices(listOf(service), null)
        awaitClose {
            manager.stopScan()
            discovered = null
        }
    }

    private suspend fun readName(manager: CBCentralManager, peripheral: CBPeripheral): String? = session(manager, peripheral) { queue ->
        val characteristic = characteristic(peripheral, nameId) ?: return@session null
        peripheral.readValueForCharacteristic(characteristic)
        queue.await<Event.Read>()?.value?.let(::bleName)
    }

    override suspend fun send(id: String, data: ByteArray): Boolean = withContext(Dispatchers.Main) {
        val peripheral = found[id] ?: return@withContext false
        val manager = centralReady() ?: return@withContext false
        session(manager, peripheral) { queue ->
            val characteristic = characteristic(peripheral, offerId) ?: return@session false
            val size = peripheral.maximumWriteValueLengthForType(CBCharacteristicWriteWithResponse).toInt()
            bleFrames(data, size).all { frame ->
                peripheral.writeValue(frame.toNSData(), characteristic, CBCharacteristicWriteWithResponse)
                queue.await<Event.Wrote>()?.ok == true
            }
        } ?: false
    }

    /** Подключиться, найти наш сервис, сделать [work] — и отключиться. */
    private suspend fun <T> session(manager: CBCentralManager, peripheral: CBPeripheral, work: suspend (Channel<Event>) -> T): T? {
        val id = peripheral.identifier.UUIDString
        val queue = Channel<Event>(Channel.UNLIMITED)
        events[id] = queue
        peripheral.delegate = centralDelegate
        try {
            manager.connectPeripheral(peripheral, null)
            if (queue.await<Event.Connected>()?.ok != true) return null
            peripheral.discoverServices(listOf(service))
            if (queue.await<Event.Ready>()?.ok != true) return null
            return work(queue)
        } finally {
            manager.cancelPeripheralConnection(peripheral)
            events.remove(id)
        }
    }

    private fun characteristic(peripheral: CBPeripheral, id: CBUUID): CBCharacteristic? =
        (peripheral.services?.firstOrNull { (it as CBService).UUID == service } as? CBService)
            ?.characteristics?.firstOrNull { (it as CBCharacteristic).UUID == id } as? CBCharacteristic

    private suspend inline fun <reified T : Event> Channel<Event>.await(): T? = withTimeoutOrNull(STEP_MS) {
        var got: T? = null
        while (got == null) {
            val event = receive()
            if (event is T) got = event
            // Обрыв посреди операции — ждать нечего.
            else if (event is Event.Connected && !event.ok) break
        }
        got
    }

    private sealed interface Event {
        class Connected(val ok: Boolean) : Event
        class Ready(val ok: Boolean) : Event
        class Read(val value: ByteArray?) : Event
        class Wrote(val ok: Boolean) : Event
    }

    private companion object {
        /** Каждый шаг — подключение, чтение, запись — дольше этого не ждём: телефон ушёл. */
        const val STEP_MS = 10_000L

        /** Сколько ждать, пока Bluetooth отзовётся после создания менеджера (и окна разрешения). */
        const val POWER_MS = 30_000L
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val out = ByteArray(size)
    if (size > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
