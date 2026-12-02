package n7.kcalai.walk

import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.edit
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import n7.kcalai.repositories.TreadmillPairing

/**
 * Беговая дорожка — спутник телефона (CompanionDeviceManager). Её выбирают один раз системным окном,
 * и дальше система сама будит приложение, когда дорожка включилась рядом (см. [TreadmillCompanionService]),
 * даже если приложение закрыто. Без своего сервиса переднего плана и без поиска в фоне: держит
 * подключение система, пока дорожка рядом.
 *
 * Одна на процесс: выбранную дорожку по имени видит общий код ([TreadmillPairing]).
 *
 * @param onForget дорожку забыли — закрыть связь с ней
 */
class TreadmillCompanion(context: Context, private val onForget: () -> Unit = {}) : TreadmillPairing {

    private val app = context.applicationContext
    private val manager = app.getSystemService(CompanionDeviceManager::class.java)
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Адрес выбранной дорожки; `null` — ещё не выбирали. */
    val address: String? get() = prefs.getString(KEY_ADDRESS, null)

    private val name = MutableStateFlow(address?.let { prefs.getString(KEY_NAME, null) ?: knownName() ?: it })

    override val chosen: StateFlow<String?> = name.asStateFlow()

    /** Имя дорожки, выбранной до того, как имя стали запоминать: его помнит система. */
    private fun knownName(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val id = prefs.getInt(KEY_ID, NO_ID)
        return runCatching { manager?.myAssociations?.firstOrNull { it.id == id }?.displayName?.toString() }.getOrNull()
    }

    /** Забыть дорожку и в системе: она больше не будит приложение и не подключается. */
    override fun forget() {
        val mac = address ?: return
        disassociate(prefs.getInt(KEY_ID, NO_ID), mac)
        prefs.edit { clear() }
        name.value = null
        onForget()
    }

    private fun disassociate(id: Int, mac: String) {
        val cdm = manager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && id != NO_ID) {
                cdm.disassociate(id)
            } else {
                @Suppress("DEPRECATION")
                cdm.disassociate(mac)
            }
        }
    }

    /** Телефон умеет спутников — без них остаётся подключение, пока жив процесс. */
    val supported: Boolean get() = manager != null

    /**
     * Показать системный выбор дорожки: в списке только тренажёры FTMS рядом.
     *
     * @param onChooser окно выбора — запустить через `StartIntentSenderForResult`
     * @param onChosen выбор сделан (Android 13+ сообщает о нём сам; раньше — результатом окна, см. [chosen])
     */
    fun choose(onChooser: (IntentSender) -> Unit, onChosen: (Boolean) -> Unit) {
        val cdm = manager ?: return onChosen(false)
        val filter = BluetoothLeDeviceFilter.Builder()
            .setScanFilter(ScanFilter.Builder().setServiceUuid(ParcelUuid(TreadmillGatt.FTMS)).build())
            .build()
        val request = AssociationRequest.Builder().addDeviceFilter(filter).build()
        val callback = object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) = onChooser(intentSender)

            @Deprecated("До Android 13 окно выбора приходит сюда")
            override fun onDeviceFound(intentSender: IntentSender) = onChooser(intentSender)

            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                val mac = associationInfo.deviceMacAddress?.toString()?.uppercase()
                if (mac != null) remember(mac, associationInfo.id, associationInfo.displayName?.toString())
                onChosen(mac != null)
            }

            override fun onFailure(error: CharSequence?) = onChosen(false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            cdm.associate(request, app.mainExecutor, callback)
        } else {
            @Suppress("DEPRECATION")
            cdm.associate(request, callback, null)
        }
    }

    /**
     * Результат окна выбора. С Android 13 выбор приходит в [choose] сам — здесь только отказ;
     * раньше дорожка — в результате окна.
     *
     * @return выбрана ли дорожка; `null` — ждать сообщения о выборе в [choose]
     */
    fun onChooserResult(ok: Boolean, data: Intent?): Boolean? {
        if (!ok) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return null
        val result = data?.let { IntentCompat.getParcelableExtra(it, CompanionDeviceManager.EXTRA_DEVICE, ScanResult::class.java) }
        val mac = result?.device?.address ?: return false
        remember(mac, NO_ID, result.scanRecord?.deviceName)
        return true
    }

    /** Просить систему будить приложение, когда выбранная дорожка рядом. */
    fun observe() {
        val cdm = manager ?: return
        val mac = address ?: return
        runCatching {
            val id = prefs.getInt(KEY_ID, NO_ID)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && id != NO_ID) {
                cdm.startObservingDevicePresence(ObservingDevicePresenceRequest.Builder().setAssociationId(id).build())
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                cdm.startObservingDevicePresence(mac)
            }
        }
    }

    /** Новая дорожка — прежняя забывается и в системе, чтобы та, из зала, не будила приложение. */
    private fun remember(mac: String, id: Int, displayName: String?) {
        val oldMac = address
        val oldId = prefs.getInt(KEY_ID, NO_ID)
        // Ту же дорожку выбрали снова: по адресу её не забывать — забылась бы и новая запись.
        val replaced = oldMac != mac || (oldId != id && oldId != NO_ID && id != NO_ID)
        if (oldMac != null && replaced) {
            disassociate(oldId, oldMac)
            // Связь с прежней дорожкой закрыть: подключаться теперь к новой.
            onForget()
        }
        prefs.edit {
            putString(KEY_ADDRESS, mac)
            putInt(KEY_ID, id)
            putString(KEY_NAME, displayName)
        }
        name.value = displayName ?: mac
    }

    private companion object {
        const val PREFS = "treadmill"
        const val KEY_ADDRESS = "address"
        const val KEY_ID = "association"
        const val KEY_NAME = "name"
        const val NO_ID = -1
    }
}
