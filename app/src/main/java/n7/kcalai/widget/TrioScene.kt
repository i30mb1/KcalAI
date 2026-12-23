package n7.kcalai.widget

import android.graphics.Paint
import android.os.Build
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.compose.remote.core.operations.ConditionalOperations
import androidx.compose.remote.core.operations.Header
import androidx.compose.remote.core.operations.Utils
import androidx.compose.remote.creation.RFloat
import androidx.compose.remote.creation.Rc
import androidx.compose.remote.creation.RemoteComposeContextAndroid
import androidx.compose.remote.creation.RemoteComposeWriter
import androidx.compose.remote.creation.abs
import androidx.compose.remote.creation.actions.HostAction
import androidx.compose.remote.creation.actions.ValueFloatExpressionChange
import androidx.compose.remote.creation.clamp
import androidx.compose.remote.creation.max
import androidx.compose.remote.creation.min
import androidx.compose.remote.creation.modifiers.RecordingModifier
import androidx.compose.remote.creation.profile.RcPlatformProfiles
import androidx.compose.remote.creation.sin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.roundToInt
import n7.kcalai.feature.diary.WidgetMascot
import n7.kcalai.model.Mascot
import n7.kcalai.ui.mascot.FaceLine
import n7.kcalai.ui.mascot.MascotVessel
import n7.kcalai.ui.mascot.WAVE

/**
 * Трое на рабочем столе живьём: дышат, моргают, внутри плещется, от пальца подпрыгивают и смотрят на него.
 *
 * Это документ Remote Compose — сценарий, который с Android 16 проигрывает сам рабочий стол. Приложение при этом
 * не запущено: сюда попадают формулы от времени и касания, а не кадры.
 */
@RequiresApi(Build.VERSION_CODES.BAKLAVA)
internal object TrioScene {

    /** Понимает ли рабочий стол такие документы. */
    val supported: Boolean get() = RemoteViews.DrawInstructions.getSupportedVersion() >= 6

    /** Каким действием документ сообщает, что тронули этого персонажа. */
    fun touchAction(mascot: Mascot): Int = TOUCH + mascot.ordinal

    fun document(trio: List<WidgetMascot>, speaker: Mascot): ByteArray {
        val profile = if (RemoteViews.DrawInstructions.getSupportedVersion() >= 7) RcPlatformProfiles.WIDGETS_V7 else RcPlatformProfiles.WIDGETS_V6
        val document = RemoteComposeContextAndroid(
            profile,
            RemoteComposeWriter.hTag(Header.DOC_WIDTH, W.toInt()),
            RemoteComposeWriter.hTag(Header.DOC_HEIGHT, H.toInt()),
            RemoteComposeWriter.hTag(Header.DOC_DESIRED_FPS, 60),
        ) {
            // Когда кого тронули, по часам документа. Числа меняет само касание — сразу, без приложения.
            val touched = trio.map { addFloatConstant(LONG_AGO) }
            val wave = addPathString(WAVE_PATH)
            val figures = trio.map { Figure(this, it) }
            root {
                box(RecordingModifier().fillMaxSize()) {
                    canvas(RecordingModifier().fillMaxSize()) {
                        val clock = ContinuousSec()
                        val width = ComponentWidth()
                        val height = ComponentHeight()
                        val unit = number(min(width / W, height / H))
                        val left = number((width - unit * W) / 2f)
                        val top = number(height - unit * H)
                        // Пустой слушатель: без него документу касаний не отдают.
                        addTouch(0f, Float.NaN, 1f, Rc.Touch.STOP_INSTANTLY, 0f, Rc.Haptic.NO_HAPTICS, null, null, Rc.Touch.POSITION_X)
                        val fingerX = number((rf(Rc.Touch.POSITION_X) - left) / unit)
                        val fingerY = number((rf(Rc.Touch.POSITION_Y) - top) / unit)
                        // Часы рабочего стола каждый час начинаются с нуля, и «давно» не должно стать отрицательным.
                        val since = touched.map { number((clock - rf(it) + HOUR) % HOUR) }
                        val latest = number(since.reduce { a, b -> min(a, b) })
                        // Три секунды смотрят на палец, потом возвращаются к своему.
                        val watching = number(clamp(0f, 1f, (latest * -1f + 3f) * 3f))

                        translate(left.toFloat(), top.toFloat())
                        scale(unit.toFloat(), unit.toFloat())
                        figures.forEachIndexed { index, figure ->
                            figure.draw(index, trio.indexOfFirst { it.mascot == speaker }, wave, clock, since[index], watching, fingerX, fingerY)
                        }
                    }
                    row(RecordingModifier().fillMaxSize()) {
                        trio.forEachIndexed { index, figure ->
                            val now = floatExpression(*ContinuousSec().toArray())
                            box(
                                RecordingModifier().horizontalWeight(1f).fillMaxHeight().onTouchDown(
                                    ValueFloatExpressionChange(Utils.idFromNan(touched[index]), Utils.idFromNan(now)),
                                    HostAction(touchAction(figure.mascot)),
                                ),
                            )
                        }
                    }
                }
            }
        }
        return document.buffer().copyOf(document.bufferSize())
    }

    private class Figure(private val c: RemoteComposeContextAndroid, private val state: WidgetMascot) {
        private val vessel = MascotVessel(state.mascot)
        private val empty = c.mRemoteWriter.addBitmap(vessel.body(BITMAP, full = false).asAndroidBitmap())
        private val full = c.mRemoteWriter.addBitmap(vessel.body(BITMAP, full = true).asAndroidBitmap())
        private val mouth = Line(vessel.mouth)
        private val smile = Line(vessel.smile)
        private val happyEyes = vessel.happyEyes.map { Line(it) }

        private inner class Line(line: FaceLine) {
            val path = c.addPathData(line.path.asAndroidPath())
            val width = line.width
        }

        fun draw(index: Int, speaker: Int, wave: Int, clock: RFloat, since: RFloat, watching: RFloat, fingerX: RFloat, fingerY: RFloat) = with(c) {
            val x0 = index * STEP - MARGIN
            // Прыжок полсекунды, потом приземление пружинит.
            val jump = number(sin(clamp(0f, 1f, since / JUMP) * PI.toFloat()) * -JUMP_HEIGHT)
            val rest = number(clamp(0f, 1f, (since - JUMP) / 0.7f))
            val squash = number(sin(rest * (3 * PI).toFloat()) * (rest * -1f + 1f) * 0.09f)
            val breath = number(sin(clock * turns(PI.toFloat() / vessel.breath) + index * 2f) * 0.014f)
            // Остальные время от времени смотрят на говорящего, а он — на свою реплику слева.
            val aside = if (index < speaker) 1f else -1f
            val glance = number(clamp(0f, 1f, sin(clock * turns(0.6f) + index * 2.1f) * 5f + if (index == speaker) 3f else 0f) * aside)
            val lookX = number(glance * (watching * -1f + 1f) + clamp(-1f, 1f, (fingerX - (x0 + MascotVessel.WIDTH / 2)) / 50f) * watching)
            val lookY = number(clamp(-1f, 1f, (fingerY - (TOP + vessel.leftEye.y)) / 40f) * watching)

            save()
            translate(x0, number(jump + TOP).toFloat())
            scale(number(breath * -1f + squash + 1f).toFloat(), number(breath - squash + 1f).toFloat(), MascotVessel.WIDTH / 2, vessel.bottom)

            paint(WHITE)
            val level = state.level
            if (level == null || level >= 1f) {
                body(full)
            } else {
                body(empty)
                if (level > 0f) {
                    // После прыжка налитое качается и успокаивается.
                    val calm = number(clamp(0f, 1f, since / 2.2f) * -1f + 1f)
                    val tilt = number(sin(since * 10f) * calm * calm * 9f).toFloat()
                    val surface = vessel.surface(level)
                    val drift = number((clock * (WAVE_SPEED + index)) % WAVE_LENGTH * -1f).toFloat()
                    val back = number((clock * (WAVE_SPEED + index)) % WAVE_LENGTH).toFloat()
                    save()
                    rotate(tilt, MascotVessel.WIDTH / 2, surface)
                    translate(drift, surface)
                    addClipPath(wave)
                    translate(back, -surface)
                    rotate(number(rf(tilt) * -1f).toFloat(), MascotVessel.WIDTH / 2, surface)
                    body(full)
                    restore()
                }
            }
            face(index, clock, since, lookX, lookY)
            restore()
        }

        private fun body(picture: Int) = c.drawBitmap(picture, 0f, 0f, MascotVessel.WIDTH, MascotVessel.HEIGHT, "")

        private fun face(index: Int, clock: RFloat, since: RFloat, lookX: RFloat, lookY: RFloat) = with(c) {
            val shiftX = number(lookX * EYE_SHIFT)
            val shiftY = number(lookY * EYE_SHIFT)
            val glad = number(clamp(0f, 1f, (since * -1f + GLAD) * 1000f)).toFloat()

            conditionalOperations(ConditionalOperations.TYPE_LT, glad, 0.5f)
            val phase = number((clock + index * 1.3f) % BLINK_EVERY)
            val lid = number(clamp(0.12f, 1f, abs(phase - 0.1f) * 12f) * vessel.eyeRadius)
            paint(vessel.ink.toArgb())
            for (eye in listOf(vessel.leftEye, vessel.rightEye)) {
                val x = number(shiftX + eye.x)
                val y = number(shiftY + eye.y)
                drawOval((x - vessel.eyeRadius).toFloat(), (y - lid).toFloat(), (x + vessel.eyeRadius).toFloat(), (y + lid).toFloat())
            }
            // Рот идёт за глазами вполовину: плоская вырезка так «поворачивает голову».
            save()
            translate(number(shiftX * 0.5f).toFloat(), number(shiftY * 0.5f).toFloat())
            stroke(mouth)
            restore()
            endConditionalOperations()

            conditionalOperations(ConditionalOperations.TYPE_GT, glad, 0.5f)
            happyEyes.forEach { stroke(it) }
            stroke(smile)
            endConditionalOperations()
        }

        private fun stroke(line: Line) = with(c) {
            painter.setColor(vessel.ink.toArgb()).setStyle(Paint.Style.STROKE).setStrokeWidth(line.width).setStrokeCap(Paint.Cap.ROUND).commit()
            drawPath(line.path)
        }

        private fun paint(color: Int) {
            c.painter.setColor(color).setStyle(Paint.Style.FILL).commit()
        }
    }

    /** Формула отдельным числом: длиннее 32 элементов проигрыватель не берёт. */
    private fun RemoteComposeContextAndroid.number(formula: RFloat): RFloat = rf(formula.toFloat())

    /** Скорость, при которой за час выходит целое число оборотов: в начале часа часы прыгают в ноль, а рисунок не должен. */
    private fun turns(speed: Float): Float = ((speed * HOUR / (2 * PI)).roundToInt() * 2 * PI / HOUR).toFloat()

    private const val TOUCH = 4100
    private const val HOUR = 3600f
    private const val LONG_AGO = -20f

    /** Холст на троих. Рисунки шире тел, поэтому стоят внахлёст и заходят за край. */
    private const val STEP = 76f
    private const val MARGIN = 20f
    private const val W = 232f

    /** Место над головой — на прыжок. */
    private const val TOP = 20f
    private const val H = 118f

    private const val JUMP = 0.45f
    private const val JUMP_HEIGHT = 18f
    private const val GLAD = 1.4f
    private const val BLINK_EVERY = 4.5f
    private const val EYE_SHIFT = 2.8f

    private const val WAVE_LENGTH = 60f
    private const val WAVE_SPEED = 14f

    /** Гребни и впадины по очереди, а под ними — вода до самого дна. */
    private val WAVE_PATH = buildString {
        append("M${-WAVE_LENGTH},0")
        for (half in 0 until 10) {
            val from = -WAVE_LENGTH + half * WAVE_LENGTH / 2
            append(" Q${from + WAVE_LENGTH / 4},${if (half % 2 == 0) -2 * WAVE else 2 * WAVE} ${from + WAVE_LENGTH / 2},0")
        }
        append(" L${WAVE_LENGTH * 4},160 L${-WAVE_LENGTH},160 Z")
    }

    /** Ширина картинки тела, px: на телефоне с плотностью 3 — точка в точку. */
    private const val BITMAP = 320
    private const val WHITE = -1
}
