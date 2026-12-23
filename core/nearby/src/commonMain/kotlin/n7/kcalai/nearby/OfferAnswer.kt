package n7.kcalai.nearby

import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import n7.kcalai.database.PeerOfferEntity
import kotlin.time.Clock

/**
 * Что получатель решил о присланной еде — обратно отправителю.
 *
 * Едет тем же путём, что еда: по сети — на [OFFER_PATH], по Bluetooth — в [BLE_OFFER]. Старое приложение его
 * не поймёт и откажет, как любому незнакомому пакету.
 *
 * @param key номер отправки из [OfferPacket.id]
 */
data class OfferAnswer(val key: String, val yes: Boolean)

fun encodeAnswer(answer: OfferAnswer): String = buildJsonObject {
    put("v", OFFER_VERSION)
    put("answer", answer.key)
    put("yes", answer.yes)
}.toString()

/** Пакет из сети -> ответ; `null` — это не ответ. */
fun parseAnswer(body: String): OfferAnswer? {
    val json = parseObject(body) ?: return null
    if (json.int("v") != OFFER_VERSION) return null
    return OfferAnswer(
        key = json.text("answer")?.takeIf(String::isNotBlank) ?: return null,
        yes = (json["yes"] as? JsonPrimitive)?.booleanOrNull ?: return null,
    )
}

/** Куда приёмник кладёт пришедшее. Базу он не знает — её подставляет приложение. */
interface OfferInbox {

    /** Сколько предложений за [day] уже ждёт ответа: по ним считается предел. */
    suspend fun waiting(day: Long): Int

    /** Предложение с таким номером уже пришло: «принято» потерялось, и его прислали снова. */
    suspend fun has(key: String): Boolean = false

    suspend fun receive(offer: PeerOfferEntity)

    /** Ответ на еду, которую отправили отсюда. @return наша ли она */
    suspend fun answered(answer: OfferAnswer): Boolean = false
}

/** Что стало с пакетом. */
enum class OfferVerdict { TAKEN, FULL, REFUSED }

/** Разобрать пришедшее — еду или ответ — и положить куда надо. Одно на оба пути: сеть и Bluetooth. */
suspend fun OfferInbox.take(
    body: String,
    clock: Clock = Clock.System,
    zone: TimeZone = TimeZone.currentSystemDefault(),
): OfferVerdict {
    parseAnswer(body)?.let { return if (answered(it)) OfferVerdict.TAKEN else OfferVerdict.REFUSED }
    val packet = parseOffer(body) ?: return OfferVerdict.REFUSED
    if (packet.id != null && has(packet.id)) return OfferVerdict.TAKEN
    val day = clock.todayIn(zone).toEpochDays()
    if (waiting(day) >= OFFERS_WAITING_MAX) return OfferVerdict.FULL
    receive(packet.toOffer(now = clock.now().toEpochMilliseconds(), day = day))
    return OfferVerdict.TAKEN
}
