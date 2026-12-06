package n7.kcalai.feature.diary

import n7.kcalai.model.Mascot
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Шит «сохранить блюдом»: реплику ([n7.kcalai.model.NAME_DISH_LINE]) говорит Яйцо — хозяин блюд, как и в их правке;
 * остальные за сценой.
 */
class NameDishSheetTest {

    @Test
    fun `Яйцо стоит у реплики а остальные за сценой`() {
        val places = nameDishSheetPlaces()

        assertEquals(MascotPlace.Reply(SHEET_SPEECH_ANCHOR), places.getValue(Mascot.EGG))
        assertEquals(
            setOf(MascotPlace.Offstage),
            Mascot.entries.filter { it != Mascot.EGG }.map { places.getValue(it) }.toSet(),
        )
    }
}
