package n7.kcalai.nearby

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.database.SentOfferEntity
import n7.kcalai.model.DishPart
import n7.kcalai.model.Nutriments
import n7.kcalai.repositories.NutrimentValidator

/**
 * Что один телефон предлагает записать другому.
 *
 * Снимок, а не ссылка на продукт. Ссылка вида `user:7` — это номер строки
 * в базе отправителя; на чужом телефоне под тем же номером лежит другая еда,
 * и разрешилась бы такая ссылка молча, с правдоподобным видом. `generic:7`
 * не лучше: справочник у двоих бывает разных версий. Поэтому едут сами числа —
 * ровно как их хранит дневник, который тоже кладёт снимок, а не ссылку.
 *
 * Приём пищи не передаётся: его определяет получатель по своим часам. Завтрак
 * отправителя и завтрак получателя — разное время, а поправить приём человек
 * может и после.
 *
 * @param from как зовут отправителя. Подпись, а не удостоверение: имя приходит
 *        с чужого телефона и ничем не подтверждено.
 * @param gtin код товара — единственная ссылка, переносимая между телефонами.
 *        `null` — еда без кода, и это обычное дело.
 * @param parts состав своего блюда на эти [grams]; `null` — не блюдо. Поле новое, но версия та же:
 *        приложение без него поле пропустит и запишет блюдо одной строкой — тем же итогом.
 * @param id номер отправки: с ним получатель вернёт [OfferAnswer]. `null` — отвечать некому: ссылка
 *        или старое приложение
 */
data class OfferPacket(
    val from: String,
    val food: String,
    val grams: Int,
    val nutriments: Nutriments,
    val gtin: String? = null,
    val parts: List<DishPart>? = null,
    val id: String? = null,
)

/** Версия протокола. Чужую не разбираем: понять наполовину хуже, чем промолчать. */
const val OFFER_VERSION = 1

/** Длиннее имя и название не нужны: они встают в реплику персонажа, а не в документ. */
const val OFFER_NAME_MAX = 80

/** Больше десяти килограммов за раз человек не ест, а ноль записывать нечего. */
private const val GRAMS_MAX = 10_000

/** В блюде из пузырька столько продуктов не бывает; больше — не блюдо, а мусор. */
private const val PARTS_MAX = 40

fun encodeOffer(packet: OfferPacket): String = buildJsonObject {
    put("v", OFFER_VERSION)
    put("from", packet.from)
    put("food", packet.food)
    put("grams", packet.grams)
    put("kcal100", packet.nutriments.kcal100)
    put("prot100", packet.nutriments.prot100)
    put("fat100", packet.nutriments.fat100)
    put("carb100", packet.nutriments.carb100)
    // Явным null, а не пропуском поля: «клетчатки нет на пачке» и «клетчатки ноль» —
    // разные вещи, и приняв первое за второе, получатель занизит себе недобор.
    put("fiber100", packet.nutriments.fiber100)
    packet.gtin?.let { put("gtin", it) }
    packet.parts?.let { put("parts", partsJson(it)) }
    packet.id?.let { put("id", it) }
}.toString()

private fun partsJson(parts: List<DishPart>): JsonArray = buildJsonArray {
    // Убранное из записи («сегодня без огурца») соседу не съедено — не едет.
    parts.filterNot { it.removed }.forEach { part ->
        add(
            buildJsonObject {
                put("name", part.name)
                put("grams", part.grams)
                put("kcal100", part.nutriments.kcal100)
                put("prot100", part.nutriments.prot100)
                put("fat100", part.nutriments.fat100)
                put("carb100", part.nutriments.carb100)
                put("fiber100", part.nutriments.fiber100)
            }
        )
    }
}

/**
 * Пакет из сети -> предложение. `null` — разбирать нечего: битый JSON, чужая
 * версия, пустое имя или числа, которых не бывает.
 *
 * Не бросает: пакет приходит с чужого телефона, и «пришла ерунда» — штатный
 * исход, из-за которого нельзя ронять приём.
 */
fun parseOffer(body: String): OfferPacket? {
    val json = parseObject(body) ?: return null
    if (json.int("v") != OFFER_VERSION) return null

    val from = json.text("from")?.clip() ?: return null
    val food = json.text("food")?.clip() ?: return null
    val grams = json.int("grams") ?: return null
    if (grams !in 1..GRAMS_MAX) return null

    val nutriments = json.nutriments() ?: return null

    return OfferPacket(
        from = from,
        food = food,
        grams = grams,
        nutriments = nutriments,
        gtin = json.text("gtin"),
        parts = (json["parts"] as? JsonArray)?.let(::parseParts),
        id = json.text("id")?.takeIf { it.isNotBlank() && it.length <= OFFER_NAME_MAX },
    )
}

/** Состав блюда, что ждёт ответа в предложении; `null` — пришло не блюдо. */
fun offerParts(offer: PeerOfferEntity): List<DishPart>? = offerParts(offer.parts)

private fun offerParts(body: String?): List<DishPart>? = body?.let { (parseElement(it) as? JsonArray)?.let(::parseParts) }

/**
 * Пакет из сети -> строка для базы.
 *
 * День и время ставит получатель, а не отправитель: часы у телефонов расходятся,
 * а предложение обязано встать в сегодняшнюю переписку получателя.
 */
fun OfferPacket.toOffer(now: Long, day: Long) = PeerOfferEntity(
    fromName = from,
    displayName = food,
    grams = grams,
    kcal100 = nutriments.kcal100,
    prot100 = nutriments.prot100,
    fat100 = nutriments.fat100,
    carb100 = nutriments.carb100,
    fiber100 = nutriments.fiber100,
    gtin = gtin,
    parts = parts?.let { partsJson(it).toString() },
    dateEpochDay = day,
    createdAt = now,
    replyKey = id,
)

/** Отправляемое -> строка для базы. @param to кому; `null` — ссылкой */
fun OfferPacket.toSent(key: String, to: String?, now: Long, day: Long) = SentOfferEntity(
    replyKey = key,
    toName = to,
    displayName = food,
    grams = grams,
    kcal100 = nutriments.kcal100,
    prot100 = nutriments.prot100,
    fat100 = nutriments.fat100,
    carb100 = nutriments.carb100,
    fiber100 = nutriments.fiber100,
    parts = parts?.let { partsJson(it).toString() },
    dateEpochDay = day,
    createdAt = now,
)

/** Отправленное -> тот же пакет: «Ещё раз» шлёт его с прежним номером, и второй карточки у получателя не будет. */
fun SentOfferEntity.toPacket(from: String) = OfferPacket(
    from = from,
    food = displayName,
    grams = grams,
    nutriments = Nutriments(kcal100, prot100, fat100, carb100, fiber100),
    parts = offerParts(parts),
    id = replyKey,
)

/**
 * Состав — довесок к еде: что-то в нём не так — `null`, и еда запишется одной строкой.
 * Блюдо — от двух продуктов: из одного это просто продукт.
 */
private fun parseParts(array: JsonArray): List<DishPart>? {
    if (array.size !in 2..PARTS_MAX) return null
    return array.map { element ->
        val part = element as? JsonObject ?: return null
        val grams = part.int("grams")?.takeIf { it in 1..GRAMS_MAX } ?: return null
        DishPart(
            name = part.text("name")?.clip() ?: return null,
            grams = grams,
            nutriments = part.nutriments() ?: return null,
        )
    }
}

/**
 * Тот же валидатор, что у набранного руками: свой сервер проверяют, и чужой
 * телефон тем более. Предупреждение о балансе здесь не помеха — человек
 * предложение ещё увидит и подтвердит сам.
 */
private fun JsonObject.nutriments(): Nutriments? {
    val nutriments = Nutriments(
        kcal100 = int("kcal100") ?: return null,
        prot100 = int("prot100") ?: return null,
        fat100 = int("fat100") ?: return null,
        carb100 = int("carb100") ?: return null,
        // Отсутствующее поле и явный null — одно и то же: клетчатка неизвестна.
        fiber100 = int("fiber100"),
    )
    return nutriments.takeIf { NutrimentValidator.check(it).error == null }
}

internal fun parseObject(body: String): JsonObject? = parseElement(body) as? JsonObject

private fun parseElement(body: String) = try {
    Json.parseToJsonElement(body)
} catch (error: SerializationException) {
    null
} catch (error: IllegalArgumentException) {
    null
}

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }?.toInt()

/** Пустое отбрасывается, длинное укорачивается: из-за подписи терять еду незачем. */
private fun String.clip(): String? = trim().takeIf { it.isNotEmpty() }?.take(OFFER_NAME_MAX)
