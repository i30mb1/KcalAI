package n7.kcalai.feature.diary

import n7.kcalai.database.Choice
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.database.SentOfferEntity

/**
 * Предложение соседа словами Яйца.
 *
 * Функцией, а не в разметке — как [outboxOffer]: что сказано, проверяется тестом,
 * а не глазами.
 *
 * «Передаёт», а не «ты съел»: род по имени не угадывается, а приложение говорит
 * о человеке в роде только там, где пол известен. Имя к тому же пришло с чужого
 * телефона и ничем не подтверждено — пересказ здесь честнее утверждения.
 */
fun peerOffer(fromName: String, food: String, grams: Int): String =
    "$fromName передаёт: $food, $grams г. Записать?"

/** Отправленное — одной строкой: «Кефир, 200 г → Аня». [to] `null` — ушло ссылкой. */
fun sentFood(food: String, grams: Int, to: String?): String = "$food, $grams г → ${to ?: "ссылкой"}"

/**
 * Что стало с отправленным — пометкой в углу карточки.
 *
 * @param mark `null` — сказать нечего: ушло ссылкой, и кто запишет, не узнать, или ответа за день так и не было
 */
enum class SentState(val mark: String?) {
    SENDING("отправляю…"),
    WAITING("ждёт ответа"),
    ACCEPTED("✓ записано"),
    DECLINED("не в этот раз"),

    /** Телефон далеко или приложение закрыто. Тап по карточке шлёт ещё раз. */
    FAILED("не дошло · ещё раз"),
    QUIET(null),
}

/**
 * @param sending отправка идёт прямо сейчас
 * @param isToday карточка сегодняшняя: вчерашнюю уже не ждут — старое приложение ответа не присылает вовсе
 */
fun sentState(offer: SentOfferEntity, sending: Boolean, isToday: Boolean): SentState = when {
    offer.toName == null -> SentState.QUIET
    offer.choice == Choice.YES -> SentState.ACCEPTED
    offer.choice == Choice.NO -> SentState.DECLINED
    sending -> SentState.SENDING
    !isToday -> SentState.QUIET
    offer.delivered -> SentState.WAITING
    else -> SentState.FAILED
}

/**
 * Предложение держит слово: пришло после последней записи и ждёт ответа.
 *
 * Пока так, подсказки и итоги молчат — персонажи говорят по одному. Правило то же,
 * что у вопросов персонажей (см. `awaitsAnswer`), и причина та же: человек записал
 * что-то, не ответив, — предложение остаётся с живыми кнопками, но слово уже
 * не держит, ждать ответа вечно незачем.
 *
 * @param lastEntryAt когда сделана последняя запись; `null` — записей нет
 */
fun awaitsOffer(offers: List<PeerOfferEntity>, lastEntryAt: Long?): Boolean =
    offers.any { it.choice == null && it.createdAt >= (lastEntryAt ?: Long.MIN_VALUE) }
