package n7.kcalai.ui.mascot

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Штрих пером: точки по порядку и толщина.
 *
 * Точек у всех штрихов поровну, поэтому любой превращается в любой: точка-глаз —
 * это очень толстый и очень короткий штрих, и в дугу или спираль он вытягивается,
 * а не подменяется ею.
 */
internal class PenStroke(private val xy: FloatArray, val width: Float) {

    fun x(index: Int) = xy[index * 2]
    fun y(index: Int) = xy[index * 2 + 1]

    fun mix(to: PenStroke, t: Float) =
        PenStroke(FloatArray(xy.size) { lerp(xy[it], to.xy[it], t) }, lerp(width, to.width, t))

    /** Сплющен по вертикали на [amount] (0…1); ширина вместе с толщиной пера остаётся прежней. */
    fun squeezed(amount: Float): PenStroke {
        if (amount == 0f) return this
        val keep = 1f - 0.85f * amount
        val spread = width * (1f - keep) / 2
        return PenStroke(
            FloatArray(xy.size) {
                val along = (it / 2) * 2f / (POINTS - 1) - 1f
                if (it % 2 == 0) xy[it] + along * spread else xy[it] * keep
            },
            width * keep,
        )
    }

    /** Насколько далеко разошлись: самая ушедшая точка или толщина. */
    fun distanceTo(other: PenStroke): Float =
        (0 until POINTS).maxOf { hypot(x(it) - other.x(it), y(it) - other.y(it)) }
            .coerceAtLeast(abs(width - other.width))

    companion object {
        const val POINTS = 25
    }
}

/** Штрих по формуле: [at] получает долю пути от нуля до единицы. */
private inline fun pen(width: Float, at: (Float) -> Offset): PenStroke {
    val xy = FloatArray(PenStroke.POINTS * 2)
    for (index in 0 until PenStroke.POINTS) {
        val point = at(index.toFloat() / (PenStroke.POINTS - 1))
        xy[index * 2] = point.x
        xy[index * 2 + 1] = point.y
    }
    return PenStroke(xy, width)
}

private fun lerp(from: Float, to: Float, t: Float) = from + (to - from) * t

/**
 * Лицо целиком: из таких лиц складывается и выражение, и переход между двумя.
 *
 * @param eye штрих глаза от его середины, один на оба
 * @param mouth штрих рта от середины рта
 * @param blush румянец, 0…1
 * @param lids насколько глаз слушается моргания: у точки — единица, у дуги и спирали — ноль
 */
internal class FaceShape(val eye: PenStroke, val mouth: PenStroke, val blush: Float, private val lids: Float) {

    fun mix(to: FaceShape, t: Float) =
        FaceShape(eye.mix(to.eye, t), mouth.mix(to.mouth, t), lerp(blush, to.blush, t), lerp(lids, to.lids, t))

    /** Глаз, прикрытый морганием: 0 — открыт, 1 — чёрточка. */
    fun blinked(blink: Float): PenStroke = eye.squeezed(blink * lids)

    fun distanceTo(other: FaceShape): Float = maxOf(eye.distanceTo(other.eye), mouth.distanceTo(other.mouth))
}

private const val EYE_RADIUS = 5.5f
private const val PEN = 2f

/** Точка — штрих почти нулевой длины: совсем нулевой перо может и не нарисовать. */
private const val DOT_HALF = 0.05f

internal fun faceShape(geometry: FaceGeometry, expression: MascotFace): FaceShape {
    val width = geometry.mouthWidth
    return when (expression) {
        MascotFace.CALM -> FaceShape(dot(EYE_RADIUS), geometry.mouth.pen(geometry.mouthCenter), blush = 0f, lids = 1f)
        MascotFace.WORRIED -> FaceShape(dot(EYE_RADIUS), smile(width, depth = -4f, drop = 2.5f), blush = 0f, lids = 1f)
        MascotFace.SURPRISED -> FaceShape(dot(EYE_RADIUS * 1.2f), ring(2.8f), blush = 0f, lids = 1f)
        MascotFace.GRUMPY -> FaceShape(dot(EYE_RADIUS).squeezed(0.5f), slant(width), blush = 0f, lids = 1f)
        MascotFace.HAPPY -> FaceShape(eyeArc(up = true), smile(width + 3f, depth = 5.5f), blush = 0f, lids = 0f)
        MascotFace.BLISS -> FaceShape(eyeArc(up = true), smile(width + 3f, depth = 5.5f), blush = 1f, lids = 0f)
        MascotFace.ASLEEP -> FaceShape(eyeArc(up = false), dot(1.4f), blush = 0f, lids = 0f)
        MascotFace.YAWN -> FaceShape(eyeArc(up = false), gape(), blush = 0f, lids = 0f)
        MascotFace.DIZZY -> FaceShape(spiral(), wave(width), blush = 0f, lids = 0f)
    }
}

private fun dot(radius: Float) = pen(radius * 2) { t -> Offset((t * 2 - 1) * DOT_HALF, 0f) }

/** «^» — радость, «◡» — закрытый глаз. */
private fun eyeArc(up: Boolean) =
    if (up) quad(2.4f, Offset(-4.6f, 1.6f), Offset(0f, -4.4f), Offset(4.6f, 1.6f))
    else quad(2.4f, Offset(-4.6f, -0.6f), Offset(0f, 4.4f), Offset(4.6f, -0.6f))

/** Полтора витка спирали — голова кружится. */
private fun spiral() = pen(1.5f) { t ->
    val angle = t * 3f * PI.toFloat()
    val radius = 0.6f + t * 4.6f
    Offset(cos(angle) * radius, sin(angle) * radius)
}

/** Дуга-рот: [depth] вниз — улыбка, вверх — грусть. */
private fun smile(width: Float, depth: Float, drop: Float = 0f) = quad(
    2.2f,
    Offset(-width / 2, drop - depth / 3),
    Offset(0f, drop + depth),
    Offset(width / 2, drop - depth / 3),
)

/** Рот буквой «о». */
private fun ring(radius: Float) = pen(PEN) { t ->
    val angle = PI.toFloat() * (1f - 2f * t)
    Offset(cos(angle) * radius, sin(angle) * radius)
}

/** Прямой рот чуть наискось. */
private fun slant(width: Float) = pen(PEN) { t -> Offset((t - 0.5f) * width, (t * 2 - 1) * 0.8f) }

/** Большое «О» зевка — короткий толстый штрих сверху вниз. */
private fun gape() = pen(8.4f) { t -> Offset(0f, 0.5f + (t * 2 - 1) * 0.9f) }

private fun wave(width: Float) = pen(PEN) { t -> Offset((t - 0.5f) * width, -1.25f * sin(t * 2f * PI.toFloat())) }

private fun quad(width: Float, from: Offset, bend: Offset, to: Offset) = pen(width) { t ->
    from * ((1 - t) * (1 - t)) + bend * (2 * t * (1 - t)) + to * (t * t)
}

/** Рот, с которым персонаж узнаётся: кривая с макета, те же четыре точки, что в его SVG. */
internal class MouthCurve(val from: Offset, val bendFrom: Offset, val bendTo: Offset, val to: Offset) {

    fun pen(center: Offset): PenStroke = pen(PEN) { t ->
        val s = 1 - t
        from * (s * s * s) + bendFrom * (3 * s * s * t) + bendTo * (3 * s * t * t) + to * (t * t * t) - center
    }
}
