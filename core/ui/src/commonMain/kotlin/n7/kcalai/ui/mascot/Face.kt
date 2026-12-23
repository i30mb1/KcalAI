package n7.kcalai.ui.mascot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.hypot

/**
 * Выражение лица.
 *
 * Лицо ручкой поверх бумаги — поэтому меняется только оно: вырезку не перерисуешь,
 * а глаза и рот — штрихи, которые персонаж «перечёркивает» на ходу.
 */
enum class MascotFace {
    /** Как его знают: точки-глаза и свой рот. */
    CALM,

    /** Глаза дугами вверх, рот шире. */
    HAPPY,

    /** Глаза больше, рот буквой «о». */
    SURPRISED,

    /** Глаза закрыты, рот чуть приоткрыт. */
    ASLEEP,

    /** Спирали вместо глаз. */
    DIZZY,

    /** Счастье с румянцем: гладят. */
    BLISS,

    /** Глаза прищурены, рот прямой. */
    GRUMPY,

    /** Глаза закрыты, рот большим «О». */
    YAWN,

    /** Рот дугой вниз. */
    WORRIED,
}

/**
 * Где на рисунке лицо. У каждого своё: рисунки разные, а выражения — общие.
 *
 * @param mouth рот в покое — тот, с которым персонаж узнаётся
 */
internal class FaceGeometry(
    val leftEye: Offset,
    val rightEye: Offset,
    val mouth: MouthCurve,
    val mouthCenter: Offset,
    val mouthWidth: Float,
    val leftCheek: Offset,
    val rightCheek: Offset,
)

internal val Ink = Color(0xFF2C2618)
private val Blush = Color(0xFFF3B5C8)

/** Насколько далеко зрачки уходят в сторону взгляда, в единицах холста. */
internal const val MAX_EYE_SHIFT = 2.5f

/**
 * Сдвиг глаз к цели взгляда.
 *
 * Глаза — точки без белков, поэтому «смотрит» вся точка. Длинный вектор
 * обрезается: глаз не выходит за лицо, как далеко ни был бы палец.
 */
internal fun eyeShift(look: Offset): Offset {
    val length = hypot(look.x, look.y)
    if (length == 0f) return Offset.Zero
    val scale = MAX_EYE_SHIFT / maxOf(length, 1f)
    return Offset(look.x * scale, look.y * scale)
}

/**
 * Лицо ручкой поверх бумаги, без наклона тела: лицо смотрит прямо.
 *
 * Рот и щёки идут за глазами вполовину: плоская вырезка так «поворачивает голову».
 *
 * @param look куда смотрит, компоненты −1…1
 * @param blink 0 — открыты, 1 — закрыты
 */
internal fun DrawScope.face(geometry: FaceGeometry, shape: FaceShape, look: Offset, blink: Float) {
    val eyes = eyeShift(look)
    val rest = eyes * 0.5f
    if (shape.blush > 0f) {
        val blush = Blush.copy(alpha = shape.blush.coerceAtMost(1f))
        drawCircle(blush, 5.5f, geometry.leftCheek + rest)
        drawCircle(blush, 5.5f, geometry.rightCheek + rest)
    }
    val eye = shape.blinked(blink)
    ink(eye, geometry.leftEye + eyes)
    ink(eye, geometry.rightEye + eyes)
    ink(shape.mouth, geometry.mouthCenter + rest)
}

private fun DrawScope.ink(stroke: PenStroke, at: Offset) {
    drawPath(stroke.path(at), Ink, style = Stroke(width = stroke.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

internal fun PenStroke.path(at: Offset): Path = Path().apply {
    moveTo(at.x + x(0), at.y + y(0))
    for (index in 1 until PenStroke.POINTS) lineTo(at.x + x(index), at.y + y(index))
}
