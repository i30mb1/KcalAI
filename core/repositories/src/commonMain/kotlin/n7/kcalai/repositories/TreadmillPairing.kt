package n7.kcalai.repositories

import kotlinx.coroutines.flow.StateFlow

/**
 * Выбранная беговая дорожка — то, что о ней помнит платформа: Android — спутник CompanionDeviceManager,
 * iOS — CoreBluetooth. Выбирает её платформа своим окном; что сказать и когда сменить или забыть, решает
 * общий код.
 */
interface TreadmillPairing {
    /** Имя выбранной дорожки; `null` — не выбрана. */
    val chosen: StateFlow<String?>

    /** Забыть дорожку — и в системе: она больше не будит телефон и не подключается. */
    fun forget()
}
