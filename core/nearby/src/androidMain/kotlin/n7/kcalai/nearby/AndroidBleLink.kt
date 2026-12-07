package n7.kcalai.nearby

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import n7.kcalai.model.Log
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Bluetooth LE на Android: сервер GATT с нашим сервисом и объявление о нём, поиск по UUID сервиса
 * и запись кусками. Что писать и что принимать, решает общий код ([BleOffers], [bleFrames]).
 *
 * Только с Android 12: раньше поиск по Bluetooth требовал разрешения на местоположение, а просить его
 * ради соседа незачем — там остаётся Wi-Fi.
 */
@SuppressLint("MissingPermission")
class AndroidBleLink(context: Context) : BleLink {

    private val app = context.applicationContext
    private val manager = app.getSystemService(BluetoothManager::class.java)
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Найденные телефоны: подключаются по объекту из поиска — адрес в эфире случайный, по строке его не найти. */
    private val devices = ConcurrentHashMap<String, BluetoothDevice>()

    private fun adapter(): BluetoothAdapter? = manager?.adapter?.takeIf { permitted() && it.isEnabled }

    private fun permitted(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            PERMISSIONS.all { app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    override fun allowed(): Boolean = adapter() != null

    override fun canAsk(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !permitted() && !prefs.getBoolean(ASKED, false)

    /** Что спросить вместе с домашней сетью; пусто — спрашивать нечего. */
    fun permissionsToAsk(): List<String> = if (canAsk()) PERMISSIONS.toList() else emptyList()

    /** Окно показали: второй раз не спрашиваем — отказ значит «живу без Bluetooth». */
    fun markAsked() {
        prefs.edit().putBoolean(ASKED, true).apply()
    }

    override fun advertise(name: String, onChunk: suspend (String, ByteArray) -> Boolean): Flow<Unit> = callbackFlow {
        val adapter = adapter()
        val advertiser = adapter?.bluetoothLeAdvertiser
        if (adapter == null || advertiser == null) {
            send(Unit)
            awaitClose { }
            return@callbackFlow
        }
        val nameBytes = name.encodeToByteArray()
        val prepared = ConcurrentHashMap<String, ByteArray>()
        var server: BluetoothGattServer? = null

        fun respond(device: BluetoothDevice, requestId: Int, ok: Boolean, offset: Int = 0, value: ByteArray? = null) {
            runCatching { server?.sendResponse(device, requestId, if (ok) BluetoothGatt.GATT_SUCCESS else REJECTED, offset, value) }
        }

        val advertising = object : AdvertiseCallback() {
            override fun onStartFailure(errorCode: Int) {
                Log.w(TAG, "объявить себя по Bluetooth не вышло: $errorCode")
            }
        }
        val callback = object : BluetoothGattServerCallback() {
            override fun onServiceAdded(status: Int, service: BluetoothGattService) {
                if (status != BluetoothGatt.GATT_SUCCESS) return
                val settings = AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                    .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                    .setConnectable(true)
                    .build()
                val data = AdvertiseData.Builder().addServiceUuid(ParcelUuid(SERVICE)).build()
                runCatching { advertiser.startAdvertising(settings, data, advertising) }
                    .onFailure { Log.w(TAG, "объявление по Bluetooth: $it") }
            }

            override fun onCharacteristicReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, characteristic: BluetoothGattCharacteristic) {
                val value = if (characteristic.uuid == NAME) nameBytes else ByteArray(0)
                respond(device, requestId, ok = true, offset = offset, value = value.copyOfRange(offset.coerceAtMost(value.size), value.size))
            }

            override fun onCharacteristicWriteRequest(
                device: BluetoothDevice,
                requestId: Int,
                characteristic: BluetoothGattCharacteristic,
                preparedWrite: Boolean,
                responseNeeded: Boolean,
                offset: Int,
                value: ByteArray,
            ) {
                if (characteristic.uuid != OFFER) {
                    if (responseNeeded) respond(device, requestId, ok = false)
                    return
                }
                // Длинную запись система присылает частями — собираем до команды «выполнить».
                if (preparedWrite) {
                    prepared[device.address] = (prepared[device.address] ?: ByteArray(0)) + value
                    if (responseNeeded) respond(device, requestId, ok = true, offset = offset, value = value)
                    return
                }
                // Отвечаем после разбора: следующий кусок отправитель шлёт только после ответа — порядок держится.
                launch {
                    val ok = onChunk(device.address, value)
                    if (responseNeeded) respond(device, requestId, ok)
                }
            }

            override fun onExecuteWrite(device: BluetoothDevice, requestId: Int, execute: Boolean) {
                val value = prepared.remove(device.address)
                if (!execute || value == null) {
                    respond(device, requestId, ok = true)
                    return
                }
                launch { respond(device, requestId, onChunk(device.address, value)) }
            }
        }
        server = manager?.openGattServer(app, callback)
        val opened = server
        if (opened == null) {
            send(Unit)
            awaitClose { }
            return@callbackFlow
        }
        val service = BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(BluetoothGattCharacteristic(NAME, BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ))
            addCharacteristic(BluetoothGattCharacteristic(OFFER, BluetoothGattCharacteristic.PROPERTY_WRITE, BluetoothGattCharacteristic.PERMISSION_WRITE))
        }
        opened.addService(service)
        send(Unit)
        awaitClose {
            runCatching { advertiser.stopAdvertising(advertising) }
            runCatching { opened.close() }
        }
    }

    override fun scan(): Flow<List<BlePeer>> = callbackFlow {
        val scanner = adapter()?.bluetoothLeScanner
        send(emptyList())
        if (scanner == null) {
            awaitClose { }
            return@callbackFlow
        }
        val names = ConcurrentHashMap<String, String>()
        val asking = ConcurrentHashMap.newKeySet<String>()
        // Имя читается подключением, а подключений Android держит немного: по одному.
        val reading = Mutex()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                val id = device.address
                devices[id] = device
                if (names.containsKey(id) || !asking.add(id)) return
                launch {
                    val name = reading.withLock { readName(device) }
                    if (name != null) {
                        names[id] = name
                        trySend(names.map { (key, value) -> BlePeer(key, value) })
                    }
                    // Не прочиталось — спросим, когда телефон попадётся в эфире снова.
                    asking.remove(id)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "поиск по Bluetooth не вышел: $errorCode")
            }
        }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        runCatching { scanner.startScan(listOf(filter), settings, callback) }.onFailure { Log.w(TAG, "поиск по Bluetooth: $it") }
        awaitClose { runCatching { scanner.stopScan(callback) } }
    }

    private suspend fun readName(device: BluetoothDevice): String? = Session(device).use { session ->
        if (!session.connect()) return@use null
        val characteristic = session.find(NAME) ?: return@use null
        session.read(characteristic)?.let(::bleName)
    }

    override suspend fun send(id: String, data: ByteArray): Boolean {
        val device = devices[id] ?: return false
        if (adapter() == null) return false
        return Session(device).use { session ->
            if (!session.connect()) return@use false
            val size = session.mtu(MTU_WANTED) - ATT_HEADER
            val characteristic = session.find(OFFER) ?: return@use false
            bleFrames(data, size).all { session.write(characteristic, it) }
        }
    }

    /** Одно подключение к телефону рядом: операции по очереди, каждая ждёт свой ответ. */
    private inner class Session(private val device: BluetoothDevice) : AutoCloseable {

        private val events = Channel<Event>(Channel.UNLIMITED)
        private var gatt: BluetoothGatt? = null

        private val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                events.trySend(Event.State(newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS))
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                events.trySend(Event.Mtu(if (status == BluetoothGatt.GATT_SUCCESS) mtu else ATT_MTU_MIN))
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                events.trySend(Event.Services(status == BluetoothGatt.GATT_SUCCESS))
            }

            override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                events.trySend(Event.Read(value.takeIf { status == BluetoothGatt.GATT_SUCCESS }))
            }

            @Deprecated("До Android 13 значение приходит в самой характеристике")
            override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) events.trySend(Event.Read(characteristic.value.takeIf { status == BluetoothGatt.GATT_SUCCESS }))
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                events.trySend(Event.Write(status == BluetoothGatt.GATT_SUCCESS))
            }
        }

        private suspend inline fun <reified T : Event> await(): T? = withTimeoutOrNull(STEP_MS) {
            while (true) {
                val event = events.receive()
                if (event is T) return@withTimeoutOrNull event
                // Обрыв посреди операции — ждать нечего.
                if (event is Event.State && !event.connected) return@withTimeoutOrNull null
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }

        suspend fun connect(): Boolean {
            gatt = device.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE) ?: return false
            if (await<Event.State>()?.connected != true) return false
            if (gatt?.discoverServices() != true) return false
            return await<Event.Services>()?.ok == true
        }

        suspend fun mtu(wanted: Int): Int {
            if (gatt?.requestMtu(wanted) != true) return ATT_MTU_MIN
            return await<Event.Mtu>()?.mtu ?: ATT_MTU_MIN
        }

        fun find(uuid: UUID): BluetoothGattCharacteristic? = gatt?.getService(SERVICE)?.getCharacteristic(uuid)

        suspend fun read(characteristic: BluetoothGattCharacteristic): ByteArray? {
            if (gatt?.readCharacteristic(characteristic) != true) return null
            return await<Event.Read>()?.value
        }

        suspend fun write(characteristic: BluetoothGattCharacteristic, value: ByteArray): Boolean {
            val gatt = gatt ?: return false
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(characteristic, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                characteristic.value = value
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(characteristic)
            }
            return started && await<Event.Write>()?.ok == true
        }

        override fun close() {
            runCatching { gatt?.disconnect() }
            runCatching { gatt?.close() }
            gatt = null
        }
    }

    private sealed interface Event {
        class State(val connected: Boolean) : Event
        class Mtu(val mtu: Int) : Event
        class Services(val ok: Boolean) : Event
        class Read(val value: ByteArray?) : Event
        class Write(val ok: Boolean) : Event
    }

    private companion object {
        const val TAG = "AndroidBleLink"
        const val PREFS = "nearby_ble"
        const val ASKED = "asked"

        val PERMISSIONS = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
        )

        val SERVICE: UUID = UUID.fromString(BLE_SERVICE)
        val NAME: UUID = UUID.fromString(BLE_NAME)
        val OFFER: UUID = UUID.fromString(BLE_OFFER)

        /** Ответ «не принято» — ошибка приложения в протоколе ATT. */
        const val REJECTED = 0x80

        /** Сколько просим: в кусок влезает 180 байт, блюдо — за несколько записей. */
        const val MTU_WANTED = 185
        const val ATT_MTU_MIN = 23
        const val ATT_HEADER = 3

        /** Каждый шаг — подключение, чтение, запись — дольше этого не ждём: телефон ушёл. */
        const val STEP_MS = 10_000L
    }
}
