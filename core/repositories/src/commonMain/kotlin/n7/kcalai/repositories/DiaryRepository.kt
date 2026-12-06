package n7.kcalai.repositories

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import n7.kcalai.database.ContributionDao
import n7.kcalai.database.ContributionEntity
import n7.kcalai.database.queue
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.database.DiaryDao
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.GoalDao
import n7.kcalai.database.UserFoodDao
import n7.kcalai.database.totals
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.FoodRef
import n7.kcalai.model.Nutriments
import n7.kcalai.model.parseFoodRef
import n7.kcalai.model.MealType
import n7.kcalai.model.NutrimentTotals
import n7.kcalai.model.plus
import n7.kcalai.model.serialize

/** Записи дня вместе с посчитанными итогами. */
data class DayTotals(
    val entries: List<DiaryEntryEntity>,
    val totals: NutrimentTotals,
)

/**
 * Калории одного дня — точка графика за неделю.
 *
 * Только калории: график отвечает на вопрос «как я шёл всю неделю», и макросы
 * на нём превратились бы во второй масштаб на одной оси, то есть в выдуманную
 * связь между величинами разного порядка.
 */
data class DaySummary(
    val dateEpochDay: Long,
    val kcal: Int,
    /**
     * Цель, действовавшая именно в этот день, — `null`, если её тогда не было.
     *
     * Своя у каждого дня, а не одна общая на график: цель версионируется датой,
     * и рисовать сегодняшние 2100 поверх недели, когда полнедели было 1800,
     * значило бы задним числом переписать историю на глазах у человека.
     */
    val goalKcal: Int? = null,
)

class DiaryRepository(
    private val diaryDao: DiaryDao,
    private val goalDao: GoalDao,
    private val contributionDao: ContributionDao,
    private val userFoodDao: UserFoodDao,
) {

    /** Кладёт в дневник снимок КБЖУ, а не ссылку: обновление справочника не трогает историю. */
    suspend fun add(
        candidate: FoodCandidate,
        grams: Int,
        meal: MealType,
        date: Long,
        source: EntrySource,
        now: Long,
    ): Long {
        val entry = candidate.toEntity(grams, meal, date, source, now)
        // Своё имя, данное в ленте, важнее пришедшего с продуктом.
        return diaryDao.insert(entry.copy(shortName = entry.foodRef?.let { diaryDao.shortNameOf(it) } ?: candidate.shortName))
    }

    /**
     * Своё короткое имя продукта записи [entryId] — для ленты. Оно у продукта, а не у записи: переименовал
     * раз — и в прошлых днях, и в следующих записях оно же. Еда без ссылки на продукт переименовывается одна.
     * Пустое — снова как было: лента сокращает название сама.
     *
     * Имя товара со штрих-кодом уходит вкладом — сервер собирает короткие имена от людей; свой продукт с кодом
     * его ещё и запоминает.
     */
    suspend fun rename(entryId: Long, shortName: String, now: Long) {
        val entry = diaryDao.findById(entryId) ?: return
        val name = shortName.trim().take(SHORT_NAME_LIMIT).ifEmpty { null }
        val ref = entry.foodRef
        if (ref != null) diaryDao.renameFood(ref, name) else diaryDao.renameEntry(entryId, name)

        val gtin = when (val food = parseFoodRef(ref)) {
            is FoodRef.Barcode -> food.gtin
            is FoodRef.User -> userFoodDao.findById(food.id)?.let { own ->
                userFoodDao.update(own.copy(shortName = name))
                own.barcode
            }
            else -> null
        }
        // «Нет имени» серверу не нужно: стёртое — не вклад.
        if (gtin == null || name == null) return
        contributionDao.queue(
            ContributionEntity(
                gtin = gtin,
                name = entry.displayName,
                kcal100 = entry.kcal100,
                prot100 = entry.prot100,
                fat100 = entry.fat100,
                carb100 = entry.carb100,
                servingG = null,
                createdAt = now,
                fiber100 = entry.fiber100,
                shortName = name,
            )
        )
    }

    /**
     * Повторить приём [meal] предыдущего дня в день [date] — теми же снимками, что были записаны.
     *
     * @return id последней скопированной записи; `null` — повторять нечего
     */
    suspend fun repeatYesterday(meal: MealType, date: Long, now: Long): Long? =
        diaryDao.since(date - 1)
            .filter { it.dateEpochDay == date - 1 && it.meal == meal }
            .map { diaryDao.insert(it.copy(id = 0, dateEpochDay = date, createdAt = now)) }
            .lastOrNull()

    /**
     * То же, но еда пришла снимком и ссылки на продукт у неё нет.
     *
     * Так приходит предложение с телефона рядом: ссылка вида `user:7` — номер
     * строки в чужой базе, и у нас под тем же номером лежит другая еда. Записи
     * ссылка не нужна — она только для «повторить», и поле её nullable.
     */
    suspend fun addSnapshot(
        displayName: String,
        nutriments: Nutriments,
        grams: Int,
        meal: MealType,
        date: Long,
        source: EntrySource,
        now: Long,
        foodRef: String? = null,
    ): Long = diaryDao.insert(
        DiaryEntryEntity(
            shortName = foodRef?.let { diaryDao.shortNameOf(it) },
            dateEpochDay = date,
            meal = meal,
            displayName = displayName,
            grams = grams,
            kcal100 = nutriments.kcal100,
            prot100 = nutriments.prot100,
            fat100 = nutriments.fat100,
            carb100 = nutriments.carb100,
            source = source,
            foodRef = foodRef,
            createdAt = now,
            fiber100 = nutriments.fiber100,
        )
    )

    /** Запись как она легла в дневник — персонажам, чтобы отозваться на неё. */
    suspend fun entry(id: Long): DiaryEntryEntity? = diaryDao.findById(id)

    fun observeDay(date: Long): Flow<DayTotals> =
        diaryDao.observeDay(date).map { entries ->
            DayTotals(entries = entries, totals = entries.sumTotals())
        }

    /**
     * Записи дня разово — снимок для вопроса помощнику, а не подписка на изменения.
     *
     * Не `observeDay(date).first()`: `first` останавливает Room-поток исключением,
     * а на Kotlin/Native каждое исключение раскручивает стек через dyld — это видно
     * в профиле на главном потоке.
     */
    suspend fun day(date: Long): DayTotals {
        val entries = diaryDao.day(date)
        return DayTotals(entries = entries, totals = entries.sumTotals())
    }

    /**
     * Калории по дням за последние [days] суток, включая сегодня.
     *
     * Ряд всегда полной длины: день без записей это ноль, а не пропуск. «Я ничего
     * не записал в четверг» и «четверга не было» — разные утверждения, и решать,
     * какое из них показывать, должен слой данных, а не композиция.
     *
     * Суммирование идёт поэлементно через [totals], а не `SUM()` в SQL. Итог дня
     * в шапке экрана считается так же, с округлением на каждой записи; агрегат
     * в SQL округлял бы один раз в конце и расходился бы с шапкой на единицы
     * килокалорий — в одном экране, на глазах у человека.
     */
    fun observeWeek(todayEpochDay: Long, days: Int = 7): Flow<List<DaySummary>> {
        val from = todayEpochDay - (days - 1)
        return combine(diaryDao.observeSince(from), goalDao.observeAll()) { entries, goals ->
            val byDay = entries.groupBy { it.dateEpochDay }
            (from..todayEpochDay).map { day ->
                DaySummary(
                    dateEpochDay = day,
                    kcal = byDay[day]?.sumTotals()?.kcal ?: 0,
                    // Цели отсортированы по возрастанию, поэтому последняя из тех,
                    // что начались не позже этого дня, и есть действовавшая.
                    goalKcal = goals.lastOrNull { it.fromDateEpochDay <= day }
                        ?.kcal
                        ?.takeIf { it > 0 },
                )
            }
        }
    }

    suspend fun delete(id: Long) = diaryDao.delete(id)

    /**
     * Отмена удаления: запись возвращается снимком целиком — с прежним id,
     * приёмом пищи и временем. Добавленная заново встала бы в ленте по времени
     * возврата, и обед, удалённый по ошибке вечером, вернулся бы ужином.
     */
    suspend fun restore(entry: DiaryEntryEntity) {
        diaryDao.insert(entry)
    }

    /** Человек сказал, что это был обед, а не ужин. Правило по времени тут ни при чём. */
    suspend fun moveToMeal(id: Long, meal: MealType) = diaryDao.updateMeal(id, meal)

    /**
     * Человек поправил сам продукт: сверил с упаковкой название и цифры.
     *
     * Снимок записи меняется сразу. Если у продукта есть штрих-код, исправление
     * уходит в очередь вкладов — остальным с тем же кодом станет верно. Свой продукт
     * с кодом (заведён после промаха скана) лежит в записи ссылкой на `user_food`,
     * а не на код: код берётся из него, и правится он сам — следующая запись будет
     * уже поправленной. Своё без кода — блюдо: его состав правится не здесь. Без кода
     * отправить некуда, поэтому правка остаётся в дневнике. Нетронутое не
     * отправляется: вклад — подтверждение человека, а не повтор того, что было.
     * Пустое название продукт не стирает — остаётся прежнее.
     */
    suspend fun correctProduct(entry: DiaryEntryEntity, name: String, nutriments: Nutriments, now: Long) {
        val newName = name.trim().ifBlank { entry.displayName }
        val unchanged = entry.displayName == newName &&
            entry.kcal100 == nutriments.kcal100 &&
            entry.prot100 == nutriments.prot100 &&
            entry.fat100 == nutriments.fat100 &&
            entry.carb100 == nutriments.carb100 &&
            entry.fiber100 == nutriments.fiber100
        if (unchanged) return

        diaryDao.updateProduct(
            id = entry.id,
            name = newName,
            kcal = nutriments.kcal100,
            prot = nutriments.prot100,
            fat = nutriments.fat100,
            carb = nutriments.carb100,
            fiber = nutriments.fiber100,
        )

        val gtin = when (val ref = parseFoodRef(entry.foodRef)) {
            is FoodRef.Barcode -> ref.gtin
            is FoodRef.User -> correctOwnBarcoded(ref.id, newName, nutriments)
            else -> null
        } ?: return
        contributionDao.queue(
            ContributionEntity(
                gtin = gtin,
                name = newName,
                kcal100 = nutriments.kcal100,
                prot100 = nutriments.prot100,
                fat100 = nutriments.fat100,
                carb100 = nutriments.carb100,
                servingG = null,
                createdAt = now,
                fiber100 = nutriments.fiber100,
            )
        )
    }

    /** Свой продукт с кодом — поправленным; его код, а без кода `null` и продукт не трогается. */
    private suspend fun correctOwnBarcoded(id: Long, name: String, nutriments: Nutriments): String? {
        val own = userFoodDao.findById(id) ?: return null
        val gtin = own.barcode ?: return null
        userFoodDao.update(
            own.copy(
                name = name,
                kcal100 = nutriments.kcal100,
                prot100 = nutriments.prot100,
                fat100 = nutriments.fat100,
                carb100 = nutriments.carb100,
                fiber100 = nutriments.fiber100,
            )
        )
        return gtin
    }

    suspend fun goalFor(date: Long): DailyGoalEntity? = goalDao.goalFor(date)

    fun observeGoal(date: Long): Flow<DailyGoalEntity?> = goalDao.observeGoalFor(date)

    suspend fun setGoal(goal: DailyGoalEntity) = goalDao.upsert(goal)
}

/** Своё короткое имя — подпись в чипсе, а не описание: длиннее строки ленты ему незачем. */
private const val SHORT_NAME_LIMIT = 40

private fun FoodCandidate.toEntity(
    grams: Int,
    meal: MealType,
    date: Long,
    source: EntrySource,
    now: Long,
): DiaryEntryEntity = DiaryEntryEntity(
    id = 0,
    dateEpochDay = date,
    meal = meal,
    displayName = displayName,
    grams = grams,
    kcal100 = nutriments.kcal100,
    prot100 = nutriments.prot100,
    fat100 = nutriments.fat100,
    carb100 = nutriments.carb100,
    source = source,
    foodRef = ref.serialize(),
    createdAt = now,
    fiber100 = nutriments.fiber100,
)

private fun List<DiaryEntryEntity>.sumTotals(): NutrimentTotals =
    fold(NutrimentTotals.ZERO) { acc, entry -> acc + entry.totals() }
