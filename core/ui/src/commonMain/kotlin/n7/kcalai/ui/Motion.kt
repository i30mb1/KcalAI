package n7.kcalai.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * Пружина появления: лёгкий перелёт и быстрое успокоение.
 *
 * Одна на все реплики и чипсы намеренно — два разных характера движения на одном
 * экране читались бы как два разных приложения.
 */
val PopSpring: SpringSpec<Float> = spring(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = Spring.StiffnessMedium,
)

/**
 * Как меняется размер — один темп на всех. В шите часто одно складывается, пока другое раскрывается:
 * разойдись они в темпе, шит проскакивал бы свою высоту и возвращался.
 */
val Resize: TweenSpec<IntSize> = tween<IntSize>(durationMillis = 260, easing = FastOutSlowInEasing)

/**
 * Кусок экрана, который появляется и уходит, раздвигая соседей плавно.
 *
 * Голый `if` вокруг строки сдвигает всё под ней за один кадр — это и есть «экран прыгнул».
 * Отступ до соседа — внутри [content]: `spacedBy` снаружи добавил бы свой зазор рывком.
 */
@Composable
fun Unfold(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(Resize, expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(Resize, shrinkTowards = Alignment.Top) + fadeOut(),
    ) { content() }
}

/** То же для куска, который рисует [value]: уходя, он показывает последнее, что в нём было, а не пустоту. */
@Composable
fun <T : Any> Unfold(value: T?, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    var last by remember { mutableStateOf(value) }
    if (value != null) last = value
    Unfold(visible = value != null, modifier = modifier) { last?.let { content(it) } }
}

/**
 * Одно сменяет другое на том же месте: старое быстро гаснет, новое проявляется следом. Разом они
 * ложились бы текстом на текст.
 */
val SwapIn: EnterTransition = fadeIn(tween(durationMillis = 180, delayMillis = 70))
val SwapOut: ExitTransition = fadeOut(tween(durationMillis = 90))

/** Смена содержимого шита: страницы разного роста, и шит дорастает до новой плавно. */
fun swapPages(): ContentTransform =
    ContentTransform(SwapIn, SwapOut, sizeTransform = SizeTransform { _, _ -> Resize })

/**
 * Пружинный вход: элемент вырастает из точки [origin], поднимаясь на [lift].
 *
 * Только вход. Уход анимировать нельзя: уходящий элемент дорисовывает старые
 * данные, и на дне ленты это оборачивается репликой с прошлым запросом.
 *
 * [enabled] читается один раз, при первом появлении: элемент, который встал
 * на экран без анимации, не должен подпрыгнуть задним числом, когда условие
 * поменялось.
 */
@Composable
fun Modifier.popIn(
    origin: TransformOrigin = TransformOrigin.Center,
    lift: Dp = 0.dp,
    enabled: Boolean = true,
): Modifier {
    val animate = remember { enabled }
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animate) progress.animateTo(1f, PopSpring)
    }
    if (!animate) return this

    val liftPx = with(LocalDensity.current) { lift.toPx() }
    return graphicsLayer {
        val p = progress.value
        val scale = 0.85f + 0.15f * p
        scaleX = scale
        scaleY = scale
        alpha = p.coerceIn(0f, 1f)
        translationY = liftPx * (1f - p)
        transformOrigin = origin
    }
}
