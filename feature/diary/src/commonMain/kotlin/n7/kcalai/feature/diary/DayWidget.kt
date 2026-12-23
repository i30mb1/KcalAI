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
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.model.Mascot
import n7.kcalai.model.NutrimentTotals
import n7.kcalai.model.owner
import n7.kcalai.model.serialize
import n7.kcalai.personal.FoodHistory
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

    /** Виджет здесь живой, со всеми тремя; иначе на нём одно Яйцо. */
    val trio: Boolean

    /** Виджет уже стоит на рабочем столе. */
    fun placed(): Boolean

    /** Попросить систему поставить виджет: она спросит человека своим окном. */
    fun pin()
}

/** Привычная еда на виджете. [refKey] — по нему дневник находит продукт, когда на него тапнули. */
data class WidgetFood(val refKey: String, val name: String, val grams: Int)

/**
 * Один из троих на виджете. Он же сосуд: налит на столько, сколько его макроса съедено.
 *
 * @param level доля цели, 0…1; `null` — цели нет, и мерить нечего
 * @param line что скажет, когда дойдёт очередь: говорит на виджете кто-то один
 * @param food привычное из этого приёма, где главное — его макрос
 */
data class WidgetMascot(val mascot: Mascot, val level: Float? = null, val line: String = mascot.asks, val food: WidgetFood? = null)

/**
 * Что написано на виджете.
 *
 * @param headline крупное число — то же, что в шапке дневника; `null` — говорить не о чем: ни цели, ни записей
 * @param prompt строка, которая ведёт к вводу
 * @param trio все трое по порядку: Яйцо, Масло, Зёрнышко
 * @param speaker кто говорит, пока человек не тронул другого
 * @param asking сейчас время приёма, а он пустой: строка спрашивает о нём. Это и есть напоминание
 */
data class WidgetState(
    val headline: Headline? = null,
    val foods: List<WidgetFood> = emptyList(),
    val prompt: String = COMPOSER_PLACEHOLDER,
    val asking: Boolean = false,
    val trio: List<WidgetMascot> = Mascot.entries.map { WidgetMascot(it) },
    val speaker: Mascot = Mascot.EGG,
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
        val target = diary.goalFor(today)
        val goal = target?.kcal?.takeIf { it > 0 }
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

        val offers = personal.habits(context, OFFERS)
        val trio = Mascot.entries.map { mascot ->
            val level = target?.let { level(mascot, day.totals, it) }
            val food = offers.firstOrNull { it.nutriments.owner() == mascot }.takeUnless { level == 1f }
            val line = when {
                level == 1f -> mascot.full
                food != null -> mascot.offers
                else -> mascot.asks
            }
            WidgetMascot(mascot, level, line, food?.toWidget())
        }
        val fed = trio.all { it.level == 1f }

        return WidgetState(
            headline = if (goal == null && day.entries.isEmpty()) null else headline(day.totals.kcal, goal, past = false),
            foods = personal.habits(context, FOODS).map { it.toWidget() },
            prompt = if (asking) "Что ${mealNameTarget(meal)}?" else COMPOSER_PLACEHOLDER,
            asking = asking,
            trio = if (fed) trio.map { it.copy(line = "Все сыты!") } else trio,
            speaker = speaker(trio),
        )
    }

    private fun FoodHistory.Item.toWidget() = WidgetFood(ref.serialize(), feedName, medianGrams)

    /** Говорит самый голодный, но сначала те, кому есть что предложить: просьба с едой полезнее просьбы без неё. */
    private fun speaker(trio: List<WidgetMascot>): Mascot {
        val hungry = trio.filter { it.level != 1f }.sortedBy { it.level ?: 0f }
        return (hungry.firstOrNull { it.food != null } ?: hungry.firstOrNull())?.mascot ?: Mascot.GRAIN
    }

    private fun level(mascot: Mascot, eaten: NutrimentTotals, goal: DailyGoalEntity): Float? {
        val (centigrams, grams) = when (mascot) {
            Mascot.EGG -> eaten.protCg to goal.prot
            Mascot.BUTTER -> eaten.fatCg to goal.fat
            Mascot.GRAIN -> eaten.carbCg to goal.carb
        }
        return if (grams > 0) (centigrams / 100f / grams).coerceIn(0f, 1f) else null
    }

    /** Когда содержимое сменится само, без записей. */
    fun nextChange(): Instant = nextWidgetChange(clock.now(), zone())

    private companion object {
        /** Больше двух названий с граммами в ряд не влезает. */
        const val FOODS = 2

        /** Из скольких привычных каждый из троих выбирает своё. */
        const val OFFERS = 12
    }
}

/** Привычного у него на этот приём нет — просит, что любит. */
private val Mascot.asks: String
    get() = when (this) {
        Mascot.EGG -> "Мне бы творога"
        Mascot.BUTTER -> "Орешков бы…"
        Mascot.GRAIN -> "Гречку! Погнали!"
    }

/** Под репликой — кнопка с едой, о ней и речь. */
private val Mascot.offers: String
    get() = when (this) {
        Mascot.EGG -> "Предлагаю вот это"
        Mascot.BUTTER -> "Мне бы вот это…"
        Mascot.GRAIN -> "О, давай вот это!"
    }

private val Mascot.full: String
    get() = when (this) {
        Mascot.EGG -> "Белок в норме"
        Mascot.BUTTER -> "Ох, хорошо мне"
        Mascot.GRAIN -> "Топливо есть!"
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
