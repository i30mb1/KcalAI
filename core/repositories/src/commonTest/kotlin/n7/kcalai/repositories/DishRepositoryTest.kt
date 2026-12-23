package n7.kcalai.repositories

import kotlinx.coroutines.runBlocking
import n7.kcalai.database.feedName
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.DishDao
import n7.kcalai.database.DishPartEntity
import n7.kcalai.database.EntryPartEntity
import n7.kcalai.database.UserFoodDao
import n7.kcalai.database.UserFoodEntity
import n7.kcalai.database.totals
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodRef
import n7.kcalai.model.MealType
import n7.kcalai.model.parseFoodRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Пузырёк — одним блюдом: свой продукт с составом, и записи пузырька становятся одной. */
class DishRepositoryTest {

    private val diaryDao = FakeDiaryDao()
    private val userFoods = FakeUserFoods()
    private val dishDao = FakeDishDao()
    private val dishes = DishRepository(userFoods, dishDao, diaryDao)

    private suspend fun entry(name: String, grams: Int, kcal100: Int, createdAt: Long, fiber100: Int? = null): DiaryEntryEntity {
        val entry = DiaryEntryEntity(
            dateEpochDay = DAY, meal = MealType.LUNCH, displayName = name, grams = grams, kcal100 = kcal100,
            prot100 = 1000, fat100 = 200, carb100 = 500, source = EntrySource.TEXT, foodRef = "generic:7",
            createdAt = createdAt, fiber100 = fiber100,
        )
        return entry.copy(id = diaryDao.insert(entry))
    }

    @Test
    fun `пузырёк становится одной записью блюда на месте первой`() = runBlocking {
        val buckwheat = entry("Гречка", 200, 110, createdAt = 1000)
        val chicken = entry("Куриная грудка", 150, 165, createdAt = 2000)
        val before = buckwheat.totals().kcal + chicken.totals().kcal

        val id = assertNotNull(dishes.save("  Гречка с курицей ", listOf(buckwheat, chicken), now = 9000))

        val day = diaryDao.since(DAY)
        assertEquals(listOf(id), day.map { it.id })
        val dish = day.single()
        assertEquals("Гречка с курицей", dish.displayName)
        assertEquals(350, dish.grams)
        assertEquals(MealType.LUNCH, dish.meal)
        // На месте первой записи пузырька, а не в конце дня.
        assertEquals(1000, dish.createdAt)
        assertTrue(kotlin.math.abs(dish.totals().kcal - before) <= 2)
        assertEquals(FoodRef.User(userFoods.rows.single().id), parseFoodRef(dish.foodRef))
    }

    /** Короткое имя — у продукта, а не у места в ленте: с ним блюдо так и звалось бы первым продуктом. */
    @Test
    fun `блюдо зовётся как назвали а не коротким именем первого продукта`() = runBlocking {
        val cookies = entry("Сахаристые кондитерские изделия", 8, 454, createdAt = 1000).copy(shortName = "Сахаристые")
        val chicken = entry("Куриная грудка", 150, 165, createdAt = 2000)

        dishes.save("Перекус", listOf(cookies, chicken), now = 9000)
        val saved = diaryDao.since(DAY).single()
        assertEquals("Перекус", saved.feedName)

        // Блюда, сохранённые раньше с чужим коротким именем, лечит новое название.
        diaryDao.renameEntry(saved.id, "Сахаристые")
        val renamed = dishes.update(assertNotNull(diaryDao.findById(saved.id)), "Полдник", listOf(8, 150))
        assertEquals("Полдник", renamed?.feedName)
    }

    @Test
    fun `блюдо — свой продукт с порцией всего набора и составом`() = runBlocking {
        val buckwheat = entry("Гречка", 200, 110, createdAt = 1000)
        val chicken = entry("Куриная грудка", 150, 165, createdAt = 2000)

        dishes.save("Гречка с курицей", listOf(chicken, buckwheat), now = 9000)

        val food = userFoods.rows.single()
        assertEquals("Гречка с курицей", food.name)
        assertNull(food.barcode, "без кода: в общую базу блюдо не уходит")
        assertEquals(350, food.servingG)
        assertEquals(134, food.kcal100)
        // Состав — в том порядке, в каком продукты стояли в пузырьке.
        assertEquals(listOf("Гречка" to 200, "Куриная грудка" to 150), dishDao.parts(food.id).map { it.name to it.grams })
        assertTrue(dishes.any())
    }

    @Test
    fun `блюда разово — снимком и без подписки на поток`() = runBlocking {
        assertEquals(emptySet(), dishes.ids())

        dishes.save(
            "Гречка с курицей",
            listOf(entry("Гречка", 200, 110, createdAt = 1000), entry("Куриная грудка", 150, 165, createdAt = 2000)),
            now = 9000,
        )!!
        dishes.save(
            "Творог с мёдом",
            listOf(entry("Творог", 200, 120, createdAt = 3000), entry("Мёд", 20, 320, createdAt = 4000)),
            now = 9000,
        )!!

        assertEquals(userFoods.rows.map { it.id }.toSet(), dishes.ids())
        // Разовым запросом к базе, а не остановленным исключением потоком: на Kotlin/Native
        // каждое исключение раскручивает стек через dyld.
        assertEquals(0, dishDao.observed, "поток для снимка не подписывался")
    }

    @Test
    fun `одно блюдо или без названия — не сохраняется`() = runBlocking {
        val buckwheat = entry("Гречка", 200, 110, createdAt = 1000)
        val chicken = entry("Куриная грудка", 150, 165, createdAt = 2000)

        assertNull(dishes.save("Гречка", listOf(buckwheat), now = 9000))
        assertNull(dishes.save("  ", listOf(buckwheat, chicken), now = 9000))
        assertEquals(2, diaryDao.since(DAY).size)
        assertFalse(dishes.any())
    }

    @Test
    fun `состав находится по записи блюда`() = runBlocking {
        val id = dishes.save(
            "Гречка с курицей",
            listOf(entry("Гречка", 200, 110, createdAt = 1000), entry("Куриная грудка", 150, 165, createdAt = 2000)),
            now = 9000,
        )!!

        val dish = assertNotNull(dishes.dishOf(diaryDao.findById(id)!!))
        assertEquals("Гречка с курицей", dish.name)
        assertEquals(350, dish.grams)
        assertNull(dishes.dishOf(entry("Огурец", 100, 15, createdAt = 3000)), "обычный продукт — не блюдо")
    }

    @Test
    fun `правка состава пересчитывает блюдо и эту запись — прошлые не трогает`() = runBlocking {
        val id = dishes.save(
            "Гречка с курицей",
            listOf(entry("Гречка", 200, 110, createdAt = 1000), entry("Куриная грудка", 150, 165, createdAt = 2000)),
            now = 9000,
        )!!
        val old = diaryDao.findById(id)!!
        val yesterday = old.copy(id = diaryDao.insert(old.copy(id = 0, dateEpochDay = DAY - 1)), dateEpochDay = DAY - 1)

        // Курицы меньше — 100 г; гречку убрали совсем — не бывает: ноль убирает продукт из состава.
        val edited = assertNotNull(dishes.update(old, "Курица с гречкой", grams = listOf(200, 100)))

        assertEquals("Курица с гречкой", edited.displayName)
        assertEquals(300, edited.grams, "съедено всё блюдо — и после правки всё")
        assertEquals(edited, diaryDao.findById(id))
        val food = userFoods.rows.single()
        assertEquals("Курица с гречкой", food.name)
        assertEquals(300, food.servingG)
        assertEquals(listOf(200, 100), dishDao.parts(food.id).map { it.grams })
        assertEquals(yesterday, diaryDao.findById(yesterday.id), "вчерашняя запись осталась как была")
    }

    @Test
    fun `ноль убирает продукт а пустое блюдо не сохраняется`() = runBlocking {
        val id = dishes.save(
            "Гречка с курицей",
            listOf(entry("Гречка", 200, 110, createdAt = 1000), entry("Куриная грудка", 150, 165, createdAt = 2000)),
            now = 9000,
        )!!
        val entry = diaryDao.findById(id)!!

        assertNull(dishes.update(entry, "Пусто", grams = listOf(0, 0)))
        val edited = assertNotNull(dishes.update(entry, "Гречка", grams = listOf(200, 0)))
        assertEquals(listOf("Гречка"), dishDao.parts(userFoods.rows.single().id).map { it.name })
        assertEquals(110, edited.kcal100)
    }

    @Test
    fun `съеденная половина остаётся половиной`() = runBlocking {
        val id = dishes.save(
            "Гречка с курицей",
            listOf(entry("Гречка", 200, 110, createdAt = 1000), entry("Куриная грудка", 150, 165, createdAt = 2000)),
            now = 9000,
        )!!
        diaryDao.updateGrams(id, 175)

        val edited = assertNotNull(dishes.update(diaryDao.findById(id)!!, "Гречка с курицей", grams = listOf(200, 100)))

        assertEquals(175, edited.grams)
    }

    private suspend fun saved(): DiaryEntryEntity {
        val id = dishes.save(
            "Гречка с курицей",
            listOf(entry("Гречка", 200, 110, createdAt = 1000), entry("Куриная грудка", 150, 165, createdAt = 2000)),
            now = 9000,
        )!!
        return diaryDao.findById(id)!!
    }

    @Test
    fun `состав записи — из блюда на её вес`() = runBlocking {
        val dish = saved()

        assertEquals(listOf("Гречка" to 200, "Куриная грудка" to 150), dishes.partsOf(dish)?.map { it.name to it.grams })
        diaryDao.updateGrams(dish.id, 175)
        assertEquals(listOf(100, 75), dishes.partsOf(diaryDao.findById(dish.id)!!)?.map { it.grams })
        assertNull(dishes.partsOf(entry("Огурец", 100, 15, createdAt = 5000)), "обычный продукт — без состава")
    }

    @Test
    fun `правка продукта меняет только эту запись — рецепт прежний`() = runBlocking {
        val dish = saved()

        val edited = assertNotNull(dishes.setPart(dish, index = 1, grams = 100))

        assertEquals(300, edited.grams)
        assertEquals(edited, diaryDao.findById(dish.id))
        assertEquals((110 * 200 + 165 * 100 + 150) / 300, edited.kcal100)
        assertEquals(listOf(200, 100), dishes.partsOf(edited)?.map { it.grams }, "раскрыли снова — поправленное на месте")
        assertEquals(listOf(200, 150), dishes.dishOf(edited)?.parts?.map { it.grams }, "рецепт тот же")
        assertEquals(350, userFoods.rows.single().servingG)
    }

    @Test
    fun `поправленный состав следует за весом записи`() = runBlocking {
        val edited = dishes.setPart(saved(), index = 1, grams = 100)!!

        diaryDao.updateGrams(edited.id, 150)

        assertEquals(listOf(100, 50), dishes.partsOf(diaryDao.findById(edited.id)!!)?.map { it.grams })
    }

    @Test
    fun `ноль убирает продукт — он остаётся с весом чтобы вернуть а последний не убирается`() = runBlocking {
        val dish = saved()

        val edited = assertNotNull(dishes.setPart(dish, index = 1, grams = 0))
        assertEquals(
            listOf(Triple("Гречка", 200, false), Triple("Куриная грудка", 150, true)),
            dishes.partsOf(edited)?.map { Triple(it.name, it.grams, it.removed) },
        )
        assertEquals(110 to 200, edited.kcal100 to edited.grams)

        assertNull(dishes.setPart(edited, index = 0, grams = 0))
        assertEquals(edited, diaryDao.findById(dish.id))
    }

    @Test
    fun `тап по продукту зачёркивает и возвращает а последний не зачёркивается`() = runBlocking {
        val dish = saved()

        val struck = assertNotNull(dishes.togglePart(dish, index = 1))
        assertEquals(listOf(false, true), dishes.partsOf(struck)?.map { it.removed })
        assertNull(dishes.togglePart(struck, index = 0), "последний остаётся")
        val back = assertNotNull(dishes.togglePart(diaryDao.findById(dish.id)!!, index = 1))
        assertEquals(350, back.grams)
    }

    @Test
    fun `убранный продукт возвращается с прежним весом`() = runBlocking {
        val edited = dishes.setPart(saved(), index = 1, grams = 0)!!

        val back = assertNotNull(dishes.restorePart(edited, index = 1))

        assertEquals(350, back.grams)
        assertEquals(listOf(false, false), dishes.partsOf(back)?.map { it.removed })
    }

    @Test
    fun `убранный не растягивается вместе с весом записи`() = runBlocking {
        val edited = dishes.setPart(saved(), index = 1, grams = 0)!!

        diaryDao.updateGrams(edited.id, 100)

        assertEquals(listOf(100, 150), dishes.partsOf(diaryDao.findById(edited.id)!!)?.map { it.grams })
    }

    @Test
    fun `чужой состав не пристаёт к новой записи с тем же номером`() = runBlocking {
        val dish = saved()
        dishes.setPart(dish, index = 1, grams = 0)
        diaryDao.delete(dish.id)

        val again = dish.copy(createdAt = 7000)
        diaryDao.insert(again)

        assertEquals(listOf(200, 150), dishes.partsOf(again)?.map { it.grams })
    }

    @Test
    fun `правка рецепта даёт записи новый рецепт`() = runBlocking {
        val dish = saved()
        val edited = dishes.setPart(dish, index = 0, grams = 50)!!

        val renamed = dishes.update(edited, "Гречка с курицей", grams = listOf(200, 50))!!

        assertEquals(listOf(200, 50), dishes.partsOf(renamed)?.map { it.grams })
    }

    private companion object {
        const val DAY = 20_000L
    }
}

internal class FakeUserFoods : UserFoodDao {
    val rows = mutableListOf<UserFoodEntity>()

    override suspend fun insert(food: UserFoodEntity): Long {
        val id = (rows.maxOfOrNull { it.id } ?: 0) + 1
        rows += food.copy(id = id)
        return id
    }

    override suspend fun update(food: UserFoodEntity) {
        // Не `replaceAll`: на Kotlin/Native он экспериментальный, а подменить строку можно и так.
        rows.forEachIndexed { index, row -> if (row.id == food.id) rows[index] = food }
    }

    override suspend fun findByBarcode(barcode: String): UserFoodEntity? = rows.find { it.barcode == barcode }
    override suspend fun findById(id: Long): UserFoodEntity? = rows.find { it.id == id }
    override suspend fun all(): List<UserFoodEntity> = rows.toList()
}

private class FakeDishDao : DishDao {
    private val rows = mutableListOf<DishPartEntity>()

    override suspend fun insert(parts: List<DishPartEntity>) {
        parts.forEach { rows += it.copy(id = rows.size + 1L) }
    }

    override suspend fun parts(dishId: Long): List<DishPartEntity> = rows.filter { it.dishId == dishId }.sortedBy { it.position }
    override suspend fun deleteParts(dishId: Long) {
        rows.removeAll { it.dishId == dishId }
    }

    override suspend fun any(): Boolean = rows.isNotEmpty()

    /** Сколько раз подписывались на поток блюд: снимку подписка не нужна. */
    var observed = 0
        private set

    override fun observeIds(): kotlinx.coroutines.flow.Flow<List<Long>> =
        kotlinx.coroutines.flow.flow {
            observed++
            emit(rows.map { it.dishId }.distinct())
        }

    override suspend fun dishIds(): List<Long> = rows.map { it.dishId }.distinct()

    private val entryRows = mutableListOf<EntryPartEntity>()

    override suspend fun insertEntryParts(parts: List<EntryPartEntity>) {
        parts.forEach { entryRows += it.copy(id = entryRows.size + 1L) }
    }

    override suspend fun entryParts(entryId: Long, createdAt: Long): List<EntryPartEntity> =
        entryRows.filter { it.entryId == entryId && it.entryCreatedAt == createdAt }.sortedBy { it.position }

    override suspend fun deleteEntryParts(entryId: Long) {
        entryRows.removeAll { it.entryId == entryId }
    }
}
