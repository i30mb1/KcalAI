package n7.kcalai.feature.diary

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import n7.kcalai.model.serialize
import n7.kcalai.personal.MEAL_WINDOWS
import n7.kcalai.personal.PersonalContext
import n7.kcalai.personal.PersonalRepository
import n7.kcalai.personal.mealForHour
import n7.kcalai.repositories.DiaryRepository

/**
 * Виджет на рабочем столе — шов к платформе: есть ли он вообще, стоит ли и поставить.
 * Когда предложить, решает мозг персонажей.
 */
interface HomeWidget {
    /** Телефон умеет ставить виджет по просьбе приложения. */
    val available: Boolean

    /** Виджет уже стоит на рабочем столе. */
    fun placed(): Boolean

    /** Попросить систему поставить виджет: она спросит человека своим окном. */
    fun pin()
}

/** Привычная еда на виджете. [refKey] — по нему дневник находит продукт, когда на него тапнули. */
data class WidgetFood(val refKey: String, val name: String, val grams: Int)

/**
 * Что написано на виджете.
 *
 * @param headline крупное число — то же, что в шапке дневника; `null` — говорить не о чем: ни цели, ни записей
 * @param prompt строка, которая ведёт к вводу
 * @param asking сейчас время приёма, а он пустой: строка спрашивает о нём. Это и есть напоминание
 */
data class WidgetState(
    val headline: Headline? = null,
    val foods: List<WidgetFood> = emptyList(),
    val prompt: String = COMPOSER_PLACEHOLDER,
    val asking: Boolean = false,
)

/**
 * Содержимое виджета — теми же правилами, что у дневника: число считает [headline], приём — [mealForHour],
 * привычное — история записей. Разойдись число виджета с шапкой, ему перестали бы верить.
 *
 * @param zone функцией: процесс живёт днями, и человек успевает перелететь
 */
class DayWidget(
    private val diary: DiaryRepository,
    private val personal: PersonalRepository,
    private val clock: Clock = Clock.System,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {

    suspend fun state(): WidgetState {
        val now = clock.now()
        val local = now.toLocalDateTime(zone())
        val today = local.date.toEpochDays()
        // Дневник мог измениться мимо экрана — из шторки, со страницы: счётчики считаются заново.
        personal.invalidate()

        val day = diary.day(today)
        val goal = diary.goalFor(today)?.kcal?.takeIf { it > 0 }
        val meal = mealForHour(local.hour, day.entries.lastOrNull(), now.toEpochMilliseconds())
        val context = PersonalContext(
            dateEpochDay = today,
            hourOfDay = local.hour,
            meal = meal,
            prevRefKey = day.entries.lastOrNull()?.foodRef,
        )
        val asking = MEAL_WINDOWS[meal]?.contains(local.hour) == true &&
            day.entries.none { it.meal == meal } &&
            personal.hasMeal(meal, today)

        return WidgetState(
            headline = if (goal == null && day.entries.isEmpty()) null else headline(day.totals.kcal, goal, past = false),
            foods = personal.habits(context, FOODS).map { WidgetFood(it.ref.serialize(), it.feedName, it.medianGrams) },
            prompt = if (asking) "Что ${mealNameTarget(meal)}?" else COMPOSER_PLACEHOLDER,
            asking = asking,
        )
    }

    /** Когда содержимое сменится само, без записей. */
    fun nextChange(): Instant = nextWidgetChange(clock.now(), zone())

    private companion object {
        /** Больше двух названий с граммами в ряд не влезает. */
        const val FOODS = 2
    }
}

/** Ближайшая граница после [now]: полночь — новый день, начало и конец приёма — другой вопрос и другая еда. */
internal fun nextWidgetChange(now: Instant, zone: TimeZone): Instant {
    val today = now.toLocalDateTime(zone).date
    val hours = MEAL_WINDOWS.values.flatMap { listOf(it.first, it.last + 1) }
    return hours.map { LocalDateTime(today, LocalTime(it, 0)).toInstant(zone) }.filter { it > now }.minOrNull()
        ?: LocalDateTime(today.plus(DatePeriod(days = 1)), LocalTime(0, 0)).toInstant(zone)
}

/** Куда привёл тап по виджету. Между процессами ездит строкой — [encoded]. */
sealed interface Entrance {
    /** Число: просто открыть дневник. */
    data object Diary : Entrance

    /** Строка: курсор в поле и клавиатура. */
    data object Input : Entrance

    data object Scan : Entrance

    /** Привычная еда: вписана в строку, записывает второй тап. */
    data class Food(val refKey: String) : Entrance
}

val Entrance.encoded: String
    get() = when (this) {
        Entrance.Diary -> "diary"
        Entrance.Input -> "input"
        Entrance.Scan -> "scan"
        is Entrance.Food -> FOOD_PREFIX + refKey
    }

fun parseEntrance(encoded: String?): Entrance? = when {
    encoded == null -> null
    encoded.startsWith(FOOD_PREFIX) -> Entrance.Food(encoded.removePrefix(FOOD_PREFIX))
    else -> listOf(Entrance.Diary, Entrance.Input, Entrance.Scan).firstOrNull { it.encoded == encoded }
}

private const val FOOD_PREFIX = "food:"
