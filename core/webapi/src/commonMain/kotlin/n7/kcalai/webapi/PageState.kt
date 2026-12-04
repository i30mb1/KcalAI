package n7.kcalai.webapi

import n7.kcalai.model.DAYS_IN_WEEK
import n7.kcalai.model.MascotLine
import n7.kcalai.model.Mascot
import kotlinx.datetime.LocalDate
import n7.kcalai.model.MealType
import n7.kcalai.model.firstUnloggedMeal

/**
 * Что видно на странице дневника в браузере.
 *
 * Логика страницы — здесь, в общем коде, под тестами; страница на Compose только рисует.
 */
sealed interface PageState {

    /** Стучимся в телефон. */
    data object Connecting : PageState

    /** Ждём, пока на телефоне нажмут «Пустить». */
    data class Pairing(val code: String) : PageState

    data object Denied : PageState

    data object Busy : PageState

    /** Телефон не отвечает: дневник на нём закрыт, экран погас или сеть другая. */
    data object Lost : PageState

    /** Браузер вышел сам: телефон его забыл, и страница больше не стучится. */
    data object Left : PageState

    /** Телефон отпустил страницу — у неё давно никого. Стучится снова, когда человек вернётся. */
    data object Asleep : PageState

    /**
     * @param suggestions последний ответ поиска — к какому запросу он, проверяет [suggestionsFor]
     * @param offline связь с телефоном пропала: дневник остаётся как был, но неживой — см. [offlineLine]
     * @param asleep пропала не сама — телефон отпустил страницу, у которой давно никого
     */
    data class Diary(
        val day: WebDay,
        val suggestions: ToPage.Suggestions? = null,
        val offline: Boolean = false,
        val asleep: Boolean = false,
    ) : PageState {

        /** Подсказки к тому, что сейчас в строке; ответ на старый запрос сюда не годится. */
        fun suggestionsFor(input: String): List<WebSuggestion> =
            suggestions?.takeIf { it.query == input.trim() }?.items.orEmpty()

        /** Поиск по этой строке ответил и не нашёл ничего. */
        fun nothingFor(input: String): Boolean =
            input.isNotBlank() && suggestions?.query == input.trim() && suggestions.items.isEmpty()
    }
}

/** Состояние после слова телефона. */
fun PageState.after(message: ToPage): PageState = when (message) {
    is ToPage.Pairing -> PageState.Pairing(message.code)
    ToPage.Denied -> PageState.Denied
    ToPage.Busy -> PageState.Busy
    // Отказ и очередь — ответы: сон их не стирает.
    ToPage.Asleep -> when (this) {
        is PageState.Diary -> copy(offline = true, asleep = true)
        PageState.Denied, PageState.Busy, PageState.Left -> this
        else -> PageState.Asleep
    }
    is ToPage.Day -> PageState.Diary(message.day, (this as? PageState.Diary)?.suggestions, offline = false)
    is ToPage.Suggestions -> (this as? PageState.Diary)?.copy(suggestions = message) ?: this
}

/**
 * Связь с телефоном пропала. Открытый дневник не стирается — он остаётся как был,
 * только неживой, и вернётся живым на первое же слово телефона. Отказ, очередь
 * и выход — ответы, а не обрыв: они остаются на экране.
 */
fun PageState.lost(): PageState = when (this) {
    is PageState.Diary -> copy(offline = true)
    PageState.Denied, PageState.Busy, PageState.Left -> this
    else -> PageState.Lost
}

/**
 * Человек вернулся к отпущенной странице — стучимся снова. Дневник остаётся неживым,
 * пока не ответит телефон: может, он уже и сам заснул.
 */
fun PageState.awake(): PageState = when (this) {
    is PageState.Diary -> copy(asleep = false)
    PageState.Asleep -> PageState.Connecting
    else -> this
}

/** Что сказать поверх неживого дневника: связь пропала — утешает Масло и говорит, что сделать. */
fun PageState.Diary.offlineLine(): MascotLine = if (asleep) ASLEEP_LINE else LOST_LINE

private val LOST_LINE = MascotLine(Mascot.BUTTER, "Телефон не отвечает. Открой на нём дневник — подключусь сам.")

private val ASLEEP_LINE = MascotLine(Mascot.BUTTER, "Тебя давно не было — я отпустил телефон спать. Тронь мышку или экран — и я снова тут.")

/**
 * Что сказать человеку. Пускает Яйцо — оно и спрашивает на телефоне; пропавшую
 * связь объясняет Масло: оно утешает, когда что-то не так.
 */
fun PageState.line(): MascotLine? = when (this) {
    PageState.Connecting -> MascotLine(Mascot.EGG, "Стучусь в телефон… Дневник на нём должен быть открыт.")
    is PageState.Pairing -> MascotLine(Mascot.EGG, "Код $code — такой же сейчас на телефоне. Нажми там «Пустить».")
    PageState.Denied -> MascotLine(Mascot.EGG, "На телефоне сказали «нет». Попросить ещё раз?")
    PageState.Busy -> MascotLine(Mascot.EGG, "В дневник просятся слишком многие. Ответь им на телефоне — и попробуем снова.")
    PageState.Lost -> LOST_LINE
    PageState.Asleep -> ASLEEP_LINE
    PageState.Left -> MascotLine(Mascot.EGG, "Вышли. Чтобы вернуться, обнови страницу — и пусти браузер на телефоне снова.")
    is PageState.Diary -> if (day.entries.isEmpty()) MascotLine(Mascot.EGG, "Пока пусто. Напиши, что было, — найду.") else null
}

/** Соседи со своими страницами — их показывает Зёрнышко: рядом кто-то свой, и это его забота. */
fun PageState.Diary.peersLine(): MascotLine? {
    val names = day.peers.map { it.name }
    return when (names.size) {
        0 -> null
        1 -> MascotLine(Mascot.GRAIN, "Рядом ${names.single()} — дневник по ссылке.")
        else -> MascotLine(Mascot.GRAIN, "Рядом свои: ${names.joinToString(", ")}. Дневник каждого — по ссылке.")
    }
}

/**
 * Кто подпрыгивает: хозяева макросов записей, которых не было в [since].
 * Первый показ ([since] — `null`) — не новость, подпрыгивать не за что.
 */
fun WebDay.arrivals(since: WebDay?): List<Mascot> {
    if (since == null) return emptyList()
    val known = since.entries.map { it.id }.toSet()
    return entries.filter { it.id !in known }.map { it.owner }.distinct()
}

/** Неделя дня — с понедельника по воскресенье, эпохальные сутки. */
fun weekOf(day: Long): LongRange {
    val monday = day - LocalDate.fromEpochDays(day).dayOfWeek.ordinal
    return monday..monday + DAYS_IN_WEEK - 1
}


/** Приём, в который пишется прошлый день, пока человек не выбрал другой: первый незаписанный. */
fun WebDay.defaultMeal(): MealType = firstUnloggedMeal(entries.map { it.meal })

/** Пузырёк ленты. [meal] — приём прошлого дня; `null` — сегодняшний, его не называют. */
data class WebBubble(val meal: MealType?, val entries: List<WebEntry>)

/**
 * Пузырьки дня — по тому же правилу, что в приложении: сегодня записанное подряд (пауза не дольше четверти
 * часа и без реплики персонажа между записями), в прошлом дне — по приёмам в порядке дня.
 */
fun WebDay.bubbles(): List<WebBubble> {
    if (date != today) {
        return MEAL_ORDER.mapNotNull { meal -> entries.filter { it.meal == meal }.takeIf { it.isNotEmpty() }?.let { WebBubble(meal, it) } }
    }
    val groups = mutableListOf<MutableList<WebEntry>>()
    for (entry in entries.sortedWith(compareBy({ it.minute }, { it.id }))) {
        val last = groups.lastOrNull()?.takeIf { group ->
            val before = group.last().minute
            entry.minute - before <= BUBBLE_PAUSE_MINUTES && said.none { it.minute > before && it.minute <= entry.minute }
        }
        if (last != null) last += entry else groups += mutableListOf(entry)
    }
    return groups.map { WebBubble(null, it) }
}

/** Минуты от полуночи из «ЧЧ:ММ» записи. */
val WebEntry.minute: Int
    get() = time.split(':').takeIf { it.size == 2 }?.let { (hour, minute) -> (hour.toIntOrNull() ?: 0) * 60 + (minute.toIntOrNull() ?: 0) } ?: 0

private const val BUBBLE_PAUSE_MINUTES = 15

private val MEAL_ORDER = listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.SNACK, MealType.DINNER)
