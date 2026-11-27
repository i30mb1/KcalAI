package n7.kcalai.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DishTest {

    private val buckwheat = DishPart("Гречка", 200, Nutriments(kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2150, fiber100 = 370))
    private val chicken = DishPart("Куриная грудка", 150, Nutriments(kcal100 = 165, prot100 = 3100, fat100 = 360, carb100 = 0))

    @Test
    fun perHundredIsAverageByWeight() {
        val dish = Dish(id = 1, name = "Гречка с курицей", parts = listOf(buckwheat, chicken))

        assertEquals(350, dish.grams)
        // 220 + 247,5 ккал на 350 г.
        assertEquals(134, dish.nutriments.kcal100)
        assertEquals((420 * 200 + 3100 * 150 + 175) / 350, dish.nutriments.prot100)
        assertEquals((2150 * 200 + 175) / 350, dish.nutriments.carb100)
    }

    @Test
    fun wholeDishKeepsCaloriesOfItsParts() {
        val dish = Dish(id = 1, name = "Гречка с курицей", parts = listOf(buckwheat, chicken))
        val parts = buckwheat.nutriments.forGrams(200).kcal + chicken.nutriments.forGrams(150).kcal

        // Округление «на 100 г» сдвигает итог не больше чем на пару калорий.
        val whole = dish.nutriments.forGrams(dish.grams).kcal
        assertEquals(true, kotlin.math.abs(whole - parts) <= 2, "$whole против $parts")
    }

    @Test
    fun fiberCountsKnownParts() {
        val dish = Dish(id = 1, name = "Гречка с курицей", parts = listOf(buckwheat, chicken))
        // Клетчатка курицы неизвестна — считается то, что известно.
        assertEquals(370 * 200 / 350, dish.nutriments.fiber100)
    }

    @Test
    fun fiberUnknownWhenNoPartKnowsIt() {
        val dish = Dish(id = 1, name = "Курица", parts = listOf(chicken, chicken.copy(grams = 50)))
        assertNull(dish.nutriments.fiber100)
    }

    @Test
    fun removedPartCountsForNothing() {
        val dish = Dish(id = 1, name = "Гречка с курицей", parts = listOf(buckwheat, chicken.copy(removed = true)))

        assertEquals(200, dish.grams)
        assertEquals(buckwheat.nutriments, dish.nutriments)
    }

    @Test
    fun emptyWeightGivesZeros() {
        val dish = Dish(id = 1, name = "Пусто", parts = listOf(chicken.copy(grams = 0)))
        assertEquals(Nutriments(0, 0, 0, 0), dish.nutriments)
    }
}
