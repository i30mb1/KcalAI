package n7.kcalai.assistant

import n7.kcalai.model.CENTIGRAMS_PER_GRAM
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.model.NutrimentTotals

/**
 * Вопрос про дневник -> ответ, где числа — от кода, а слова — от модели.
 *
 * Маленькая модель путает, какое число куда ставить: «осталось 600» вместо «съел 600».
 * Поэтому точный вопрос («сколько белка вчера?») считает код, и модель его не видит.
 * Остальное («можно мне ещё пиццу?») пишет модель, но предложение с числом,
 * которого ей не показывали ни инструменты, ни сам вопрос, из ответа уходит.
 *
 * Одно на обе платформы: адаптер модели даёт только [model].
 *
 * @param model ответ модели — каждое значение весь ответ на этот момент
 * @return каждое значение — весь ответ на этот момент; пока модель пишет — только
 *   дописанные предложения, чтобы недописанное число не мелькнуло и не исчезло
 */
fun DiaryTools.answer(question: String, model: suspend () -> Flow<String>): Flow<String> = flow {
    exactAnswer(question)?.let {
        emit(it)
        return@flow
    }

    val asked = numbersIn(question)
    var whole = ""
    var shownSoFar = ""
    model().collect { partial ->
        whole = partial
        val finished = guardNumbers(partial, shownNumbers() + asked, finished = false)
        if (finished.isNotEmpty() && finished != shownSoFar) {
            shownSoFar = finished
            emit(finished)
        }
    }
    val final = guardNumbers(whole, shownNumbers() + asked, finished = true)
    if (final != shownSoFar) emit(final)
}

/**
 * Точный вопрос -> ответ, посчитанный кодом; `null` — вопрос не точный, его решает модель.
 *
 * Точный — «сколько» с периодом (сегодня, вчера, позавчера, неделя) или «сколько осталось».
 * Без периода «сколько калорий в банане?» — вопрос про продукт, а не про дневник.
 */
suspend fun DiaryTools.exactAnswer(question: String): String? {
    val text = question.lowercase()
    if ("сколько" !in text || MEALS.any { it in text }) return null
    val metric = Metric.entries.firstOrNull { metric -> metric.stems.any { it in text } } ?: Metric.KCAL
    val period = Period.entries.firstOrNull { period -> period.words.any { it in text } }
    val now = today()

    if ("остал" in text) {
        if (period != null && period != Period.TODAY) return null
        val target = goal(now)?.let(metric::target) ?: return null
        val left = target - metric.of(day(now).sumTotals())
        return if (left >= 0) "До цели осталось ${metric.amount(left)}."
        else "Цель перебрана на ${metric.amount(-left)}."
    }

    period ?: return null
    val days = (0 until period.days).map { now - period.back - it }
    val entries = days.flatMap { day(it) }
    if (entries.isEmpty()) return "${period.label} записей нет."
    return "${period.label} — ${metric.amount(metric.of(entries.sumTotals()))}."
}

private enum class Metric(val stems: List<String>) {
    PROT(listOf("белк", "белок")),
    FAT(listOf("жир")),
    CARB(listOf("углевод")),
    KCAL(listOf("ккал", "калори"));

    fun of(totals: NutrimentTotals): Int = when (this) {
        KCAL -> totals.kcal
        PROT -> totals.protCg / CENTIGRAMS_PER_GRAM
        FAT -> totals.fatCg / CENTIGRAMS_PER_GRAM
        CARB -> totals.carbCg / CENTIGRAMS_PER_GRAM
    }

    fun target(goal: DailyGoalEntity): Int = when (this) {
        KCAL -> goal.kcal
        PROT -> goal.prot
        FAT -> goal.fat
        CARB -> goal.carb
    }

    fun amount(value: Int): String = when (this) {
        KCAL -> "$value ккал"
        PROT -> "$value г белка"
        FAT -> "$value г жиров"
        CARB -> "$value г углеводов"
    }
}

/** Порядок важен: «позавчера» проверяется раньше «вчера», в котором оно есть. */
private enum class Period(val words: List<String>, val label: String, val back: Int, val days: Int) {
    DAY_BEFORE(listOf("позавчера"), "Позавчера", back = 2, days = 1),
    YESTERDAY(listOf("вчера"), "Вчера", back = 1, days = 1),
    WEEK(listOf("недел", "7 дней", "семь дней"), "За неделю", back = 0, days = 7),
    TODAY(listOf("сегодня", "за день"), "Сегодня", back = 0, days = 1),
}

/** Вопрос про один приём — не про день: его итог код не считает. */
private val MEALS = listOf("завтрак", "обед", "ужин", "перекус")


/**
 * Ответ модели без предложений с числами не из [allowed].
 *
 * @param finished модель дописала; иначе недописанный хвост не показывается вовсе
 */
internal fun guardNumbers(text: String, allowed: Set<String>, finished: Boolean): String {
    val parts = SENTENCE_END.split(text.trim())
    val sentences = if (finished || SENTENCE_CLOSED.containsMatchIn(text)) parts else parts.dropLast(1)
    return sentences
        .filter { it.isNotBlank() && numbersIn(it).all(allowed::contains) }
        .joinToString(" ")
}

/** «1 480 ккал», «4,2 г» -> «1480», «4.2»: модель пишет числа как люди. */
internal fun numbersIn(text: String): Set<String> =
    NUMBER.findAll(GROUPED.replace(text, "$1$2")).map { it.value.replace(',', '.') }.toSet()

private val SENTENCE_END = Regex("""(?<=[.!?…])\s+""")
private val SENTENCE_CLOSED = Regex("""[.!?…]\s*$""")
private val GROUPED = Regex("""(\d)[  ](\d{3})(?!\d)""")
private val NUMBER = Regex("""\d+(?:[.,]\d+)?""")
