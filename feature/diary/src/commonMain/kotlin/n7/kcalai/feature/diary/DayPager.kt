package n7.kcalai.feature.diary

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.flow.drop

/**
 * Дни — страницами: соседняя переписка тянется следом за пальцем и сама защёлкивается на место.
 * Страница перевалила пальцем за середину — лёгкий щелчок, едва заметный, и неделя наверху сразу переключается,
 * не дожидаясь защёлкивания. День, выбранный тапом по неделе или
 * «назад», страницы доезжают сами. Дни — те же семь, что на графике недели; вертикальная прокрутка
 * ленты листанию не мешает.
 */
@Composable
internal fun DayPager(
    date: Long,
    today: Long,
    onSelectDay: (Long) -> Unit,
    modifier: Modifier = Modifier,
    page: @Composable (day: Long) -> Unit,
) {
    val first = today - (PAGES - 1)
    fun pageOf(day: Long) = (day - first).toInt().coerceIn(0, PAGES - 1)
    val pager = rememberPagerState(initialPage = pageOf(date)) { PAGES }
    val shown by rememberUpdatedState(date)
    val select by rememberUpdatedState(onSelectDay)
    val haptics = LocalHapticFeedback.current
    val turn = remember { DayTurn() }

    LaunchedEffect(pager) {
        pager.interactionSource.interactions.collect {
            when (it) {
                is DragInteraction.Start -> turn.grabbed()
                is DragInteraction.Stop, is DragInteraction.Cancel -> turn.released()
            }
        }
    }
    LaunchedEffect(pager, first) {
        snapshotFlow { pager.currentPage }.drop(1).collect { index ->
            val day = first + index
            if (turn.crossed(day, shown)) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                select(day)
            }
        }
    }
    LaunchedEffect(date, first) {
        if (turn.opened(date) && pageOf(date) != pager.currentPage) {
            pager.animateScrollToPage(pageOf(date))
        }
    }

    // Жест, начатый у края, — системное «назад»: дни им не листаются, иначе вместо выхода
    // открывался вчерашний, и «назад» приходилось повторять.
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val gestures = WindowInsets.systemGestures
    var fromEdge by remember { mutableStateOf(false) }

    HorizontalPager(
        state = pager,
        userScrollEnabled = !fromEdge,
        modifier = modifier.pointerInput(gestures, density, direction) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                fromEdge = startsAtEdge(
                    down.position.x,
                    size.width,
                    gestures.getLeft(density, direction),
                    gestures.getRight(density, direction),
                )
            }
        },
        // Соседние страницы готовы заранее: за пальцем тянется переписка, а не пустота.
        beyondViewportPageCount = 1,
        // Хватает увести на четверть — дальше защёлкнется сама.
        flingBehavior = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = SNAP_SHARE),
        key = { first + it },
    ) { index -> page(first + index) }
}

/** Палец встал в полосе системного жеста у края: [left] и [right] — её ширина, ноль — жестов там нет. */
internal fun startsAtEdge(x: Float, width: Int, left: Int, right: Int): Boolean =
    (left > 0 && x <= left) || (right > 0 && x >= width - right)

/**
 * Кто листает дни. Пальцем — открытый день меняется вслед за страницей; тапом по неделе или «назад» —
 * наоборот, страницы едут за днём.
 */
internal class DayTurn {
    private var byHand = false
    private var held = false

    /** День, на который перелистнули и ещё не получили: пока он в пути, страницы назад не тянет. */
    private var asked: Long? = null

    /** Палец взялся за страницы. */
    fun grabbed() {
        byHand = true
        held = true
    }

    /** Палец отпустил: страница дальше доезжает сама. */
    fun released() {
        held = false
    }

    /**
     * Страница дня [day] перевалила за середину, открыт пока [shown].
     *
     * @return листают пальцем — щёлкнуть и открыть [day]
     */
    fun crossed(day: Long, shown: Long): Boolean {
        if (!byHand) return false
        asked = day.takeIf { it != shown }
        return true
    }

    /**
     * Открытым стал день [date].
     *
     * @return везти ли страницы к нему самим; пока палец на экране — нет
     */
    fun opened(date: Long): Boolean {
        if (asked != null) {
            if (date == asked) asked = null
            return false
        }
        if (held) return false
        byHand = false
        return true
    }
}

private const val PAGES = 7
private const val SNAP_SHARE = 0.25f
