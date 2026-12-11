package n7.kcalai.feature.diary

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp

/**
 * Раскладка дневника по ширине окна.
 *
 * Узкое окно — телефон, сложенный складной — одна колонка: шапка, под ней переписка. В широком —
 * раскрытый складной, планшет — сводка дня встаёт панелью слева и больше не сворачивается, а переписка
 * идёт справа: раньше там стояла та же телефонная колонка с пустыми полями по бокам.
 *
 * Стекло шапки и строки ввода идёт до краёв окна в обоих видах: ограничена ширина содержимого, а не
 * фона, — иначе по краям колонки стекло обрывалось швом.
 *
 * @param pane ширина панели сводки; ноль — панели нет, колонка одна
 * @param side поля по бокам, когда окно шире панели с перепиской
 */
data class DiaryLayout(val pane: Dp = 0.dp, val side: Dp = 0.dp) {
    val wide: Boolean get() = pane > 0.dp
}

fun diaryLayout(width: Dp): DiaryLayout {
    if (width < DIARY_MAX_WIDTH) return DiaryLayout()
    val pane = (width * PANE_SHARE).coerceIn(PANE_MIN, PANE_MAX)
    return DiaryLayout(pane = pane, side = ((width - pane - DIARY_MAX_WIDTH) / 2).coerceAtLeast(0.dp))
}

/** Шире переписка не бывает: дальше строки реплик читать неудобно. С этой же ширины окна колонок две. */
internal val DIARY_MAX_WIDTH = 720.dp

/** Панель сводки: не уже телефона, в который вписаны плитки и неделя, и не шире, чем им нужно. */
private val PANE_MIN = 320.dp
private val PANE_MAX = 380.dp
private const val PANE_SHARE = 0.3f
