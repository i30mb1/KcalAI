package n7.kcalai.model

import kotlin.math.roundToInt

/*
 * Граммы словами — одни на приложение и страницу дневника в браузере:
 * «4,6» в шапке телефона и во вкладке обязаны совпадать.
 */

/** Сотые грамма -> «4,6». Целые значения показываются без хвоста. */
fun formatCentigrams(cg: Int): String {
    val whole = cg / 100
    val tenths = (cg % 100) / 10
    return if (tenths == 0) whole.toString() else "$whole,$tenths"
}

/** Набранные граммы -> сотые: «6,5» и «6.5» одинаково; пустое, отрицательное и не число — `null`. */
fun parseCentigrams(text: String): Int? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }?.let { (it * 100).roundToInt() }

/** Сотые грамма без потери, без хвостовых нулей — в поле правки: 1825 -> «18,25», 4800 -> «48», 450 -> «4,5». */
fun exactCentigrams(cg: Int): String {
    val whole = cg / CENTIGRAMS_PER_GRAM
    val rest = cg % CENTIGRAMS_PER_GRAM
    return if (rest == 0) "$whole" else "$whole,${rest.toString().padStart(2, '0').trimEnd('0')}"
}

/** «200 г» / «1,2 кг» — вес записи. */
fun formatGrams(grams: Int): String =
    if (grams >= 1000) "${formatCentigrams(grams / 10)} кг" else "$grams г"

/** Вес на чипсе, который запишется тапом: «· 200 г», а подставленный приложением — «· ~330 г». */
fun chipGrams(grams: Int, guessed: Boolean): String = "· ${if (guessed) "~" else ""}${formatGrams(grams)}"

/**
 * Вес, дописанный в строке к названию продукта: «Рыба 150 г» → 150. Ищется только в дописанном хвосте —
 * «Кола 0,5» в названии не 5 грамм. Не дописан — `null`.
 */
fun gramsTypedAfter(name: String, line: String): Int? =
    TRAILING_GRAMS.find(line.removePrefix(name).trim())?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

/** В строке ровно название продукта, без веса: «рыба » — это «Рыба». */
fun lineIsName(name: String, line: String): Boolean = name.equals(line.trim(), ignoreCase = true)

private val TRAILING_GRAMS = Regex("""(\d{1,4})\s*(?:г|гр|грамм\w*|мл)?$""", RegexOption.IGNORE_CASE)

/**
 * Клетчатка целыми граммами — как числа плиток.
 *
 * Если у части продуктов клетчатка неизвестна, известное — нижняя граница: «≥8».
 * Неизвестна у всех — показывать нечего, и `null`: «0» было бы неправдой.
 */
fun formatFiber(fiber: FiberTotal): String? {
    val grams = fiber.cg / CENTIGRAMS_PER_GRAM
    return when {
        fiber.complete -> "$grams"
        fiber.cg > 0 -> "≥$grams"
        else -> null
    }
}

/**
 * Клетчатка порции в её карточке — с десятыми, как макросы рядом. Неизвестная — прочерком, а не пропуском:
 * плитка стоит у каждого продукта, и видно, чего о нём не знаем.
 */
fun portionFiber(fiber: FiberTotal): String = when {
    fiber.complete -> formatCentigrams(fiber.cg)
    fiber.cg > 0 -> "≥${formatCentigrams(fiber.cg)}"
    else -> "–"
}

/** Граммы в модели хранятся сотыми. */
const val CENTIGRAMS_PER_GRAM = 100

/**
 * Реплика Зёрнышка по тапу на клетчатку в шапке: что это за число и сколько её за день.
 * Неизвестная клетчатка — не ноль: тогда он честно говорит, что посчитать не из чего.
 */
fun fiberSpeech(fiber: FiberTotal, goalGrams: Int, past: Boolean = false): String {
    val shown = formatFiber(fiber)
        ?: return if (past) {
            "Это клетчатка! У записей того дня её не указано — посчитать не из чего."
        } else {
            "Это клетчатка! У сегодняшних записей её не указано — посчитать пока не из чего."
        }
    return "Это клетчатка! ${if (past) "В тот день" else "Сегодня"} $shown из $goalGrams г. Её добавят овощи, крупы и отруби."
}
