package n7.kcalai.ui.mascot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import n7.kcalai.model.Mascot

/** Цвет тела пустым и полным и высоты на холсте, между которыми ходит уровень. */
internal class VesselArt(val empty: Color, val full: Color, val top: Float, val bottom: Float)

/** Высота волны от её середины, в единицах холста. */
const val WAVE = 2.5f

/**
 * Персонаж-сосуд для виджета: чем больше съедено, тем выше в нём налито.
 *
 * Виджет рисует чужой процесс, и Compose там нет: тело отдаём двумя картинками, пустым и полным, — между ними
 * проходит волна, — а лицо контурами, чтобы оно моргало и смотрело. Рисунок тот же, что в приложении.
 * Все координаты — на холсте [WIDTH]×[HEIGHT].
 */
class MascotVessel(val mascot: Mascot) {

    private val art = mascot.art

    val top get() = art.vessel.top
    val bottom get() = art.vessel.bottom

    /** Полупериод дыхания, секунды. */
    val breath get() = art.breathMs / 1000f

    val leftEye get() = art.face.leftEye
    val rightEye get() = art.face.rightEye

    /** Чернила лица. */
    val ink: Color get() = Ink

    private val calm = faceShape(art.face, MascotFace.CALM)
    private val happy = faceShape(art.face, MascotFace.HAPPY)

    val eyeRadius get() = calm.eye.width / 2
    val mouth: FaceLine get() = line(calm.mouth, art.face.mouthCenter)
    val smile: FaceLine get() = line(happy.mouth, art.face.mouthCenter)
    val happyEyes: List<FaceLine> get() = listOf(line(happy.eye, leftEye), line(happy.eye, rightEye))

    /** Высота, на которой стоит середина волны. Пустой — ниже дна, полный — выше края, чтобы волна не выдавала. */
    fun surface(level: Float): Float {
        val from = bottom + WAVE
        return from + (top - WAVE - from) * level
    }

    /** Тело без лица, пустое или полное. */
    fun body(widthPx: Int, full: Boolean): ImageBitmap {
        val scale = widthPx / WIDTH
        val bitmap = ImageBitmap(widthPx, (HEIGHT * scale).toInt())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
            scale(scale, scale, pivot = Offset.Zero) {
                with(art) { drawBody(if (full) vessel.full else vessel.empty) }
            }
        }
        return bitmap
    }

    companion object {
        const val WIDTH = VIEW_W
        const val HEIGHT = VIEW_H
    }
}

/** Линия лица: контур и толщина пера. */
class FaceLine(val path: Path, val width: Float)

private fun line(stroke: PenStroke, at: Offset) = FaceLine(stroke.path(at), stroke.width)
