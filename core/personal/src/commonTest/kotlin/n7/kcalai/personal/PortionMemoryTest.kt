package n7.kcalai.personal

import kotlinx.coroutines.runBlocking
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.FoodRef
import n7.kcalai.model.Nutriments
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test

/** Идея 3: сколько грамм у ЭТОГО человека весит порция. */
class PortionMemoryTest {

    private val dao = FakePersonalDao()
    private val memory = PortionMemory(dao)

    /** Табличная порция есть. */
    private val soup = food(FoodRef.Generic(42), servingG = 300)

    /** Порции нет: так приходит товар по штрих-коду и свой продукт с этикетки. */
    private val mix = food(FoodRef.User(7), servingG = null)

    private fun food(ref: FoodRef, servingG: Int?) =
        FoodCandidate(ref = ref, displayName = "Еда", nutriments = Nutriments(100, 100, 100, 100), servingG = servingG)

    private suspend fun portion(food: FoodCandidate): Int? = memory.unitsFor(food)[PortionMemory.PORTION_UNIT]

    private suspend fun named(food: FoodCandidate, vararg grams: Int) =
        grams.forEachIndexed { i, weight -> memory.remember(food.ref, PortionMemory.PORTION_UNIT, weight, now = i + 1L) }

    @Test
    fun `двух подтверждений мало — табличная порция остаётся`() = runBlocking {
        named(soup, 400, 400)

        assertNull(portion(soup), "после двух наблюдений личная порция ещё не достовернее средней по миру")
    }

    @Test
    fun `с третьего подтверждения берётся личная медиана`() = runBlocking {
        named(soup, 350, 400, 450)

        assertEquals(400, portion(soup))
    }

    @Test
    fun `разовый промах по клавиатуре медиану не сдвигает`() = runBlocking {
        named(soup, 400, 400, 2500)

        // Среднее дало бы 1100 г супа. Медиана — то, ради чего она здесь и стоит.
        assertEquals(400, portion(soup))
    }

    /** Беречь нечего: вместо названного веса встала бы выдуманная сотня. */
    @Test
    fun `порции у продукта нет — названный вес берётся с первого раза`() = runBlocking {
        named(mix, 200)

        assertEquals(200, portion(mix))
    }

    @Test
    fun `порции у продукта нет и наблюдений два — берётся последнее`() = runBlocking {
        named(mix, 200, 150)

        assertEquals(150, portion(mix))
    }

    @Test
    fun `порции у продукта нет — с третьего раза тоже медиана`() = runBlocking {
        named(mix, 200, 250, 2000)

        assertEquals(250, portion(mix))
    }

    @Test
    fun `нулевая порция — то же что её нет`() = runBlocking {
        val zero = mix.copy(servingG = 0)
        named(zero, 200)

        assertEquals(200, portion(zero))
    }

    /** Вес штуки и ложки берётся из таблицы — для них порог в три наблюдения остаётся. */
    @Test
    fun `единица названа однажды — табличная граммовка остаётся и без порции`() = runBlocking {
        memory.remember(mix.ref, "шт", 70, now = 1)

        assertNull(memory.unitsFor(mix)["шт"])
    }

    @Test
    fun `единицы одного продукта не смешиваются`() = runBlocking {
        repeat(3) { memory.remember(soup.ref, PortionMemory.PORTION_UNIT, 400, now = it.toLong()) }
        repeat(3) { memory.remember(soup.ref, "ст.л.", 15, now = 10L + it) }

        val units = memory.unitsFor(soup)
        assertEquals(400, units[PortionMemory.PORTION_UNIT])
        assertEquals(15, units["ст.л."])
    }

    @Test
    fun `абсурдный вес в статистику не попадает`() = runBlocking {
        named(mix, 999_999, 999_999, 999_999)

        assertNull(portion(mix))
    }
}
