package n7.kcalai.personal

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.nutriments
import n7.kcalai.database.totals
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.FoodRef
import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import n7.kcalai.model.feedName
import n7.kcalai.model.parseFoodRef
import n7.kcalai.model.serialize

/**
 * Личная история питания, свёрнутая в счётчики.
 *
 * Весь смысл персонализации держится на одном наблюдении: распределение еды
 * у конкретного человека узкое до неприличия — несколько десятков продуктов
 * покрывают почти все записи. Поэтому счётчики по паре сотен строк дают больше,
 * чем любая модель, обученная на чужих данных.
 *
 * Пересчитывается из `diary_entry` целиком, без агрегатных таблиц: удаление записи
 * обязано немедленно убирать её вклад, а складывать сотни строк дешевле, чем
 * поддерживать инкрементальные счётчики в согласованном состоянии.
 */
class FoodHistory private constructor(
    /** Ключ — [n7.kcalai.model.serialize] от ссылки на продукт. */
    val items: Map<String, Item>,
    /** «Что человек ест после чего» внутри одного дня. Ключи — те же refKey. */
    val transitions: Map<String, Map<String, Int>>,
    /** Часы, в которые начинался каждый приём пищи. Сырьё для детектора пропусков. */
    val mealFirstHours: Map<MealType, List<Int>>,
    /**
     * Калории каждого приёма пищи по дням: один элемент — один день, в который
     * этот приём был. Сырьё для раскладки типичного дня.
     *
     * Складывается здесь, а не считается заново поверх `diary_entry`: история
     * уже прочитана и уже разложена по дням, и второй проход по тем же строкам
     * ради тех же сумм означал бы два места, которые могут разойтись.
     */
    val mealKcal: Map<MealType, List<Int>>,
    /**
     * Что записано сегодня, разложенное по приёмам пищи. Ключи — те же refKey.
     *
     * Живёт здесь, а не считается заново поверх `diary_entry`: история уже прочитана
     * и уже разложена по дням, а два места, считающие «съеденное сегодня», разойдутся.
     */
    val todayByMeal: Map<MealType, Set<String>>,
    val totalEntries: Int,
    private val today: Long,
) {

    /** Всё съеденное сегодня, без различия приёмов пищи. */
    val eatenToday: Set<String> = todayByMeal.values.flatMapTo(HashSet()) { it }

    /**
     * Один продукт и всё, что о нём известно из истории.
     *
     * Не `data class` намеренно: массивы счётчиков сломали бы сгенерированные
     * `equals`/`hashCode`, а сравнивать эти объекты незачем.
     */
    class Item(
        val ref: FoodRef,
        val displayName: String,
        val nutriments: Nutriments,
        val count: Int,
        val lastDay: Long,
        /** Медиана подтверждённых весов. Устойчива к разовым «съел полкило». */
        val medianGrams: Int,
        /** Индекс — [MealType.ordinal]. */
        val mealCounts: IntArray,
        val hourCounts: IntArray,
        /** Своё короткое имя продукта, если человек его дал. */
        val shortName: String? = null,
    ) {
        /** Как звать в ленте и на виджете — коротко. */
        val feedName: String get() = feedName(displayName, shortName, ref.serialize())

        fun toCandidate(): FoodCandidate = FoodCandidate(
            ref = ref,
            displayName = displayName,
            nutriments = nutriments,
            servingG = medianGrams,
        )
    }

    val maxCount: Int = items.values.maxOfOrNull { it.count } ?: 0

    fun item(refKey: String): Item? = items[refKey]

    /** Ел ли человек это сегодня вообще. */
    fun eatenToday(refKey: String): Boolean = refKey in eatenToday

    /** Ел ли человек это именно в этом приёме пищи сегодня. */
    fun eatenToday(refKey: String, meal: MealType): Boolean =
        refKey in todayByMeal[meal].orEmpty()

    /** Насколько давно продукт ел человек. Свежесть затухает с характерным временем недели. */
    fun daysSinceLast(item: Item): Long = (today - item.lastDay).coerceAtLeast(0)

    /** Доля употреблений продукта, пришедшаяся на этот приём пищи. */
    fun mealShare(item: Item, meal: MealType): Double =
        if (item.count == 0) 0.0 else item.mealCounts[meal.ordinal].toDouble() / item.count

    /**
     * Насколько продукт «подходит» этому часу.
     *
     * Учитывается не только сам час, но и соседние: человек завтракает в 8:00
     * и в 9:00 одним и тем же, и считать это разными привычками бессмысленно.
     */
    fun hourAffinity(item: Item, hour: Int): Double {
        if (item.count == 0) return 0.0
        var near = 0
        for (shift in -1..1) {
            near += item.hourCounts[(hour + shift + HOURS) % HOURS]
        }
        return near.toDouble() / item.count
    }

    /** Вероятность продукта сразу после [prevKey], со сглаживанием Лапласа. */
    fun transitionProbability(prevKey: String?, refKey: String): Double {
        val row = transitions[prevKey ?: return 0.0] ?: return 0.0
        val total = row.values.sum()
        if (total == 0) return 0.0
        return (row[refKey] ?: 0).toDouble() / (total + LAPLACE)
    }

    companion object {

        /** Псевдо-источник перехода: «чем человек обычно начинает этот приём пищи». */
        fun mealStartKey(meal: MealType): String = "^${meal.name}"

        private const val HOURS = 24
        private const val LAPLACE = 1

        /**
         * @param entries история, отсортированная по `dateEpochDay, createdAt` —
         *        именно в этом порядке её отдаёт `DiaryDao.since`
         * @param zone зона, в которой считается час записи: `createdAt` хранится
         *        в UTC-миллисекундах, а привычки у человека в местном времени
         */
        fun from(entries: List<DiaryEntryEntity>, today: Long, zone: TimeZone): FoodHistory {
            val accumulators = LinkedHashMap<String, Accumulator>()
            val transitions = HashMap<String, MutableMap<String, Int>>()
            val mealFirstHours = HashMap<MealType, MutableList<Int>>()
            val mealKcal = HashMap<MealType, MutableList<Int>>()
            val todayByMeal = HashMap<MealType, MutableSet<String>>()

            var prevKey: String? = null
            var prevDay = Long.MIN_VALUE
            val mealsSeenToday = HashSet<MealType>()
            val kcalToday = HashMap<MealType, Int>()

            /** Дневные суммы по приёмам уходят в копилку, когда день закончился. */
            fun flushDay() {
                kcalToday.forEach { (meal, kcal) ->
                    mealKcal.getOrPut(meal) { mutableListOf() } += kcal
                }
                kcalToday.clear()
            }

            for (entry in entries) {
                if (entry.dateEpochDay != prevDay) {
                    flushDay()
                    prevKey = null
                    prevDay = entry.dateEpochDay
                    mealsSeenToday.clear()
                }

                val hour = Instant.fromEpochMilliseconds(entry.createdAt).toLocalDateTime(zone).hour

                // Калории приёма считаются до разбора ссылки: съеденное остаётся
                // съеденным, даже если продукт больше не найти в справочнике.
                kcalToday.addTo(entry.meal, entry.totals().kcal)

                // Записи без разбираемой ссылки в моделях не участвуют: повторить
                // такую позицию всё равно нельзя, а счётчики она бы засоряла.
                val ref = parseFoodRef(entry.foodRef)
                if (ref == null) {
                    prevKey = null
                    continue
                }
                val key = ref.serialize()

                accumulators.getOrPut(key) { Accumulator(ref, entry) }.add(entry, hour)

                if (entry.dateEpochDay == today) {
                    todayByMeal.getOrPut(entry.meal) { HashSet() } += key
                }

                if (mealsSeenToday.add(entry.meal)) {
                    mealFirstHours.getOrPut(entry.meal) { mutableListOf() } += hour
                    transitions.getOrPut(mealStartKey(entry.meal)) { HashMap() }
                        .addTo(key, 1)
                }
                prevKey?.let { previous ->
                    transitions.getOrPut(previous) { HashMap() }.addTo(key, 1)
                }
                prevKey = key
            }
            flushDay()

            return FoodHistory(
                items = accumulators.mapValues { (_, accumulator) -> accumulator.build() },
                transitions = transitions,
                mealFirstHours = mealFirstHours,
                mealKcal = mealKcal,
                todayByMeal = todayByMeal,
                totalEntries = entries.size,
                today = today,
            )
        }
    }
}

/** Копилка счётчиков одного продукта. Существует только на время сборки истории. */
private class Accumulator(private val ref: FoodRef, first: DiaryEntryEntity) {

    private val mealCounts = IntArray(MealType.entries.size)
    private val hourCounts = IntArray(24)
    private val grams = mutableListOf<Int>()
    private var count = 0
    private var lastDay = Long.MIN_VALUE

    /** Имя и КБЖУ берутся из последней записи: человек мог поправить продукт. */
    private var displayName = first.displayName
    private var nutriments = first.nutriments()
    private var shortName = first.shortName

    fun add(entry: DiaryEntryEntity, hour: Int) {
        count++
        mealCounts[entry.meal.ordinal]++
        hourCounts[hour]++
        grams += entry.grams
        if (entry.dateEpochDay >= lastDay) {
            lastDay = entry.dateEpochDay
            displayName = entry.displayName
            nutriments = entry.nutriments()
            shortName = entry.shortName
        }
    }

    fun build(): FoodHistory.Item = FoodHistory.Item(
        ref = ref,
        displayName = displayName,
        nutriments = nutriments,
        count = count,
        lastDay = lastDay,
        medianGrams = grams.median(),
        mealCounts = mealCounts,
        hourCounts = hourCounts,
        shortName = shortName,
    )
}

/** Медиана: при чётном числе наблюдений берётся нижнее из двух средних. */
internal fun List<Int>.median(): Int {
    if (isEmpty()) return 0
    val sorted = sorted()
    return sorted[(sorted.size - 1) / 2]
}

/** `Map.merge` из JDK для общего кода. */
private fun <K> MutableMap<K, Int>.addTo(key: K, delta: Int) {
    this[key] = (this[key] ?: 0) + delta
}
