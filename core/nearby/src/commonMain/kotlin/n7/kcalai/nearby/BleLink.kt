package n7.kcalai.nearby

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/**
 * Телефон рядом по Bluetooth LE — когда общего Wi-Fi нет: в кафе, на улице, в гостях без пароля.
 *
 * Bluetooth LE есть и у Android, и у iPhone, и это один протокол — в отличие от Wi-Fi Direct, которого
 * у iOS нет. Пакет с едой маленький, а дальность — комната: ровно «рядом».
 *
 * Тонкий адаптер платформы: объявить свой сервис, найти чужие, записать байты. Что в них и можно ли
 * их принять, решает общий код — [BleOffers] и [bleFrames].
 */
interface BleLink {

    /** Можно ли сейчас: Bluetooth включён и разрешён приложению. */
    fun allowed(): Boolean

    /**
     * Можно ли ещё спросить разрешение. Спрашивают один раз — вместе с домашней сетью, на «поделиться»
     * или «Включить» Зёрнышку: отказали — живём без Bluetooth, через Wi-Fi.
     */
    fun canAsk(): Boolean = false

    /**
     * Объявлять себя и принимать, пока на поток подписаны: имя — для чтения, еду — записью кусками.
     *
     * @param onChunk кусок, записанный телефоном [from]; ответ уходит записавшему: `false` — отказ
     */
    fun advertise(name: String, onChunk: suspend (from: String, chunk: ByteArray) -> Boolean): Flow<Unit>

    /** Кто рядом объявляет наш сервис. Ищем, пока подписаны: поиск держит радио. */
    fun scan(): Flow<List<BlePeer>>

    /**
     * Записать [data] телефону [id] кусками [bleFrames] — каждый с ответом, по порядку.
     *
     * @return ответ на последний кусок: приняли ли пакет
     */
    suspend fun send(id: String, data: ByteArray): Boolean
}

/**
 * Телефон рядом по Bluetooth.
 *
 * @param id как его зовёт платформа: адрес на Android, идентификатор на iOS. Не постоянный — адрес
 *        в эфире меняется, — но на время одного «поделиться» его хватает.
 */
data class BlePeer(val id: String, val name: String)

/** Наш сервис в эфире. UUID свой, случайный: короткие номера раздаёт Bluetooth SIG. */
const val BLE_SERVICE = "9f17acd7-0de7-40c0-bb0f-3d811ac01dd5"

/** Имя владельца — читается, как назвался персонажам. */
const val BLE_NAME = "9f17acd8-0de7-40c0-bb0f-3d811ac01dd5"

/** Еда — записывается кусками [bleFrames]. */
const val BLE_OFFER = "9f17acd9-0de7-40c0-bb0f-3d811ac01dd5"

/** Признак последнего куска — в первом байте. */
private const val LAST: Byte = 1

/** Больше пакет не бывает: блюдо из сорока продуктов — около 6 КБ. Сверх — чужое или поломка. */
const val OFFER_PACKET_MAX = 16 * 1024

/**
 * Пакет — кусками по [size] байт с заголовком: первый байт говорит, последний ли кусок. Размер задаёт
 * платформа: сколько влезает в одну запись после договорённости о MTU.
 */
fun bleFrames(data: ByteArray, size: Int): List<ByteArray> {
    val payload = (size - 1).coerceAtLeast(1)
    val pieces = if (data.isEmpty()) listOf(data) else data.toList().chunked(payload).map { it.toByteArray() }
    return pieces.mapIndexed { i, piece -> byteArrayOf(if (i == pieces.lastIndex) LAST else 0) + piece }
}

/** Имя из характеристики; `null` — пусто. Длинное укорачивается, как в пакете. */
fun bleName(bytes: ByteArray): String? = bytes.decodeToString().trim().takeIf { it.isNotEmpty() }?.take(OFFER_NAME_MAX)

/**
 * Приём еды по Bluetooth: куски от каждого телефона собираются отдельно, собранное проходит те же проверки,
 * что пакет из сети, — и ложится туда же.
 */
class BleOffers(
    private val inbox: OfferInbox,
    private val clock: Clock = Clock.System,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
) {
    private val parts = mutableMapOf<String, ByteArray>()
    private val broken = mutableSetOf<String>()
    private val lock = Mutex()

    /** @return принят ли кусок; для последнего — принят ли весь пакет */
    suspend fun onChunk(from: String, chunk: ByteArray): Boolean {
        if (chunk.isEmpty()) return false
        val whole = lock.withLock {
            // Переполненный пакет отвергается до конца: хвост без начала — не пакет.
            if (from in broken) {
                if (chunk[0] == LAST) broken.remove(from)
                return false
            }
            val got = (parts[from] ?: ByteArray(0)) + chunk.copyOfRange(1, chunk.size)
            if (got.size > OFFER_PACKET_MAX) {
                parts.remove(from)
                if (chunk[0] != LAST) broken += from
                return false
            }
            if (chunk[0] != LAST) {
                parts[from] = got
                return true
            }
            parts.remove(from)
            got
        }
        val packet = parseOffer(whole.decodeToString()) ?: return false
        val day = clock.todayIn(zone).toEpochDays()
        if (inbox.waiting(day) >= OFFERS_WAITING_MAX) return false
        inbox.receive(packet.toOffer(now = clock.now().toEpochMilliseconds(), day = day))
        return true
    }
}
