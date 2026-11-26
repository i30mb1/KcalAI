package n7.kcalai.webapi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Мир прогулки главный: клик по миру убирает дневник, ещё клик — возвращает. */
class CalmPageTest {

    @Test
    fun `клик по миру убирает дневник, а клик по дневнику — нет`() {
        assertFalse(diaryAfterClick(world = true, shown = true, onDiary = false))
        assertTrue(diaryAfterClick(world = true, shown = true, onDiary = true))
    }

    @Test
    fun `задвинутый возвращается любым кликом`() {
        assertTrue(diaryAfterClick(world = true, shown = false, onDiary = false))
        assertTrue(diaryAfterClick(world = true, shown = false, onDiary = true))
    }

    @Test
    fun `мира нет — прятать не от чего`() {
        assertTrue(diaryAfterClick(world = false, shown = true, onDiary = false))
    }
}

/** Шаги и скорость на прогулке — про сегодня, какой бы день ни листали. */
class WalkPanelDayTest {

    private val today = WebDay(owner = "Женя", entries = emptyList(), goalKcal = null, peers = emptyList(), date = 10, today = 10, steps = 500)
    private val past = today.copy(date = 9, steps = 8_000)

    @Test
    fun `над миром панель не прячется на прошлом дне и показывает сегодня`() {
        assertEquals(today, walkPanelDay(shown = past, todaySeen = today, world = true))
        assertEquals(today, walkPanelDay(shown = today, todaySeen = today, world = true))
    }

    @Test
    fun `мира нет — панель только у сегодняшнего дня`() {
        assertEquals(today, walkPanelDay(shown = today, todaySeen = today, world = false))
        assertNull(walkPanelDay(shown = past, todaySeen = today, world = false))
    }
}
