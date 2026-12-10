package n7.kcalai.webapi

import n7.kcalai.model.FiberTotal
import n7.kcalai.model.MealType
import n7.kcalai.model.NutrimentTotals
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Правка веса на странице: пока человек набирает граммы, под полем видно, сколько выйдет, —
 * в панели правки справа. Продукт знает только телефон, поэтому цифры считаются
 * от той порции, что пришла в записи.
 */
class EntryPortionTest {

    private val buckwheat = WebEntry(
        id = 7, name = "Гречка отварная", grams = 200, meal = MealType.LUNCH, kcal = 220, protCg = 840, fatCg = 220, carbCg = 4_260,
    )

    @Test
    fun `другой вес — цифры порции в той же пропорции`() {
        assertEquals(NutrimentTotals(kcal = 110, protCg = 420, fatCg = 110, carbCg = 2_130), buckwheat.at(100))
        assertEquals(NutrimentTotals(kcal = 330, protCg = 1_260, fatCg = 330, carbCg = 6_390), buckwheat.at(300))
    }

    @Test
    fun `тот же вес — те же цифры без накопленного округления`() {
        assertEquals(buckwheat.totals, buckwheat.at(200))
    }

    @Test
    fun `нечётная доля округляется до ближайшего а не вниз`() {
        // 220 ккал * 3 / 200 = 3,3 → 3; 4260 * 3 / 200 = 63,9 → 64.
        assertEquals(NutrimentTotals(kcal = 3, protCg = 13, fatCg = 3, carbCg = 64), buckwheat.at(3))
    }

    @Test
    fun `клетчатка порции — в той же пропорции а неизвестная так и неизвестна`() {
        assertEquals(FiberTotal(cg = 280, unknown = 0), buckwheat.copy(fiberCg = 560).fiberAt(100))
        assertEquals(FiberTotal(cg = 0, unknown = 1), buckwheat.fiberAt(100))
    }

    @Test
    fun `шаг веса — по десять но не ниже грамма и не выше предела`() {
        assertEquals(160, stepGrams(150, +10))
        assertEquals(140, stepGrams(150, -10))
        assertEquals(1, stepGrams(5, -10))
        assertEquals(WEB_GRAMS_MAX, stepGrams(WEB_GRAMS_MAX - 3, +10))
        // Поле стёрли — шаг идёт от одного грамма, а не падает.
        assertEquals(11, stepGrams(null, +10))
    }
}
