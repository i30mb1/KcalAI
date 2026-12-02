package n7.kcalai.feature.diary

import n7.kcalai.model.Mascot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Шит «сохранить блюдом»: без пояснения непонятно, что продукты пузырька станут одним блюдом.
 * Говорит Яйцо — хозяин блюд, как и в их правке; остальные за сценой.
 */
class NameDishSheetTest {

    @Test
    fun `Яйцо объясняет, что продукты станут одним блюдом`() {
        assertEquals(Mascot.EGG, NAME_DISH_SPEECH.mascot)
        assertTrue("блюд" in NAME_DISH_SPEECH.text)
    }

    @Test
    fun `Яйцо стоит у реплики, остальные за сценой`() {
        val places = nameDishSheetPlaces()

        assertEquals(MascotPlace.Reply(SHEET_SPEECH_ANCHOR), places.getValue(Mascot.EGG))
        assertEquals(
            setOf(MascotPlace.Offstage),
            Mascot.entries.filter { it != Mascot.EGG }.map { places.getValue(it) }.toSet(),
        )
    }
}
