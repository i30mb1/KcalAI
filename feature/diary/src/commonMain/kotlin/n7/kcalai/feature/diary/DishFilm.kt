package n7.kcalai.feature.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.hypot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import n7.kcalai.model.Tilt

/**
 * Наклон телефона потоком — для блика на плёнке блюда. Платформа даёт его из датчика силы тяжести через
 * общий [n7.kcalai.model.TiltFilter]; пустой поток — датчика нет, и блик просто стоит.
 */
val LocalTilt = staticCompositionLocalOf<Flow<Tilt>> { emptyFlow() }

/** Наклон, пока экран на глазах: в фоне датчик не слушается. */
@Composable
internal fun rememberTilt(): State<Tilt> = LocalTilt.current.collectAsStateWithLifecycle(Tilt.FLAT)

/** Сколько снимается плёнка с плашки блюда — столько модель экрана ждёт, прежде чем раскрыть его. */
internal const val UNSEAL_MS = 450

/**
 * Плёнка блюда — голограмма: тонкая радужная полоса едет по плашке за наклоном телефона, по краю светлый кант.
 * Плашка обрезается по своей форме, поэтому блик не выходит за скруглённые углы.
 *
 * Наклон читается только при рисовании: телефон повернули — плашка перерисовывается, а не пересобирается.
 *
 * @param blend как полоса ложится на плашку: на тёмной — светлит, на светлой — красит
 * @param peel от 0 до 1 — плёнку снимают: она уезжает вбок и гаснет
 */
internal fun Modifier.dishFilm(tilt: State<Tilt>, shape: Shape, rim: Color, blend: BlendMode, peel: () -> Float): Modifier =
    this
        .clip(shape)
        // Своим слоем: смешение — с плашкой, а не со всем, что под ней.
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val off = peel()
            if (off >= 1f) return@drawWithContent
            val t = tilt.value
            val span = hypot(size.width, size.height) * SPAN
            val along = (t.x * 0.8f + t.y * 0.4f) * span * 0.3f
            val center = Offset(size.width / 2, size.height / 2) + BAND * along
            val brush = Brush.linearGradient(
                0.30f to Color.Transparent,
                0.40f to Color(0xFFF877B8),
                0.46f to Color(0xFFFBD76A),
                0.52f to Color(0xFF67E4A6),
                0.58f to Color(0xFF6EBEF7),
                0.68f to Color.Transparent,
                start = center - BAND * (span / 2),
                end = center + BAND * (span / 2),
            )
            translate(left = size.width * 1.05f * off, top = -size.height * 0.12f * off) {
                drawRect(brush, alpha = FILM_ALPHA * (1f - off), blendMode = blend)
            }
            drawOutline(shape.createOutline(size, layoutDirection, this), rim, alpha = 1f - off, style = Stroke(RIM.toPx()))
        }

/** Направление полосы — вниз-вправо, как блик на плёнке от света сверху. */
private val BAND = Offset(0.883f, 0.469f)

/** Длина градиента в диагоналях плашки: полоса уже плашки и успевает уехать за край. */
private const val SPAN = 2.6f
private const val FILM_ALPHA = 0.55f
private val RIM = 1.dp
