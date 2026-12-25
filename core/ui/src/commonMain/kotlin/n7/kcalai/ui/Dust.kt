package n7.kcalai.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Удалённое сообщение рассыпается песком: снимок пузырька режется на клетки, и рваный, как у тлеющей
 * бумаги, край идёт слева направо. Оторвавшись, крошка-точка миг висит облачком у своего места, потом её
 * сдувает вверх-вправо, и она мельчает и гаснет. Куда край ещё не дошёл, там остаётся сам снимок, а не
 * мозаика: текст цел до последнего мгновения. Эффект знаком по мессенджерам, реализация — своя.
 *
 * Использование: `val dust = rememberDust()`, на пузырёк — `Modifier.dust(dust)`, на «удалить» —
 * `dust.scatter()`, а убрать сообщение — когда она вернётся: к тому времени от него остался прах.
 */
class Dust internal constructor(internal val layer: GraphicsLayer) {

    internal var crumbs by mutableStateOf<List<Crumb>?>(null)
        private set
    /** Снимок пузырька, пока не переложен в [layer] — им рисуется нетронутое волной. */
    private var image: ImageBitmap? = null
    /** Нетронутое волной в этом кадре. */
    internal val intact = Path()
    /** Крошки по строкам, слева направо: нетронутые куски строки рисуются снимком. */
    internal var rows: List<List<Crumb>> = emptyList()
        private set
    internal var cell = 1f
        private set
    internal val time = Animatable(0f)

    /** Отдать снимок — один раз: дальше он живёт в [layer]. */
    internal fun takeImage(): ImageBitmap? = image.also { image = null }

    /** Рассыпать и дождаться, пока последняя крошка погаснет. Повторный вызов ждёт ту же анимацию. */
    suspend fun scatter(cellPx: Int = DEFAULT_CELL_PX) {
        if (crumbs == null) {
            val image = layer.toImageBitmap()
            val pixels = IntArray(image.width * image.height)
            image.readPixels(pixels)
            cell = cellPx.toFloat()
            val all = crumbsOf(pixels, image.width, image.height, cellPx, Random.Default)
            this.image = image
            rows = all.groupBy { it.y }.values.map { row -> row.sortedBy { it.x } }
            crumbs = all
        }
        time.animateTo(1f, tween(DUST_MS, easing = LinearEasing))
    }
}

@Composable
fun rememberDust(): Dust {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Dust(layer) }
}

/**
 * Сообщение с корзинкой: корзинка сначала рассыпает его на крошки, и только потом [onHide] убирает
 * его из переписки — соседи съезжают на место праха. Без корзинки — содержимое как есть.
 *
 * @param content получает корзинку: `null` — её нет
 */
@Composable
fun Crumbling(onHide: (() -> Unit)?, content: @Composable (hide: (() -> Unit)?) -> Unit) {
    if (onHide == null) return content(null)
    val dust = rememberDust()
    val scope = rememberCoroutineScope()
    val cell = with(LocalDensity.current) { CRUMB.roundToPx() }
    Box(Modifier.dust(dust)) {
        content {
            scope.launch {
                dust.scatter(cell)
                onHide()
            }
        }
    }
}

/** Крошка — пара точек экрана: мельче — пыль без формы, крупнее — мозаика. */
private val CRUMB = 2.dp

/** Пока не рассыпали — рисует содержимое как есть (и снимает его на будущее), потом — крошки. */
fun Modifier.dust(dust: Dust): Modifier = drawWithContent {
    if (dust.crumbs == null) {
        dust.layer.record { this@drawWithContent.drawContent() }
        drawLayer(dust.layer)
    } else {
        drawDust(dust)
    }
}

/** Кадр рассыпания: нетронутое волной — снимком, остальное — крошками. */
internal fun DrawScope.drawDust(dust: Dust) {
    val crumbs = dust.crumbs ?: return
    val t = dust.time.value
    // Снимок ложится в слой один раз, а кадр рисует его одной командой, обрезав по нетронутому. Кусками рисовать
    // нельзя: на iOS каждый drawImage копирует снимок целиком, и сообщение в две строки съедало 600 МБ — iPad
    // закрывал приложение.
    dust.takeImage()?.let { image -> dust.layer.record(size = IntSize(image.width, image.height)) { drawImage(image) } }
    val side = dust.cell
    val intact = dust.intact
    intact.rewind()
    for (row in dust.rows) {
        val y = row.first().y
        for (run in intactRuns(row, t, side.toInt(), dust.layer.size.width)) {
            intact.addRect(Rect(run.first.toFloat(), y, run.last + 1f, y + side))
        }
    }
    clipPath(intact) { drawLayer(dust.layer) }
    for (crumb in crumbs) {
        if (t < crumb.delay) continue // ещё на месте — нарисована снимком
        val pose = crumb.at(t)
        if (pose.alpha <= 0f) continue
        val half = dust.cell / 2
        val color = Color(crumb.color)
        // точка, а не квадратик: песок, а не мозаика
        drawCircle(color.copy(alpha = color.alpha * pose.alpha), half * pose.scale, Offset(pose.x + half, pose.y + half))
    }
}

/** Крошка: где была в снимке (px), её цвет (ARGB), когда трогается и куда летит за весь путь. */
data class Crumb(val x: Float, val y: Float, val color: Int, val delay: Float, val flyX: Float, val flyY: Float, val wobble: Float)

/** Где крошка в момент анимации, насколько видна и какого размера (доля клетки). */
data class CrumbPose(val x: Float, val y: Float, val alpha: Float, val scale: Float)

/** Поза крошки в момент [t] — доля всей анимации, 0…1. */
fun Crumb.at(t: Float): CrumbPose {
    val p = ((t - delay) / FLIGHT).coerceIn(0f, 1f)
    // сначала висит облачком, чуть отплывая, потом её сдувает с разгона
    val hang = min(p / HANG, 1f).let { 1f - (1f - it) * (1f - it) } * HANG_DRIFT
    val blow = ((p - HANG) / (1f - HANG)).coerceIn(0f, 1f).let { it * it }
    val e = hang + (1f - HANG_DRIFT) * blow
    return CrumbPose(
        x = x + flyX * e + wobble * blow * (1f - blow),
        y = y + flyY * e,
        alpha = if (p >= 1f) 0f else 1f - p * p,
        scale = 1f - SHRINK * p,
    )
}

/**
 * Снимок → крошки: по одной на клетку [cell] x [cell], цвет — средний по клетке; прозрачное не рассыпается.
 * Задержка растёт слева направо (волна), но край рваный: его гнёт гладкое поле [ragged], а клетки на самом
 * краю отрываются вразнобой. Полёт — вверх и вправо, у каждой свой.
 */
fun crumbsOf(pixels: IntArray, width: Int, height: Int, cell: Int, random: Random): List<Crumb> {
    val out = ArrayList<Crumb>()
    val step = max(1, cell)
    for (cy in 0 until height step step) {
        for (cx in 0 until width step step) {
            val color = average(pixels, width, cx, cy, min(step, width - cx), min(step, height - cy))
            if ((color ushr ALPHA_SHIFT) < MIN_ALPHA) continue
            val wave = ragged(if (width > 1) cx.toFloat() / width else 0f, if (height > 1) cy.toFloat() / height else 0f)
            out += Crumb(
                x = cx.toFloat(),
                y = cy.toFloat(),
                color = color,
                delay = (wave * WAVE + random.nextFloat() * JITTER).coerceAtMost(1f - FLIGHT),
                flyX = width * (FLY_X_MIN + random.nextFloat() * FLY_X_SPREAD) + FLY_PX * random.nextFloat(),
                flyY = -height * (FLY_Y_MIN + random.nextFloat() * FLY_Y_SPREAD) - FLY_PX * random.nextFloat(),
                wobble = (random.nextFloat() - 0.5f) * height * WOBBLE,
            )
        }
    }
    return out
}

/**
 * Куда волна дошла в точке ([x], [y] — доли ширины и высоты): 0…~1, растёт слева направо, а гладкая рябь
 * гнёт край, как у тлеющей бумаги, — не ровный столбец и не лесенка строк.
 */
private fun ragged(x: Float, y: Float): Float {
    val ripple = sin(x * 17f + y * 6f) * 0.5f + sin(x * 7f - y * 13f + 1.7f) * 0.35f + sin(y * 21f + x * 3f + 0.6f) * 0.25f
    return x * 0.82f + (ripple * 0.5f + 0.5f) * 0.22f
}

/**
 * Нетронутые в момент [t] куски строки, в пикселях: подряд идущие крошки, что ещё не тронулись, — одним
 * промежутком. [row] — крошки строки слева направо, каждая шириной [cell], строка — [width].
 */
fun intactRuns(row: List<Crumb>, t: Float, cell: Int, width: Int): List<IntRange> {
    val runs = ArrayList<IntRange>()
    var from = -1
    var to = -1
    for (crumb in row) {
        if (crumb.delay <= t) continue
        val x = crumb.x.toInt()
        val end = min(x + cell, width) - 1
        if (from >= 0 && x == to + 1) {
            to = end
        } else {
            if (from >= 0) runs += from..to
            from = x
            to = end
        }
    }
    if (from >= 0) runs += from..to
    return runs
}

/** Средний цвет клетки (ARGB, с учётом прозрачности): крошка из одной точки ломает тонкие буквы в кашу. */
private fun average(pixels: IntArray, width: Int, x: Int, y: Int, w: Int, h: Int): Int {
    var a = 0L
    var r = 0L
    var g = 0L
    var b = 0L
    for (yy in y until y + h) for (xx in x until x + w) {
        val c = pixels[yy * width + xx]
        val ca = (c ushr ALPHA_SHIFT).toLong()
        a += ca
        r += ((c shr 16) and 0xFF) * ca
        g += ((c shr 8) and 0xFF) * ca
        b += (c and 0xFF) * ca
    }
    val n = (w * h).toLong()
    if (a == 0L) return 0
    return ((a / n).toInt() shl ALPHA_SHIFT) or ((r / a).toInt() shl 16) or ((g / a).toInt() shl 8) or (b / a).toInt()
}

/** Вся анимация: волна проходит пузырёк, последняя крошка гаснет. */
const val DUST_MS = 900

/** Сколько после крошек схлопывается место праха — соседи съезжают на него плавно, а не разом. */
const val DUST_CLOSE_MS = 320

/** Удаление на экране целиком: рассыпалось, место схлопнулось — только тогда запись уходит. */
const val VANISH_MS = DUST_MS + DUST_CLOSE_MS
private const val DEFAULT_CELL_PX = 6
private const val FLIGHT = 0.55f
private const val WAVE = 0.38f
private const val JITTER = 0.05f
private const val FLY_X_MIN = 0.12f
private const val FLY_X_SPREAD = 0.22f
private const val FLY_Y_MIN = 0.35f
private const val FLY_Y_SPREAD = 0.6f
private const val FLY_PX = 40f
private const val WOBBLE = 0.5f
private const val SHRINK = 0.6f
/** Доля полёта, что крошка висит облачком, и какую долю пути она за это время проплывает. */
private const val HANG = 0.3f
private const val HANG_DRIFT = 0.04f
private const val ALPHA_SHIFT = 24
private const val MIN_ALPHA = 40
