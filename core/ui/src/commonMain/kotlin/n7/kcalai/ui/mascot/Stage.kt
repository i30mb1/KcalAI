package n7.kcalai.ui.mascot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/*
 * Правила сцены, по которым персонажи отзываются на человека: сколько раз
 * подряд их ткнули, куда смотреть, когда засыпать, где встать облачку.
 * Отдельно от рисования — их можно проверить без экрана.
 */

/** Тычок: какой по счёту подряд и не двойной ли это тап. */
data class Poke(val count: Int, val trick: Boolean)

/**
 * Счёт тычков подряд.
 *
 * Пауза дольше [windowMs] начинает счёт заново. Двойной тап — второй тычок серии,
 * пришедший быстрее [doubleTapMs]: он не ждёт, не будет ли второго, и первый тычок
 * отыгрывается сразу. Спам пальцем трюков не плодит — трюк только второй в серии.
 */
class PokeMeter(private val windowMs: Long = 4_000, private val doubleTapMs: Long = 300) {
    private var count = 0
    private var last: Long? = null

    fun poke(atMs: Long): Poke {
        val previous = last
        if (previous == null || atMs - previous > windowMs) count = 0
        val quick = previous != null && atMs - previous <= doubleTapMs
        last = atMs
        count++
        return Poke(count, trick = count == 2 && quick)
    }
}

/**
 * Поглаживание: сколько пальцем проведено по персонажу, в его ширинах.
 *
 * Меньше [startAt] — задели мимоходом, листая ленту. Дальше он жмурится всё время,
 * пока гладят, а мурлычет (сердечко и вибрация) раз в [every].
 */
class PetMeter(private val startAt: Float = 1f, private val every: Float = 1.5f) {
    private var path = 0f
    private var next = startAt

    /** Гладят, а не задели. */
    val petting: Boolean get() = path >= startAt

    /** Провели ещё. `true` — пора мурлыкнуть. */
    fun stroke(widths: Float): Boolean {
        path += widths
        if (path < next) return false
        next = path + every
        return true
    }

    fun reset() {
        path = 0f
        next = startAt
    }
}

/**
 * Где рука на персонаже размером [size]: −1 — у левого края, 1 — у правого; `null` — рядом с ним.
 *
 * Чуть за краем — ещё на нём: палец толще персонажа, и край тела он перекрывает весь.
 */
fun handOn(at: Offset, size: IntSize): Float? {
    val x = at.x / size.width * 2 - 1
    val y = at.y / size.height * 2 - 1
    if (abs(x) > HAND_REACH || abs(y) > HAND_REACH) return null
    return x.coerceIn(-1f, 1f)
}

private const val HAND_REACH = 1.5f

/**
 * Куда смотреть на [to] из [from]: направление длиной не больше единицы.
 *
 * Дальше [reachPx] — взгляд до упора, ближе — вполсилы, а палец прямо на персонаже —
 * он смотрит на человека, прямо: косить глазами в собственный нос смешно один раз.
 */
fun gaze(from: Offset, to: Offset, reachPx: Float): Offset {
    val delta = to - from
    val distance = hypot(delta.x, delta.y)
    if (distance < 1f) return Offset.Zero
    val strength = (distance / reachPx).coerceAtMost(1f)
    return delta / distance * strength
}

/** Через сколько без касаний кто-то зевает. */
const val IDLE_YAWN_MS = 40_000L

/** Через сколько без касаний засыпают все. */
const val IDLE_SLEEP_MS = 60_000L


/**
 * Где встать облачку.
 *
 * @param tailUp облачко под персонажем, хвостик смотрит вверх
 * @param tailX где хвостик, от левого края облачка
 */
data class SpeechPlacement(val offset: IntOffset, val tailUp: Boolean, val tailX: Int)

/** Зазор между персонажем и облачком. */
const val SPEECH_GAP_PX = 12

/** Ближе к краю облачка хвостик не подходит: там скругление. */
const val TAIL_INSET_PX = 24

/** Облачко, которое надо поставить: у кого и какого размера. */
data class SpeechRequest(val anchor: Rect, val bubble: IntSize)

/**
 * Облачка всех, кто говорит разом, — по очереди.
 *
 * Каждое следующее обходит уже поставленные так же, как занятое на экране:
 * двое заговорили одновременно — второе облачко не ложится на первое.
 */
fun speechPlacements(
    requests: List<SpeechRequest>,
    bounds: IntSize,
    marginPx: Int,
    taken: List<Rect> = emptyList(),
    gapPx: Int = SPEECH_GAP_PX,
    tailInsetPx: Int = TAIL_INSET_PX,
): List<SpeechPlacement> {
    val occupied = taken.toMutableList()
    return requests.map { request ->
        speechPlacement(request.anchor, request.bubble, bounds, marginPx, gapPx, tailInsetPx, occupied)
            .also { occupied += it.rect(request.bubble) }
    }
}

/**
 * Облачко над персонажем, хвостиком к нему.
 *
 * Над ним, пока есть место; у верхнего края — под ним, у нижнего — над ним.
 * Когда влезает с обеих сторон, выбирается та, где облачко закроет меньше из
 * [taken]: реплики ленты и строка ввода того же светлого цвета, и облачко поверх
 * них сливалось с ними в одно пятно. Поровну — над персонажем. По бокам —
 * прижато к краю экрана, а хвостик тянется к персонажу, насколько позволяет скругление.
 */
fun speechPlacement(
    anchor: Rect,
    bubble: IntSize,
    bounds: IntSize,
    marginPx: Int,
    gapPx: Int = SPEECH_GAP_PX,
    tailInsetPx: Int = TAIL_INSET_PX,
    taken: List<Rect> = emptyList(),
): SpeechPlacement {
    val centerX = anchor.center.x.roundToInt()
    val x = (centerX - bubble.width / 2).coerceIn(marginPx, (bounds.width - marginPx - bubble.width).coerceAtLeast(marginPx))
    val above = IntOffset(x, anchor.top.roundToInt() - gapPx - bubble.height)
    val below = IntOffset(x, anchor.bottom.roundToInt() + gapPx)
    val tailUp = when {
        above.y < marginPx -> true
        below.y + bubble.height > bounds.height - marginPx -> false
        else -> covered(below, bubble, taken) < covered(above, bubble, taken)
    }
    val tailX = (centerX - x).coerceIn(tailInsetPx, (bubble.width - tailInsetPx).coerceAtLeast(tailInsetPx))
    return SpeechPlacement(if (tailUp) below else above, tailUp, tailX)
}

private fun SpeechPlacement.rect(bubble: IntSize) = Rect(
    left = offset.x.toFloat(),
    top = offset.y.toFloat(),
    right = (offset.x + bubble.width).toFloat(),
    bottom = (offset.y + bubble.height).toFloat(),
)

/** Сколько площади из [taken] закрыло бы облачко, встань оно в [at]. */
private fun covered(at: IntOffset, bubble: IntSize, taken: List<Rect>): Float {
    val cloud = SpeechPlacement(at, tailUp = false, tailX = 0).rect(bubble)
    return taken.fold(0f) { sum, rect ->
        val overlap = cloud.intersect(rect)
        if (overlap.width > 0f && overlap.height > 0f) sum + overlap.width * overlap.height else sum
    }
}
