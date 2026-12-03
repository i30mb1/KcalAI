package n7.kcalai.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.cos
import n7.kcalai.model.Foil
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import n7.kcalai.model.Tilt
import n7.kcalai.model.formatGrams

/** Продукт своего блюда на карточке: название, вес и зачёркнут ли — сегодня его не было. */
data class DishCard(val name: String, val grams: Int, val removed: Boolean)

/** Сколько пузырёк блюда растёт и сжимается — в приложении и на странице одинаково. */
const val DISH_RESIZE_MS = 340

/** Сколько раскрытое блюдо ждёт без действий, прежде чем собраться обратно. */
const val DISH_RESEAL_MS = 5_000L

/** За сколько до сборки по плашке пробегает блик — предупреждение. */
const val DISH_WARN_MS = 900L

/** Пружинящий заход: карточка или карандаш чуть проскакивают место и встают. */
val DishSpring = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1.12f)

/**
 * Своё блюдо в пузырьке — одно и то же в приложении и на странице с компьютера.
 *
 * Плашка под плёнкой-голограммой, блик которой едет за наклоном телефона (на странице — за мышью), а под ней
 * стопка: это и есть продукты, лежат друг на друге со смещением в конце.
 *
 * Тап раскрывает его прямо здесь. Плашка остаётся на месте и светится — палец на том, что нажал, и видно, что
 * это одно блюдо, — а карточки из-под неё выезжают прямо под ней (в ряд или столбиком, см. [dishCards]), и от
 * плашки к ним дорисовываются линии. Растёт плавно и в высоту, и в ширину: цифры слева спокойно отъезжают, а не прыгают. Тот же тап
 * собирает: карточки уезжают обратно под плашку. Перед сборкой сам по себе ([closing]) по плёнке пробегает блик.
 *
 * @param foil какой фольгой блестит плашка
 * @param open продукты раскрытого; `null` — собрано
 * @param state раскрытие этого блюда — им пузырёк знает, когда его размер ведёт блюдо; `null` — собрано
 * @param tilt наклон для блика
 * @param onToggle тап по карточке — зачеркнуть продукт или вернуть
 * @param onEdit долгое нажатие на карточку — вес продукта; `null` — нет такого
 * @param shine сила блика: 1 — как на телефоне; на большом экране страницы та же полоса смотрится ярче
 */
@Composable
fun DishPlaque(
    name: String,
    grams: Int,
    foil: Foil,
    open: List<DishCard>?,
    closing: Boolean,
    warnMs: Int,
    state: MutableTransitionState<Boolean>?,
    tilt: State<Tilt>,
    onTap: () -> Unit,
    onToggle: (Int) -> Unit,
    onEdit: ((Int) -> Unit)? = null,
    shine: Float = 1f,
) {
    val colors = KcalTheme.colors
    val opened = open != null
    // Пока раскрытое собирается, его продукты ещё видны.
    var parts by remember { mutableStateOf(emptyList<DishCard>()) }
    if (open != null) parts = open
    val glint by animateFloatAsState(
        targetValue = if (closing) 1f else 0f,
        animationSpec = if (closing) tween(warnMs, easing = LinearEasing) else snap(),
    )

    // Раскрытое не влезло на экран — лента доезжает ровно настолько, чтобы его было видно; влезло — не
    // двигается вовсе: лента целиком не прокручивается, и шапка не сворачивается.
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(opened) {
        if (!opened) return@LaunchedEffect
        delay(DISH_RESIZE_MS.toLong())
        reveal.bringIntoView()
    }

    // Размер ведёт само раскрытие — одной долей [grow]; карточки едут каждая своей долей, чуть друг за другом.
    val closed = remember { MutableTransitionState(false) }
    val transition = rememberTransition(state ?: closed, label = "dish")
    val grow by transition.animateFloat({ tween(DISH_RESIZE_MS, easing = FastOutSlowInEasing) }, label = "grow") { if (it) 1f else 0f }
    val count = parts.size
    val cards = List(count) { index ->
        transition.animateFloat(
            transitionSpec = {
                if (targetState) tween(PART_MS, delayMillis = index * PART_STAGGER, easing = DishSpring)
                else tween(PART_CLOSE_MS, delayMillis = (count - 1 - index) * CLOSE_STAGGER, easing = FastOutSlowInEasing)
            },
            label = "card",
        ) { if (it) 1f else 0f }
    }
    val rails by transition.animateFloat(
        transitionSpec = { if (targetState) tween(LINE_MS, delayMillis = LINE_DELAY, easing = FastOutSlowInEasing) else tween(LINE_CLOSE_MS) },
        label = "rails",
    ) { if (it) 1f else 0f }
    val unfolded = transition.currentState || transition.targetState
    val cardColor = colors.chipOnBubble.compositeOver(colors.bubble)
    val railColor = colors.onBubble.copy(alpha = LINE_ALPHA)
    val geometry = remember { RailGeometry() }

    Layout(
        modifier = Modifier
            .bringIntoViewRequester(reveal)
            .drawBehind { if (unfolded) drawRails(geometry, rails, railColor) },
        content = {
            SealedDish(name, grams, foil, opened, tilt, shine, glint = { glint }, onTap)
            if (unfolded) {
                parts.forEachIndexed { index, part ->
                    key(index) {
                        PartCard(
                            part = part,
                            progress = { cards[index].value },
                            background = cardColor,
                            // Последний не зачёркивается: убрать всё — это удалить запись.
                            last = !part.removed && parts.count { !it.removed } == 1,
                            onToggle = { onToggle(index) },
                            onEdit = onEdit?.let { edit -> { edit(index) } },
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val sealed = measurables[0].measure(constraints.copy(minWidth = 0))
        val stepX = STACK_STEP.roundToPx()
        val stepY = STACK_DROP.roundToPx()
        val plaqueBottom = sealed.height - stepY * 2
        val gap = CARD_GAP.roundToPx()
        val cardMeasurables = measurables.drop(1)
        val indent = (RAIL_STUB + RAIL_BRANCH).roundToPx()
        val plan = dishCards(
            natural = cardMeasurables.map { it.maxIntrinsicWidth(Constraints.Infinity) },
            room = constraints.maxWidth,
            gap = gap,
            indent = indent,
        )
        val placed = ArrayList<Placeable>(cardMeasurables.size)
        val slots = ArrayList<IntOffset>(cardMeasurables.size)
        val cardTop = plaqueBottom + RAIL_GAP.roundToPx()
        var x = if (plan.inRow) 0 else indent
        var y = cardTop
        var openWidth = sealed.width
        var openHeight = sealed.height
        plan.widths.forEachIndexed { i, width ->
            val card = cardMeasurables[i].measure(Constraints.fixedWidth(width))
            placed += card
            slots += IntOffset(x, y)
            openWidth = maxOf(openWidth, x + width)
            openHeight = maxOf(openHeight, y + card.height)
            if (plan.inRow) x += width + gap else y += card.height + gap
        }
        val width = lerp(sealed.width, openWidth, grow)
        val height = lerp(sealed.height, openHeight, grow)

        // Линии: в ряд — от плашки вниз, вдоль ряда и к каждой; столбиком — ствол вниз и отвод к каждой.
        geometry.inRow = plan.inRow
        geometry.stubX = RAIL_STUB.toPx()
        geometry.top = plaqueBottom.toFloat()
        geometry.railY = plaqueBottom + RAIL_GAP.toPx() / 2
        geometry.cardTop = cardTop.toFloat()
        geometry.cardLeft = indent.toFloat()
        geometry.centers = if (plan.inRow) {
            placed.indices.map { slots[it].x + placed[it].width / 2f }
        } else {
            placed.indices.map { slots[it].y + placed[it].height / 2f }
        }

        layout(width, height) {
            // Карточки — под плашкой: из-под неё они и выезжают, со своего места в стопке.
            placed.forEachIndexed { i, card ->
                val p = cards.getOrNull(i)?.value ?: 0f
                val k = minOf(i + 1, 2)
                card.place(lerp(stepX * k, slots[i].x, p), lerp(stepY * k, slots[i].y, p))
            }
            sealed.place(0, 0)
        }
    }
}

/** Где идут линии от плашки к карточкам — замеряется при раскладке, рисуется под ней. */
private class RailGeometry {
    /** Карточки в ряд; `false` — столбиком, и [centers] — их середины по высоте. */
    var inRow = true
    var stubX = 0f
    var top = 0f
    var railY = 0f
    var cardTop = 0f
    var cardLeft = 0f
    var centers: List<Float> = emptyList()
}

/**
 * Линии от плашки к карточкам. В ряд — ствол вниз, перекладина вдоль ряда и короткие отводы к каждой;
 * перекладина дорисовывается от ствола в обе стороны по [progress]. Столбиком — ствол до последней карточки и
 * отвод к каждой, дорисовываются сверху вниз.
 */
private fun DrawScope.drawRails(geometry: RailGeometry, progress: Float, color: Color) {
    if (progress <= 0f || geometry.centers.isEmpty()) return
    val width = LINE_WIDTH.toPx()
    val x0 = geometry.stubX
    if (!geometry.inRow) {
        val bottom = geometry.centers.max()
        clipRect(top = geometry.top - width, bottom = geometry.top + (bottom - geometry.top) * progress + width) {
            drawLine(color, Offset(x0, geometry.top), Offset(x0, bottom), width, cap = StrokeCap.Round)
            geometry.centers.forEach { y -> drawLine(color, Offset(x0, y), Offset(geometry.cardLeft, y), width, cap = StrokeCap.Round) }
        }
        return
    }
    val left = minOf(x0, geometry.centers.min())
    val right = maxOf(x0, geometry.centers.max())
    clipRect(left = x0 - (x0 - left) * progress - width, right = x0 + (right - x0) * progress + width) {
        drawLine(color, Offset(x0, geometry.top), Offset(x0, geometry.railY), width, cap = StrokeCap.Round)
        drawLine(color, Offset(left, geometry.railY), Offset(right, geometry.railY), width, cap = StrokeCap.Round)
        geometry.centers.forEach { x -> drawLine(color, Offset(x, geometry.railY), Offset(x, geometry.cardTop), width, cap = StrokeCap.Round) }
    }
}

private fun lerp(from: Int, to: Int, fraction: Float): Int = (from + (to - from) * fraction).roundToInt()

/** Плашка блюда и стопка под ней. Раскрыли — карточки стопки гаснут: вместо них выезжают сами продукты. */
@Composable
private fun SealedDish(name: String, grams: Int, foil: Foil, opened: Boolean, tilt: State<Tilt>, shine: Float, glint: () -> Float, onTap: () -> Unit) {
    val colors = KcalTheme.colors
    val shape = RoundedCornerShape(KcalShapes.chip)
    val darkBubble = colors.bubble.luminance() < 0.5f
    val away by animateFloatAsState(if (opened) 1f else 0f, tween(STACK_MS, easing = FastOutSlowInEasing))
    // Верхняя плашка непрозрачная, иначе нижние просвечивали бы сквозь неё.
    val layer = { share: Float -> colors.chipOnBubble.copy(alpha = colors.chipOnBubble.alpha * share).compositeOver(colors.bubble) }

    Box(
        Modifier
            .padding(end = STACK_STEP * 2, bottom = STACK_DROP * 2)
            // Объём: плашка со стопкой сама наклоняется за телефоном.
            .graphicsLayer {
                if (foil == Foil.TILT) {
                    val t = tilt.value
                    rotationX = -t.y * TILT_DEG_X
                    rotationY = t.x * TILT_DEG_Y
                    cameraDistance = TILT_CAMERA * density
                }
            }
    ) {
        listOf(2 to 0.35f, 1 to 0.62f).forEach { (step, share) ->
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        translationX = (STACK_STEP * step).toPx()
                        translationY = (STACK_DROP * step).toPx()
                        alpha = 1f - away
                    }
                    .clip(shape)
                    .background(layer(share))
            )
        }
        KcalChip(
            onClick = onTap,
            background = layer(1f),
            modifier = Modifier.dishFilm(
                foil = foil,
                tilt = tilt,
                shape = shape,
                rim = colors.onBubble.copy(alpha = RIM_ALPHA),
                blend = if (darkBubble) BlendMode.Screen else BlendMode.Multiply,
                strength = shine,
                glint = glint,
            ),
        ) {
            Text(
                name,
                style = KcalTheme.type.chip,
                color = colors.onBubble,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).stamped(foil, tilt, colors.onBubble, glint),
            )
            ChipNumbers("· ${formatGrams(grams)}", colors.onBubble2)
        }
    }
}

/**
 * Продукт раскрытого блюда — карточкой: название в одну строку (длинное — с многоточием), под ним граммы. Тап
 * зачёркивает продукт — сегодня его не было — и возвращает; зачёркнутый бледный. Долгое нажатие — вес
 * продукта, где это есть. Последний не зачёркивается — карточка вздрагивает.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PartCard(part: DishCard, progress: () -> Float, background: Color, last: Boolean, onToggle: () -> Unit, onEdit: (() -> Unit)?) {
    val colors = KcalTheme.colors
    val strike = if (part.removed) TextDecoration.LineThrough else null
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Column(
        Modifier
            .graphicsLayer {
                // Проявляется быстрее, чем доезжает: из-под плашки сразу видно, что едет.
                alpha = (progress() * 2f).coerceIn(0f, 1f) * if (part.removed) REMOVED_ALPHA else 1f
                translationX = shake.value * density
            }
            .clip(RoundedCornerShape(KcalShapes.chip))
            .background(background)
            .combinedClickable(
                onClickLabel = if (part.removed) "Вернуть" else "Зачеркнуть",
                onLongClickLabel = onEdit?.let { "Вес продукта" },
                onLongClick = onEdit,
                onClick = {
                    if (last) {
                        scope.launch {
                            shake.animateTo(0f, keyframes { durationMillis = SHAKE_MS; -4f at 60; 3f at 140; -2f at 200 })
                        }
                    } else {
                        onToggle()
                    }
                },
            )
            .padding(horizontal = CARD_PADDING_H, vertical = CARD_PADDING_V),
    ) {
        Text(
            part.name,
            style = KcalTheme.type.chip.copy(textDecoration = strike),
            color = colors.onBubble,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(formatGrams(part.grams), style = KcalTheme.type.time, color = colors.onBubble2, maxLines = 1)
    }
}

/**
 * Плёнка блюда — фольга [foil] поверх плашки, её блик едет за наклоном. Плашка обрезается по своей форме,
 * поэтому блик не выходит за скруглённые углы. Наклон читается только при рисовании: повернули — плашка
 * перерисовывается, а не пересобирается.
 *
 * @param blend как фольга ложится на плашку: на тёмной — светлит, на светлой — красит
 * @param glint от 0 до 1 — по плёнке пробегает блик: фольга проезжает и ярче, а в конце — там же, где была
 */
private fun Modifier.dishFilm(foil: Foil, tilt: State<Tilt>, shape: Shape, rim: Color, blend: BlendMode, strength: Float, glint: () -> Float): Modifier =
    this
        .clip(shape)
        // Своим слоем: смешение — с плашкой, а не со всем, что под ней.
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val t = tilt.value
            val sweep = glint()
            val g = sin(sweep * PI.toFloat())
            when (foil) {
                Foil.BAND -> drawBand(t, g, FILM_ALPHA * strength, blend)
                Foil.SPARKLE -> {
                    drawBand(t, g, SPARKLE_BAND_ALPHA * strength, blend)
                    drawSparkles(t, g, strength, blend)
                }
                Foil.PEARL -> drawPearl(t, g, strength, blend)
                Foil.ETCHED -> {
                    drawBand(t, g, ETCHED_BAND_ALPHA * strength, blend)
                    drawHatch(t, g, strength, blend)
                }
                // Блестят буквы — это рисует сама надпись, см. [stamped].
                Foil.STAMP -> Unit
                Foil.TILT -> {
                    drawBand(t, g, TILT_BAND_ALPHA * strength, blend)
                    drawGlare(t, sweep, strength)
                }
            }
            drawOutline(shape.createOutline(size, layoutDirection, this), if (foil == Foil.STAMP) GOLD_RIM else rim, style = Stroke(RIM.toPx()))
        }

/** Насколько полоса сдвинута наклоном и бликом — в долях её длины. */
private fun bandAlong(t: Tilt, g: Float): Float = (t.x * 0.8f + t.y * 0.4f) * 0.3f - g * 0.35f

/** Радужная полоса по диагонали; [mirror] — едет навстречу: вторая сетка штрихов гравировки. */
private fun DrawScope.bandBrush(t: Tilt, g: Float, mirror: Boolean = false): Brush {
    val span = hypot(size.width, size.height) * SPAN
    val along = bandAlong(t, g) * span * (if (mirror) -1f else 1f)
    val center = Offset(size.width / 2, size.height / 2) + BAND * along
    return Brush.linearGradient(
        0.30f to Color.Transparent,
        0.40f to FILM_COLORS[0],
        0.46f to FILM_COLORS[1],
        0.52f to FILM_COLORS[2],
        0.58f to FILM_COLORS[3],
        0.68f to Color.Transparent,
        start = center - BAND * (span / 2),
        end = center + BAND * (span / 2),
    )
}

private fun DrawScope.drawBand(t: Tilt, g: Float, alpha: Float, blend: BlendMode) {
    drawRect(bandBrush(t, g), alpha = (alpha * (1f + 0.7f * g)).coerceAtMost(1f), blendMode = blend)
}

/**
 * Искры: блёстки по сетке со сдвигом, у каждой своя фаза — на повороте одни вспыхивают, другие гаснут.
 * Цвет — радуга поперёк плашки, чуть сдвинутая наклоном.
 */
private fun DrawScope.drawSparkles(t: Tilt, g: Float, strength: Float, blend: BlendMode) {
    val step = SPARK_STEP.toPx()
    val radius = SPARK_RADIUS.toPx()
    val cols = (size.width / step).toInt() + 1
    val rows = (size.height / step).toInt() + 1
    for (i in 0..cols) {
        for (j in 0..rows) {
            val x = (i + 0.5f + (noise(i, j, 1) - 0.5f) * 0.9f) * step
            val y = (j + 0.5f + (noise(i, j, 2) - 0.5f) * 0.9f) * step
            val wave = sin(noise(i, j, 3) * 2f * PI.toFloat() + t.x * 4f + t.y * 3f + g * 6f).coerceAtLeast(0f)
            val spark = wave * wave * wave
            if (spark < 0.04f) continue
            val color = rainbow(x / size.width + t.x * 0.3f + noise(i, j, 4) * 0.3f)
            drawCircle(color, radius * (0.6f + 0.7f * spark), Offset(x, y), alpha = (spark * strength * (1f + 0.5f * g)).coerceAtMost(1f), blendMode = blend)
        }
    }
}

/** Перламутр: мягкие пятна пяти оттенков ходят по кругу за наклоном — перелив по всей плашке, без полосы. */
private fun DrawScope.drawPearl(t: Tilt, g: Float, strength: Float, blend: BlendMode) {
    val radius = maxOf(size.width, size.height) * PEARL_RADIUS
    val alpha = (PEARL_ALPHA * strength * (1f + 0.6f * g)).coerceAtMost(1f)
    PEARL_COLORS.forEachIndexed { k, color ->
        val angle = k * 2f * PI.toFloat() / PEARL_COLORS.size + t.x * 1.2f + t.y * 0.7f + g * 3f
        val center = Offset(size.width * (0.5f + cos(angle) * 0.35f), size.height * (0.5f + sin(angle) * 0.8f))
        drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center, alpha = alpha, blendMode = blend)
    }
}

/** Гравировка: полоса проступает тонкими штрихами двух наклонов, сетки едут навстречу — на сгибе муар. */
private fun DrawScope.drawHatch(t: Tilt, g: Float, strength: Float, blend: BlendMode) {
    val spacing = HATCH_STEP.toPx()
    val width = HATCH_WIDTH.toPx()
    val reach = hypot(size.width, size.height)
    val lines = (reach / spacing).toInt() + 1
    val alpha = (HATCH_ALPHA * strength * (1f + 0.7f * g)).coerceAtMost(1f)
    val center = Offset(size.width / 2, size.height / 2)
    listOf(-HATCH_ANGLE to false, HATCH_ANGLE to true).forEach { (degrees, mirror) ->
        val a = degrees * PI.toFloat() / 180f
        val along = Offset(cos(a), sin(a))
        val across = Offset(-along.y, along.x)
        val brush = bandBrush(t, g, mirror)
        for (k in -lines..lines) {
            val c = center + across * (k * spacing)
            drawLine(brush, c - along * reach, c + along * reach, width, alpha = alpha, blendMode = blend)
        }
    }
}

/** Блик объёма: светлое пятно за наклоном; пробегающий блик ведёт его через всю плашку. */
private fun DrawScope.drawGlare(t: Tilt, sweep: Float, strength: Float) {
    val center = if (sweep > 0f) {
        Offset(size.width * (-0.3f + sweep * 1.6f), size.height / 2)
    } else {
        Offset(size.width * (0.5f + t.x * 0.55f), size.height * (0.5f + t.y * 0.7f))
    }
    val radius = maxOf(size.width, size.height) * GLARE_RADIUS
    val alpha = ((if (sweep > 0f) 0.95f else GLARE_ALPHA) * strength).coerceAtMost(1f)
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = alpha), Color.White.copy(alpha = 0f)), center, radius), radius, center)
}

/**
 * Тиснение: буквы фольгой — цвет надписи [base], по ней за наклоном проходит золотой отлив. У прочей фольги
 * надпись обычная.
 */
private fun Modifier.stamped(foil: Foil, tilt: State<Tilt>, base: Color, glint: () -> Float): Modifier {
    if (foil != Foil.STAMP) return this
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val t = tilt.value
            val g = sin(glint() * PI.toFloat())
            val span = size.width * 2f
            val cx = size.width * (0.5f - (t.x * 0.8f + t.y * 0.4f) * 0.6f + (g * 1.2f))
            val brush = Brush.linearGradient(
                0.30f to base,
                0.42f to GOLD_DARK,
                0.50f to GOLD_LIGHT,
                0.58f to GOLD_DARK,
                0.70f to base,
                start = Offset(cx - span / 2, 0f),
                end = Offset(cx + span / 2, size.height * 0.3f),
            )
            // Только по буквам: золото ложится туда, где уже нарисована надпись.
            drawRect(brush, blendMode = BlendMode.SrcIn)
        }
}

/**
 * Выбор фольги в правке блюда: ряд живых образцов — каждый блестит за наклоном, как плашка в ленте. Тап
 * выбирает; выбранный обведён и пробегает бликом.
 */
@Composable
fun FoilPicker(selected: Foil, tilt: State<Tilt>, onPick: (Foil) -> Unit, modifier: Modifier = Modifier) {
    val colors = KcalTheme.colors
    val shape = RoundedCornerShape(KcalShapes.chip)
    val darkBubble = colors.bubble.luminance() < 0.5f
    val plaque = colors.chipOnBubble.compositeOver(colors.bubble)
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(SWATCH_GAP)) {
        Foil.entries.forEach { foil ->
            val chosen = foil == selected
            val glint = remember { Animatable(0f) }
            LaunchedEffect(chosen) {
                if (!chosen) return@LaunchedEffect
                glint.snapTo(0f)
                glint.animateTo(1f, tween(DISH_WARN_MS.toInt(), easing = LinearEasing))
                glint.snapTo(0f)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(SWATCH_HEIGHT)
                    .graphicsLayer {
                        if (foil == Foil.TILT) {
                            val t = tilt.value
                            rotationX = -t.y * TILT_DEG_X
                            rotationY = t.x * TILT_DEG_Y
                            cameraDistance = TILT_CAMERA * density
                        }
                    }
                    .then(if (chosen) Modifier.border(SWATCH_RING, colors.text, shape) else Modifier)
                    .padding(if (chosen) SWATCH_RING + 1.dp else 0.dp)
                    .clip(shape)
                    .background(plaque)
                    .dishFilm(
                        foil = foil,
                        tilt = tilt,
                        shape = shape,
                        rim = colors.onBubble.copy(alpha = RIM_ALPHA),
                        blend = if (darkBubble) BlendMode.Screen else BlendMode.Multiply,
                        strength = 1f,
                        glint = { glint.value },
                    )
                    .selectable(selected = chosen, role = Role.RadioButton, onClick = { onPick(foil) })
                    .semantics { contentDescription = foil.title },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Аа",
                    style = KcalTheme.type.chip,
                    color = colors.onBubble,
                    maxLines = 1,
                    modifier = Modifier.stamped(foil, tilt, colors.onBubble, glint = { glint.value }),
                )
            }
        }
    }
}

/** Имя фольги для чтения с экрана: образцы без подписей, их видно. */
private val Foil.title: String
    get() = when (this) {
        Foil.BAND -> "Полоса"
        Foil.SPARKLE -> "Искры"
        Foil.PEARL -> "Перламутр"
        Foil.ETCHED -> "Гравировка"
        Foil.STAMP -> "Тиснение"
        Foil.TILT -> "Объём"
    }

/** Цвет радуги плёнки в доле [p] — по кругу. */
private fun rainbow(p: Float): Color {
    val n = FILM_COLORS.size
    val x = ((p % 1f) + 1f) % 1f * n
    val i = x.toInt() % n
    return androidx.compose.ui.graphics.lerp(FILM_COLORS[i], FILM_COLORS[(i + 1) % n], x - x.toInt())
}

/** Псевдослучайное от 0 до 1 по клетке — у каждой блёстки своё место и фаза, одинаковые на каждом кадре. */
private fun noise(i: Int, j: Int, k: Int): Float {
    var n = i * 374_761_393 + j * 668_265_263 + k * 1_274_126_177
    n = (n xor (n ushr 13)) * 1_274_126_177
    return ((n xor (n ushr 16)) and 0xFFFF) / 65_535f
}

/** Как лягут карточки раскрытого блюда: [inRow] — рядом, иначе столбиком; [widths] — ширина каждой. */
internal data class DishCards(val inRow: Boolean, val widths: List<Int>)

/**
 * Раскладка карточек раскрытого блюда под плашкой.
 *
 * Влезают целиком — в ряд, каждая своей ширины. Нет — столбиком, веточкой от плашки: каждой достаётся вся
 * ширина за отступом [indent], и название читается, а не режется до пары букв, как в ужатом ряду. Шире места
 * — по месту, с многоточием.
 *
 * @param natural ширина каждой карточки целиком
 * @param room ширина под плашкой
 */
internal fun dishCards(natural: List<Int>, room: Int, gap: Int, indent: Int): DishCards {
    if (natural.sum() + gap * (natural.size - 1).coerceAtLeast(0) <= room) return DishCards(inRow = true, widths = natural)
    return DishCards(inRow = false, widths = natural.map { minOf(it, (room - indent).coerceAtLeast(0)) })
}

private const val STACK_MS = 250
private const val PART_MS = 460
private const val PART_STAGGER = 50
private const val PART_CLOSE_MS = 300
private const val CLOSE_STAGGER = 30
private const val LINE_MS = 220
private const val LINE_DELAY = 260
private const val LINE_CLOSE_MS = 120
private const val LINE_ALPHA = 0.34f
private const val REMOVED_ALPHA = 0.42f
private const val SHAKE_MS = 260

/** От низа плашки до карточек: здесь идёт перекладина линий. */
private val RAIL_GAP = 14.dp
/** Ствол линий — под началом названия на плашке. */
private val RAIL_STUB = 16.dp
private val CARD_GAP = 6.dp
/** Столбиком — отвод от ствола до карточки. */
private val RAIL_BRANCH = 12.dp
private val CARD_PADDING_H = 10.dp
private val CARD_PADDING_V = 6.dp
private val LINE_WIDTH = 1.5.dp

/** Смещение плашек стопки — на шаг вправо и вниз. */
private val STACK_STEP = 4.dp
private val STACK_DROP = 3.dp
private const val RIM_ALPHA = 0.16f

/** Направление полосы плёнки — вниз-вправо, как блик от света сверху. */
private val BAND = Offset(0.883f, 0.469f)

/** Длина градиента плёнки в диагоналях плашки: полоса уже плашки и успевает уехать за край. */
private const val SPAN = 2.6f
private const val FILM_ALPHA = 0.55f
private val RIM = 1.dp

private val FILM_COLORS = listOf(Color(0xFFF877B8), Color(0xFFFBD76A), Color(0xFF67E4A6), Color(0xFF6EBEF7), Color(0xFFB98CF5))

private const val SPARKLE_BAND_ALPHA = 0.22f
private val SPARK_STEP = 6.dp
private val SPARK_RADIUS = 1.2.dp

private val PEARL_COLORS = listOf(Color(0xFFF7B8D8), Color(0xFFFCE7A8), Color(0xFFB8F0D4), Color(0xFFB9DDFB), Color(0xFFDCC8F8))
private const val PEARL_RADIUS = 0.6f
private const val PEARL_ALPHA = 0.75f

private const val ETCHED_BAND_ALPHA = 0.18f
private const val HATCH_ALPHA = 0.9f
private const val HATCH_ANGLE = 30f
private val HATCH_STEP = 3.5.dp
private val HATCH_WIDTH = 1.dp

private const val TILT_BAND_ALPHA = 0.3f
private const val TILT_DEG_X = 9f
private const val TILT_DEG_Y = 12f
private const val TILT_CAMERA = 12f
private const val GLARE_RADIUS = 0.55f
private const val GLARE_ALPHA = 0.6f

private val GOLD_DARK = Color(0xFFA67C2A)
private val GOLD_LIGHT = Color(0xFFF6E3A0)
private val GOLD_RIM = Color(0x73A67C2A)

private val SWATCH_HEIGHT = 44.dp
private val SWATCH_GAP = 6.dp
private val SWATCH_RING = 2.dp
