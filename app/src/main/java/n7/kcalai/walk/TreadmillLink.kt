package n7.kcalai.walk

/** Связь с дорожкой, как её видит [TreadmillLink]: Bluetooth — [TreadmillGatt]. */
interface TreadmillConnection {
    /** Подключена ли дорожка сейчас. */
    val connected: Boolean

    /**
     * Ждать дорожку снова: Android подключится сам, как только она появится в эфире.
     *
     * @return ждём; нет — связь мертва (Bluetooth выключали), её надо закрыть
     */
    fun reconnect(): Boolean

    fun close()
}

/**
 * Связь с беговой дорожкой — одна на процесс. Живёт не в сервисе-спутнике: система будит его, когда
 * дорожка рядом, но отвязывает через несколько секунд, а связь должна жить, пока по дорожке идут.
 *
 * Система сообщает только о переходе «не было — появилась»: о дорожке, которую уже считает рядом, второй раз
 * не скажет. Поэтому оборванная или не удавшаяся с первого раза связь не забывается, а ждёт дорожку сама, —
 * иначе подключение застревает до тех пор, пока дорожку не выключат и не включат.
 *
 * @param address адрес выбранной дорожки; `null` — не выбирали
 * @param open открыть связь; `null` — Bluetooth выключен или не разрешён. `down` — связь оборвалась
 * @param onGone дорожка пропала со связи
 */
class TreadmillLink(
    private val address: () -> String?,
    private val open: (address: String, down: () -> Unit) -> TreadmillConnection?,
    private val onGone: () -> Unit,
) {
    private var connection: TreadmillConnection? = null

    /** Дорожка рядом: подключиться, если ещё нет, или подтолкнуть ждущую связь. */
    @Synchronized
    fun appeared() {
        connection?.let { current ->
            if (current.connected || current.reconnect()) return
            drop(current)
        }
        val mac = address() ?: return
        var opened: TreadmillConnection? = null
        opened = open(mac) { dropped(opened) }
        connection = opened
    }

    /** Дорожку забыли: связь закрыть, чтобы она не ждала забытую дорожку. */
    @Synchronized
    fun forget() {
        connection?.let(::drop)
        onGone()
    }

    @Synchronized
    private fun dropped(which: TreadmillConnection?) {
        onGone()
        if (which != null && which === connection && !which.reconnect()) drop(which)
    }

    private fun drop(which: TreadmillConnection) {
        which.close()
        connection = null
    }
}
