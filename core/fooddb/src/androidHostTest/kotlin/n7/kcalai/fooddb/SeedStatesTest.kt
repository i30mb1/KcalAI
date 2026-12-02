package n7.kcalai.fooddb

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Сырое и готовое — разные цифры: в отварной грудке 29,5 г белка, в сырой 23,6. Название без состояния
 * («Куриная грудка») не говорит, какие цифры за ним, и взвесивший сырое записывает готовое — на четверть больше.
 */
class SeedStatesTest {

    private val db = FoodDbFactory.open(BundledSQLiteDriver(), seedPath = "../../app/src/main/assets/seed.db", foodPath = null)

    @AfterTest
    fun close() = db.close()

    @Test
    fun `куриная грудка — отварная и сырая, обе подписаны`() {
        val names = db.genericsByIds(listOf(CHICKEN_BREAST_BOILED, CHICKEN_BREAST_RAW)).associate { it.id to it.nameRu }

        assertEquals(mapOf(CHICKEN_BREAST_BOILED to "Куриная грудка отварная", CHICKEN_BREAST_RAW to "Куриная грудка сырая"), names)
    }

    @Test
    fun `по «куриная грудка» находятся и отварная, и сырая`() {
        val found = db.searchGeneric("куриная грудка", limit = 6).map { it.id }

        assertTrue(CHICKEN_BREAST_BOILED in found && CHICKEN_BREAST_RAW in found, "$found")
    }

    /** Мясо, рыбу и картофель часто взвешивают до готовки: сырое должно находиться по слову «сырой». */
    @Test
    fun `сырое мясо, рыба и картофель находятся`() {
        listOf("говядина сырая", "свинина сырая", "фарш говяжий сырой", "фарш куриный сырой", "лосось сырой", "треска сырая", "картофель сырой", "филе индейки сырое")
            .forEach { query ->
                val first = db.searchGeneric(query, limit = 1).firstOrNull()?.nameRu.orEmpty().lowercase()
                assertTrue("сыр" in first, "$query → $first")
            }
    }

    private companion object {
        const val CHICKEN_BREAST_BOILED = 101L
        const val CHICKEN_BREAST_RAW = 103L
    }
}
