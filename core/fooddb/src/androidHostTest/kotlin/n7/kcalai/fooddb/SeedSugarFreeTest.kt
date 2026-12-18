package n7.kcalai.fooddb

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Напиток без сахара находится словами, а не по смыслу: для поиска по смыслу «спрайт без сахара»
 * ближе всего к обычному спрайту, и в дневник уходили лишние 39 ккал на каждые сто грамм.
 */
class SeedSugarFreeTest {

    private val db = FoodDbFactory.open(BundledSQLiteDriver(), seedPath = "../../app/src/main/assets/seed.db", foodPath = null)

    @AfterTest
    fun close() = db.close()

    @Test
    fun `напитки без сахара находятся первыми и почти без калорий`() {
        val queries = listOf(
            "спрайт", "фанта", "кола", "пепси", "кока кола", "тоник", "лимонад", "газировка", "энергетик", "ред булл",
        ).flatMap { listOf("$it без сахара", "$it зеро") }

        val wrong = queries.mapNotNull { query ->
            val first = db.searchGeneric(query, limit = 1).firstOrNull()
            if (first != null && "без сахара" in first.nameRu && first.nutriments.kcal100 <= 5) null else "$query → ${first?.nameRu}"
        }

        assertEquals(emptyList(), wrong)
    }

    @Test
    fun `обычные напитки по-прежнему с сахаром`() {
        listOf("спрайт", "фанта", "кола", "тоник", "лимонад", "энергетик").forEach { query ->
            val first = db.searchGeneric(query, limit = 1).first()
            assertTrue("без сахара" !in first.nameRu && first.nutriments.kcal100 > 30, "$query → ${first.nameRu}")
        }
    }

    @Test
    fun `чай и кофе не путают с сахаром и без`() {
        val expected = mapOf(
            "чай с лимоном без сахара" to "Чай без сахара",
            "зелёный чай без сахара" to "Чай без сахара",
            "холодный чай без сахара" to "Чай без сахара",
            "чёрный кофе с сахаром" to "Кофе с сахаром",
        )

        assertEquals(expected, expected.mapValues { (query, _) -> db.searchGeneric(query, limit = 1).firstOrNull()?.nameRu })
    }
}
