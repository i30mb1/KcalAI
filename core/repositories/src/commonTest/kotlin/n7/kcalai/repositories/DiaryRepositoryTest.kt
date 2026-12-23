package n7.kcalai.repositories

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import n7.kcalai.database.ContributionDao
import n7.kcalai.database.ContributionEntity
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.database.DiaryDao
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.GoalDao
import n7.kcalai.database.UserFoodEntity
import n7.kcalai.database.nutriments
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.FoodRef
import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

/**
 * График недели и версионирование цели.
 *
 * Оба правила живут в репозитории, а не в SQL: ряд всегда полной длины, цель
 * у каждого дня своя. Room in-memory потребовал бы устройства, а проверяется
 * здесь не SQL, а сборка ряда поверх того, что SQL вернул.
 */
class DiaryRepositoryTest {

    private val diaryDao = FakeDiaryDao()
    private val goalDao = FakeGoalDao()
    private val contributions = FakeContributionDao()
    private val userFoods = FakeUserFoods()
    private val repository = DiaryRepository(diaryDao, goalDao, contributions, userFoods)

    private val oatmeal = FoodCandidate(
        ref = FoodRef.Generic(1),
        displayName = "Овсянка",
        nutriments = Nutriments(kcal100 = 100, prot100 = 300, fat100 = 200, carb100 = 1500),
        servingG = 250,
    )

    private suspend fun add(grams: Int, date: Long, meal: MealType = MealType.BREAKFAST, now: Long = 1) {
        repository.add(oatmeal, grams = grams, meal = meal, date = date, source = EntrySource.TEXT, now = now)
    }

    @Test
    fun `неделя всегда из семи дней пустой день — ноль — не пропуск`() = runBlocking {
        add(grams = 200, date = TODAY)
        add(grams = 100, date = TODAY - 3, meal = MealType.LUNCH)

        val week = repository.observeWeek(TODAY).first()

        assertEquals(7, week.size)
        assertEquals((TODAY - 6..TODAY).toList(), week.map { it.dateEpochDay })
        assertEquals(listOf(0, 0, 0, 100, 0, 0, 200), week.map { it.kcal })
    }

    @Test
    fun `цель у каждого дня та что действовала тогда`() = runBlocking {
        goalDao.upsert(DailyGoalEntity(fromDateEpochDay = TODAY - 10, kcal = 1800, prot = 100, fat = 60, carb = 200))
        goalDao.upsert(DailyGoalEntity(fromDateEpochDay = TODAY - 2, kcal = 2100, prot = 120, fat = 70, carb = 230))

        val week = repository.observeWeek(TODAY).first()

        // Смена цели позавчера не переписывает задним числом начало недели.
        assertEquals(listOf(1800, 1800, 1800, 1800, 2100, 2100, 2100), week.map { it.goalKcal })
    }

    @Test
    fun `до первой цели дни идут без цели`() = runBlocking {
        goalDao.upsert(DailyGoalEntity(fromDateEpochDay = TODAY, kcal = 2000, prot = 100, fat = 60, carb = 200))

        val week = repository.observeWeek(TODAY).first()

        assertNull(week[0].goalKcal)
        assertEquals(2000, week[6].goalKcal)
    }

    @Test
    fun `итог дня — сумма записей с округлением на каждой`() = runBlocking {
        // 100 ккал/100 г: 33 г дают 33, 66 г — 66; вместе 99, а не округлённые 100.
        add(grams = 33, date = TODAY, now = 1)
        add(grams = 66, date = TODAY, now = 2)

        val day = repository.observeDay(TODAY).first()

        assertEquals(2, day.entries.size)
        assertEquals(99, day.totals.kcal)
    }

    /**
     * Разовое чтение дня — для тех, кому нужен снимок, а не подписка: помощнику и
     * проверкам персонажей. Такой вызов не останавливает Room-поток исключением
     * `AbortFlowException`, которое на Kotlin/Native раскручивает стек через dyld.
     */
    @Test
    fun `день разово — те же записи и итоги что и потоком`() = runBlocking {
        add(grams = 33, date = TODAY, now = 1)
        add(grams = 66, date = TODAY, now = 2)
        add(grams = 100, date = TODAY - 1, meal = MealType.LUNCH)

        val once = repository.day(TODAY)
        val streamed = repository.observeDay(TODAY).first()

        assertEquals(streamed, once)
        assertEquals(listOf(33, 66), once.entries.map { it.grams })
    }

    @Test
    fun `в дневник ложится снимок КБЖУ — не ссылка`() = runBlocking {
        add(grams = 200, date = TODAY)

        val entry = repository.observeDay(TODAY).first().entries.single()

        assertEquals(100, entry.kcal100)
        assertEquals("generic:1", entry.foodRef)
        assertEquals(200, entry.grams)
    }

    /** Клетчатка ложится в снимок вместе с БЖУ, а неизвестная так и остаётся неизвестной. */
    @Test
    fun `клетчатка в снимке записи неизвестная — null`() = runBlocking {
        val bran = oatmeal.copy(nutriments = oatmeal.nutriments.copy(fiber100 = 1540))
        repository.add(bran, grams = 30, meal = MealType.BREAKFAST, date = TODAY, source = EntrySource.TEXT, now = 1)
        add(grams = 200, date = TODAY, now = 2)

        val entries = repository.observeDay(TODAY).first().entries

        assertEquals(listOf(1540, null), entries.map { it.fiber100 })
        assertEquals(1540, entries.first().nutriments().fiber100)
    }

    /**
     * Отмена удаления возвращает ту же запись, а не похожую: с прежним id,
     * приёмом пищи, весом и временем. Новая запись встала бы в ленте по времени
     * возврата — обед, удалённый по ошибке вечером, вернулся бы ужином.
     */
    @Test
    fun `удалённая запись возвращается той же самой`() = runBlocking {
        add(grams = 150, date = TODAY, meal = MealType.LUNCH, now = 1_000)
        val deleted = repository.observeDay(TODAY).first().entries.single()
        repository.delete(deleted.id)

        repository.restore(deleted)

        assertEquals(listOf(deleted), repository.observeDay(TODAY).first().entries)
    }

    /** Человек поправил КБЖУ продукта с кодом: снимок в дневнике и вклад в очереди. */
    @Test
    fun `исправленные КБЖУ продукта с кодом уходят в очередь вкладов`() = runBlocking {
        val barcoded = oatmeal.copy(ref = FoodRef.Barcode("4600699500001"))
        repository.add(barcoded, grams = 200, meal = MealType.BREAKFAST, date = TODAY, source = EntrySource.TEXT, now = 1)
        val entry = repository.observeDay(TODAY).first().entries.single()

        repository.correctProduct(entry, entry.displayName, Nutriments(kcal100 = 120, prot100 = 300, fat100 = 200, carb100 = 1400), now = 5)

        val saved = repository.observeDay(TODAY).first().entries.single()
        assertEquals(120, saved.kcal100)
        assertEquals(1400, saved.carb100)
        val sent = contributions.queued.single()
        assertEquals("4600699500001", sent.gtin)
        assertEquals("Овсянка", sent.name)
        assertEquals(120, sent.kcal100)
        assertEquals(1400, sent.carb100)
    }

    /** У продукта без кода отправить некуда: правка остаётся в дневнике. */
    @Test
    fun `исправление продукта без кода остаётся в дневнике`() = runBlocking {
        add(grams = 200, date = TODAY)
        val entry = repository.observeDay(TODAY).first().entries.single()

        repository.correctProduct(entry, entry.displayName, Nutriments(kcal100 = 120, prot100 = 300, fat100 = 200, carb100 = 1400), now = 5)

        assertEquals(120, repository.observeDay(TODAY).first().entries.single().kcal100)
        assertTrue(contributions.queued.isEmpty())
    }

    /** Клетчатка — такая же часть КБЖУ: правка только её тоже уходит вкладом. */
    @Test
    fun `клетчатка продукта с кодом уходит вкладом вместе с правкой`() = runBlocking {
        val barcoded = oatmeal.copy(ref = FoodRef.Barcode("4600699500001"))
        repository.add(barcoded, grams = 200, meal = MealType.BREAKFAST, date = TODAY, source = EntrySource.TEXT, now = 1)
        val entry = repository.observeDay(TODAY).first().entries.single()

        repository.correctProduct(
            entry,
            entry.displayName,
            Nutriments(kcal100 = 100, prot100 = 300, fat100 = 200, carb100 = 1500, fiber100 = 8000),
            now = 5,
        )

        assertEquals(8000, repository.observeDay(TODAY).first().entries.single().fiber100)
        assertEquals(8000, contributions.queued.single().fiber100)
    }

    /**
     * Продукт поправили дважды, пока первая правка ещё не ушла: на сервер уходит только
     * последняя — промежуточная не голос. Уже отправленное остаётся в журнале.
     */
    @Test
    fun `до отправки уходит только последняя правка продукта`() = runBlocking {
        val barcoded = oatmeal.copy(ref = FoodRef.Barcode("4600699500001"))
        repository.add(barcoded, grams = 200, meal = MealType.BREAKFAST, date = TODAY, source = EntrySource.TEXT, now = 1)
        repository.add(barcoded.copy(ref = FoodRef.Barcode("4607001234567")), grams = 100, meal = MealType.LUNCH, date = TODAY, source = EntrySource.TEXT, now = 2)
        val (first, other) = repository.observeDay(TODAY).first().entries
        repository.correctProduct(other, "Другое", other.nutriments(), now = 3)
        contributions.queued[0] = contributions.queued[0].copy(sentAt = 4)

        repository.correctProduct(other, "Другое снова", other.nutriments(), now = 5)
        repository.correctProduct(first, "Геркулес", first.nutriments(), now = 6)
        val corrected = repository.observeDay(TODAY).first().entries.first()
        repository.correctProduct(corrected, "Геркулес", corrected.nutriments().copy(kcal100 = 120), now = 7)

        assertEquals(
            listOf("Другое" to 4L, "Другое снова" to null, "Геркулес" to null),
            contributions.queued.map { it.name to it.sentAt },
        )
        assertEquals(120, contributions.queued.last().kcal100)
    }

    /** Нетронутые значения не подтверждаются от имени человека: вклад не уходит. */
    @Test
    fun `нетронутые КБЖУ не попадают в очередь`() = runBlocking {
        val barcoded = oatmeal.copy(ref = FoodRef.Barcode("4600699500001"))
        repository.add(barcoded, grams = 200, meal = MealType.BREAKFAST, date = TODAY, source = EntrySource.TEXT, now = 1)
        val entry = repository.observeDay(TODAY).first().entries.single()

        repository.correctProduct(entry, entry.displayName, Nutriments(kcal100 = 100, prot100 = 300, fat100 = 200, carb100 = 1500), now = 5)

        assertTrue(contributions.queued.isEmpty())
    }

    /** Название — тоже знание о продукте: переименованный уходит вкладом под новым именем. */
    @Test
    fun `переименованный продукт с кодом уходит вкладом под новым именем`() = runBlocking {
        val barcoded = oatmeal.copy(ref = FoodRef.Barcode("4600699500001"))
        repository.add(barcoded, grams = 200, meal = MealType.BREAKFAST, date = TODAY, source = EntrySource.TEXT, now = 1)
        val entry = repository.observeDay(TODAY).first().entries.single()

        repository.correctProduct(entry, "  Овсяные хлопья Геркулес ", entry.nutriments(), now = 5)

        assertEquals("Овсяные хлопья Геркулес", repository.observeDay(TODAY).first().entries.single().displayName)
        assertEquals("Овсяные хлопья Геркулес", contributions.queued.single().name)
    }

    /** Пустое название продукт не стирает: остаётся прежнее. */
    @Test
    fun `пустое название оставляет прежнее`() = runBlocking {
        add(grams = 200, date = TODAY)
        val entry = repository.observeDay(TODAY).first().entries.single()

        repository.correctProduct(entry, "  ", entry.nutriments().copy(kcal100 = 120), now = 5)

        val saved = repository.observeDay(TODAY).first().entries.single()
        assertEquals("Овсянка", saved.displayName)
        assertEquals(120, saved.kcal100)
    }

    /**
     * Свой продукт со штрих-кодом (заведён после промаха скана) лежит в дневнике ссылкой
     * на `user_food`, а не на код. Клетчатка, вписанная в него позже, уходит вкладом
     * под его кодом и остаётся в самом продукте — следующая запись будет уже с ней.
     */
    @Test
    fun `клетчатка своего продукта с кодом уходит вкладом и остаётся в продукте`() = runBlocking {
        val id = userFoods.insert(
            UserFoodEntity(barcode = "4607001234567", name = "Псиллиум", kcal100 = 200, prot100 = 200, fat100 = 50, carb100 = 8500, createdAt = 0),
        )
        val own = FoodCandidate(ref = FoodRef.User(id), displayName = "Псиллиум", nutriments = userFoods.findById(id)!!.nutriments(), servingG = null)
        repository.add(own, grams = 10, meal = MealType.BREAKFAST, date = TODAY, source = EntrySource.MANUAL, now = 1)
        val entry = repository.observeDay(TODAY).first().entries.single()

        repository.correctProduct(entry, entry.displayName, entry.nutriments().copy(fiber100 = 7000), now = 5)

        val sent = contributions.queued.single()
        assertEquals("4607001234567", sent.gtin)
        assertEquals(7000, sent.fiber100)
        assertEquals(7000, userFoods.findById(id)!!.fiber100)
    }

    /** Блюдо — тоже свой продукт, но без кода: отправлять некуда, и состав его здесь не правится. */
    @Test
    fun `правка своего продукта без кода не уходит вкладом`() = runBlocking {
        val dish = UserFoodEntity(barcode = null, name = "Сырники", kcal100 = 220, prot100 = 1500, fat100 = 900, carb100 = 2000, createdAt = 0)
        val id = userFoods.insert(dish)
        val own = FoodCandidate(ref = FoodRef.User(id), displayName = "Сырники", nutriments = userFoods.findById(id)!!.nutriments(), servingG = null)
        repository.add(own, grams = 150, meal = MealType.BREAKFAST, date = TODAY, source = EntrySource.TEXT, now = 1)
        val entry = repository.observeDay(TODAY).first().entries.single()

        repository.correctProduct(entry, entry.displayName, entry.nutriments().copy(kcal100 = 250), now = 5)

        assertTrue(contributions.queued.isEmpty())
        assertEquals(220, userFoods.findById(id)!!.kcal100)
    }

    /**
     * Своё короткое имя — у продукта, а не у записи: переименовал раз — и в прошлых днях, и в следующих
     * записях оно же. Пустое — снова как было: сокращённое из названия.
     */
    @Test
    fun `короткое имя — у всех записей продукта прошлых и следующих`() = runBlocking {
        val cashew = FoodCandidate(FoodRef.Barcode("4600000000000"), "Кешью жареный солёный Global Village 150 г", Nutriments(600, 1800, 4800, 2600), servingG = 30)
        repository.add(cashew, grams = 30, meal = MealType.SNACK, date = TODAY - 2, source = EntrySource.TEXT, now = 1)
        add(grams = 200, date = TODAY - 2)
        repository.add(cashew, grams = 20, meal = MealType.SNACK, date = TODAY, source = EntrySource.TEXT, now = 2)
        val today = repository.observeDay(TODAY).first().entries.single()

        repository.rename(today.id, "  Кешью к чаю ", now = 5)
        repository.add(cashew, grams = 25, meal = MealType.SNACK, date = TODAY, source = EntrySource.TEXT, now = 3)

        val all = diaryDao.since(TODAY - 2)
        assertEquals(listOf("Кешью к чаю", "Кешью к чаю", "Кешью к чаю"), all.filter { it.foodRef == "barcode:4600000000000" }.map { it.shortName })
        assertNull(all.single { it.displayName == "Овсянка" }.shortName, "другой продукт не трогается")

        repository.rename(today.id, " ", now = 6)

        assertTrue(diaryDao.since(TODAY - 2).all { it.shortName == null }, "пустое — снова сокращённое из названия")
    }

    /** Короткое имя, пришедшее с продуктом (своё при заведении или с сервера), ложится в запись; своё, данное в ленте, важнее. */
    @Test
    fun `короткое имя продукта — в записи а данное в ленте важнее`() = runBlocking {
        val milk = FoodCandidate(FoodRef.Barcode("4600699500001"), "Молоко Простоквашино ультрапастеризованное 3,2%", Nutriments(59, 290, 320, 470), servingG = 250, shortName = "Молоко Простоквашино")
        repository.add(milk, grams = 250, meal = MealType.BREAKFAST, date = TODAY, source = EntrySource.TEXT, now = 1)
        assertEquals("Молоко Простоквашино", diaryDao.since(TODAY).single().shortName)

        repository.rename(diaryDao.since(TODAY).single().id, "Молоко к кофе", now = 5)
        repository.add(milk, grams = 100, meal = MealType.BREAKFAST, date = TODAY, source = EntrySource.TEXT, now = 2)

        assertEquals(listOf("Молоко к кофе", "Молоко к кофе"), diaryDao.since(TODAY).map { it.shortName })
    }

    /**
     * Короткое имя товара со штрих-кодом уходит вкладом — сервер соберёт имена от людей. Своему продукту с кодом
     * оно ещё и запоминается. Стёртое — не вклад: «нет имени» серверу не нужно. Генерику отправлять некуда.
     */
    @Test
    fun `короткое имя товара с кодом уходит вкладом и свой продукт его запоминает`() = runBlocking {
        val cashew = FoodCandidate(FoodRef.Barcode("4600000000000"), "Кешью жареный солёный Global Village 150 г", Nutriments(600, 1800, 4800, 2600, 300), servingG = 30)
        val ownId = userFoods.insert(UserFoodEntity(barcode = "4607001234567", name = "Псиллиум", kcal100 = 200, prot100 = 200, fat100 = 50, carb100 = 8500, createdAt = 0))
        val own = FoodCandidate(FoodRef.User(ownId), "Псиллиум", Nutriments(200, 200, 50, 8500), servingG = null)
        val cashewId = repository.add(cashew, grams = 30, meal = MealType.SNACK, date = TODAY, source = EntrySource.TEXT, now = 1)
        val ownEntry = repository.add(own, grams = 10, meal = MealType.SNACK, date = TODAY, source = EntrySource.TEXT, now = 1)
        add(grams = 200, date = TODAY)

        repository.rename(cashewId, "Кешью к чаю", now = 5)
        repository.rename(ownEntry, "Псиллиум утром", now = 6)
        repository.rename(diaryDao.since(TODAY).single { it.displayName == "Овсянка" }.id, "Каша", now = 7)
        repository.rename(cashewId, " ", now = 8)

        assertEquals(
            listOf(Triple("4600000000000", "Кешью жареный солёный Global Village 150 г", "Кешью к чаю"), Triple("4607001234567", "Псиллиум", "Псиллиум утром")),
            contributions.queued.map { Triple(it.gtin, it.name, it.shortName) },
        )
        assertEquals(300, contributions.queued.first().fiber100, "вклад — с цифрами записи")
        assertEquals("Псиллиум утром", userFoods.findById(ownId)!!.shortName)
    }

    /** Еда без ссылки на продукт — снимок с соседнего телефона: переименовывается только эта запись. */
    @Test
    fun `запись без продукта переименовывается одна`() = runBlocking {
        val first = repository.addSnapshot("Пирог бабушкин с капустой и яйцом", Nutriments(250, 600, 1000, 3000), 150, MealType.LUNCH, TODAY, EntrySource.MANUAL, now = 1)
        repository.addSnapshot("Пирог бабушкин с капустой и яйцом", Nutriments(250, 600, 1000, 3000), 150, MealType.LUNCH, TODAY, EntrySource.MANUAL, now = 2)

        repository.rename(first, "Пирог", now = 5)

        assertEquals(listOf("Пирог", null), diaryDao.since(TODAY).map { it.shortName })
    }

    private fun UserFoodEntity.nutriments() =
        Nutriments(kcal100 = kcal100, prot100 = prot100, fat100 = fat100, carb100 = carb100, fiber100 = fiber100)

    private companion object {
        const val TODAY = 20_000L
    }
}

private class FakeContributionDao : ContributionDao {

    val queued = mutableListOf<ContributionEntity>()

    override suspend fun insert(contribution: ContributionEntity): Long {
        queued += contribution
        return queued.size.toLong()
    }

    override suspend fun dropPending(gtin: String) {
        queued.removeAll { it.gtin == gtin && it.sentAt == null }
    }

    override suspend fun pending(limit: Int): List<ContributionEntity> = queued.take(limit)

    override suspend fun pendingCount(): Int = queued.size

    override suspend fun markSent(ids: List<Long>, sentAt: Long) = Unit
}

internal class FakeDiaryDao : DiaryDao {

    private val entries = MutableStateFlow<List<DiaryEntryEntity>>(emptyList())
    private var nextId = 1L

    /** Как Room с автоключом: ноль — выдать новый id, иначе вставить с переданным. */
    override suspend fun insert(entry: DiaryEntryEntity): Long {
        val id = if (entry.id != 0L) entry.id else nextId++
        nextId = maxOf(nextId, id + 1)
        entries.value += entry.copy(id = id)
        return id
    }

    override fun observeDay(dateEpochDay: Long): Flow<List<DiaryEntryEntity>> =
        entries.map { all -> all.filter { it.dateEpochDay == dateEpochDay }.sortedWith(ORDER) }

    override suspend fun day(dateEpochDay: Long): List<DiaryEntryEntity> =
        entries.value.filter { it.dateEpochDay == dateEpochDay }.sortedWith(ORDER)

    override suspend fun delete(id: Long) {
        entries.value = entries.value.filter { it.id != id }
    }

    override suspend fun recordedDays(): List<Long> = entries.value.map { it.dateEpochDay }.distinct().sortedDescending()

    override suspend fun countOf(foodRef: String): Int = entries.value.count { it.foodRef == foodRef }

    override suspend fun countNamed(name: String): Int = entries.value.count { it.foodRef == null && it.displayName == name }

    override suspend fun since(fromEpochDay: Long): List<DiaryEntryEntity> =
        entries.value.filter { it.dateEpochDay >= fromEpochDay }.sortedWith(ORDER)

    override fun observeSince(fromEpochDay: Long): Flow<List<DiaryEntryEntity>> =
        entries.map { all -> all.filter { it.dateEpochDay >= fromEpochDay }.sortedWith(ORDER) }

    override suspend fun findById(id: Long): DiaryEntryEntity? = entries.value.find { it.id == id }

    override suspend fun updateGrams(id: Long, grams: Int) {
        entries.value = entries.value.map { if (it.id == id) it.copy(grams = grams) else it }
    }

    override suspend fun updateMeal(id: Long, meal: MealType) {
        entries.value = entries.value.map { if (it.id == id) it.copy(meal = meal) else it }
    }


    override suspend fun renameFood(foodRef: String, shortName: String?) {
        entries.value = entries.value.map { if (it.foodRef == foodRef) it.copy(shortName = shortName) else it }
    }

    override suspend fun renameEntry(id: Long, shortName: String?) {
        entries.value = entries.value.map { if (it.id == id) it.copy(shortName = shortName) else it }
    }

    override suspend fun shortNameOf(foodRef: String): String? =
        entries.value.filter { it.foodRef == foodRef && it.shortName != null }.maxByOrNull { it.id }?.shortName

    override suspend fun lastGramsOf(foodRef: String): Int? =
        entries.value.filter { it.foodRef == foodRef }.maxWithOrNull(compareBy({ it.dateEpochDay }, { it.createdAt }, { it.id }))?.grams

    override suspend fun updateProduct(id: Long, name: String, kcal: Int, prot: Int, fat: Int, carb: Int, fiber: Int?) {
        entries.value = entries.value.map {
            if (it.id == id) it.copy(displayName = name, kcal100 = kcal, prot100 = prot, fat100 = fat, carb100 = carb, fiber100 = fiber) else it
        }
    }

    override suspend fun updatePortion(id: Long, name: String, kcal: Int, prot: Int, fat: Int, carb: Int, fiber: Int?, grams: Int) {
        entries.value = entries.value.map {
            if (it.id == id) it.copy(displayName = name, kcal100 = kcal, prot100 = prot, fat100 = fat, carb100 = carb, fiber100 = fiber, grams = grams) else it
        }
    }

    private companion object {
        val ORDER = compareBy<DiaryEntryEntity>({ it.dateEpochDay }, { it.createdAt }, { it.id })
    }
}

private class FakeGoalDao : GoalDao {

    private val goals = MutableStateFlow<Map<Long, DailyGoalEntity>>(emptyMap())

    override suspend fun upsert(goal: DailyGoalEntity) {
        goals.value += goal.fromDateEpochDay to goal
    }

    override suspend fun goalFor(dateEpochDay: Long): DailyGoalEntity? =
        goals.value.values.filter { it.fromDateEpochDay <= dateEpochDay }.maxByOrNull { it.fromDateEpochDay }

    override fun observeGoalFor(dateEpochDay: Long): Flow<DailyGoalEntity?> =
        goals.map { all -> all.values.filter { it.fromDateEpochDay <= dateEpochDay }.maxByOrNull { it.fromDateEpochDay } }

    override fun observeAll(): Flow<List<DailyGoalEntity>> =
        goals.map { all -> all.values.sortedBy { it.fromDateEpochDay } }
}
