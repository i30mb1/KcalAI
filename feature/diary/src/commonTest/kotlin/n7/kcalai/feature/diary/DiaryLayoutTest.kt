package n7.kcalai.feature.diary

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Раскладка дневника идёт от ширины окна, а не от «телефона»: складной раскрыли — экран не растянут и не пуст. */
class DiaryLayoutTest {

    @Test
    fun `на телефоне и сложенном складном — одна колонка во всю ширину`() {
        assertEquals(DiaryLayout(pane = 0.dp, side = 0.dp), diaryLayout(411.dp))
        assertEquals(DiaryLayout(pane = 0.dp, side = 0.dp), diaryLayout(719.dp))
    }

    /** Раскрытый складной — 791 dp: сводка дня встаёт панелью слева и остаётся на виду, переписка — справа. */
    @Test
    fun `на раскрытом складном — сводка слева а переписка справа`() {
        val fold = diaryLayout(791.dp)

        assertEquals(320.dp, fold.pane)
        assertEquals(0.dp, fold.side)
        assertTrue(791.dp - fold.pane >= 400.dp, "переписке остаётся ширина телефона")
    }

    /** На планшете панель растёт, но не без конца, а переписка не шире читаемой строки: лишнее уходит в поля. */
    @Test
    fun `на широком планшете панель и переписка ограничены а поля поровну`() {
        val tablet = diaryLayout(1280.dp)

        assertEquals(380.dp, tablet.pane)
        assertEquals((1280.dp - 380.dp - DIARY_MAX_WIDTH) / 2, tablet.side)
    }
}
