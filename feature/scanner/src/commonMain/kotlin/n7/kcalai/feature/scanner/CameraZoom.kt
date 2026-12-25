package n7.kcalai.feature.scanner

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt
import n7.kcalai.ui.KcalChip
import n7.kcalai.ui.KcalTheme

/**
 * Приближение в верхней строке: «2×». Тап переводит на следующую ступень.
 *
 * Показывается не ради самого числа, а чтобы приближение было видно как
 * возможность: щипок по превью никто не ищет, пока не знает, что он есть.
 */
@Composable
internal fun ZoomPill(zoom: Float, onClick: () -> Unit) {
    KcalChip(onClick = onClick, background = KcalTheme.colors.surface.copy(alpha = 0.92f)) {
        Text(zoom.zoomLabel(), style = KcalTheme.type.time, color = KcalTheme.colors.text)
    }
}

/** «2×» для круглого, «2,5×» для щипка. */
private fun Float.zoomLabel(): String {
    val tenths = (this * 10).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10}×" else "${tenths / 10},${tenths % 10}×"
}

/** Следующая ступень по тапу: 1× → 2× → 3× → 1×. Щипком можно встать между ними. */
internal fun nextZoomStop(zoom: Float): Float =
    ZOOM_STOPS.firstOrNull { it > zoom + ZOOM_STOP_SLACK } ?: ZOOM_STOPS.first()

/** Новое приближение после щипка: во сколько раз развели пальцы. */
internal fun pinchedZoom(zoom: Float, factor: Float): Float = (zoom * factor).coerceIn(ZOOM_MIN, ZOOM_MAX)

private val ZOOM_STOPS = listOf(1f, 2f, 3f)
private const val ZOOM_STOP_SLACK = 0.05f

/**
 * Двукратное приближение для этикетки.
 *
 * Строка таблицы пищевой ценности с расстояния, на котором камера ещё
 * фокусируется (ближе восьми-десяти сантиметров основная камера не наводится
 * и размывает), занимает в кадре 13–16 пикселей; детектор ужимает кадр
 * в 640×640 и видит 6–8 — и не находит строку вовсе. Вдвое крупнее —
 * 13–16 в детекторе, читается. Больше по умолчанию не нужно: таблица
 * перестаёт влезать, и человеку приходится водить камерой по строкам.
 *
 * У штрих-кода приближение своё, см. [codeZoom]: от него к этикетке камера
 * переходит вместе с окном.
 */
internal const val LABEL_ZOOM = 2f

private const val ZOOM_MIN = 1f

/** Дальше сенсору уже нечего отдавать: кадр из четверти поля — это лупа над шумом. */
private const val ZOOM_MAX = 4f

/**
 * Где камера начинает видеть резко.
 *
 * @param nearestMm ближе этого, в миллиметрах, картинка размыта
 * @param view длинная сторона кадра на расстоянии в один миллиметр: во сколько раз поле зрения шире расстояния
 */
internal class CloseFocus(val nearestMm: Float, val view: Float)

/** Объектив по числам платформы; `null` — камера их не знает. */
internal fun closeFocus(nearestMm: Float, view: Float): CloseFocus? =
    if (nearestMm > 0f && view > 0f) CloseFocus(nearestMm, view) else null

/**
 * Приближение на шаге кода.
 *
 * Пачку подносят, пока код не займёт рамку. У больших матриц — айфоны Про, флагманы на Android — резкость
 * начинается сантиметров с двадцати, а рамка заполняется уже с десяти: код в ней целый, но размытый, и не читается.
 * Поэтому картинка приближена, чтобы рамка заполнялась там, где уже резко. Камере, которая видит вблизи, — своя
 * оптика или макро рядом — приближение не нужно, а остальным — не больше [CODE_ZOOM_MAX].
 *
 * @param codeWindow ширина рамки под код
 * @param width ширина картинки на экране, [height] — высота: кадр закрывает её целиком, лишнее обрезано
 */
internal fun codeZoom(lens: CloseFocus?, codeWindow: Dp, width: Dp, height: Dp): Float {
    if (lens == null) return 1f
    val seen = lens.view * minOf(1f, width / height)
    val code = codeWindow / width * CODE_FILL
    val held = CODE_WIDTH_MM / (seen * code)
    return (lens.nearestMm / held).coerceIn(1f, CODE_ZOOM_MAX)
}

/** Ширина EAN-13 обычного размера вместе с полями. */
private const val CODE_WIDTH_MM = 37f

/** Какую часть рамки код занимает, когда его держат удобно: в край рамки никто не целится. */
private const val CODE_FILL = 0.6f

/** Больше — уже лупа: пачка не помещается, и человек теряет код из виду. */
private const val CODE_ZOOM_MAX = 1.5f
