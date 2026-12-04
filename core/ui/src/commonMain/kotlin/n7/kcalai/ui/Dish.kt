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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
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
 * @param open продукты раскрытого; `null` — собрано
 * @param state раскрытие этого блюда — им пузырёк знает, когда его размер ведёт блюдо; `null` — собрано
 * @param tilt наклон для блика
 * @param onToggle тап по карточке — зачеркнуть продукт или вернуть
 * @param onEdit долгое нажатие на карточку — вес продукта; `null` — нет такого
 * @param shine сила блика: 1 — как на телефоне; на большом экране страницы та же полоса смотрится ярче
 * @param onPen карандаш справа от плашки раскрытого — правка всего блюда; `null` — карандаша нет
 */
@Composable
fun DishPlaque(
    name: String,
    grams: Int,
    open: List<DishCard>?,
    closing: Boolean,
    warnMs: Int,
    state: MutableTransitionState<Boolean>?,
    tilt: State<Tilt>,
    onTap: () -> Unit,
    onToggle: (Int) -> Unit,
    onEdit: ((Int) -> Unit)? = null,
    shine: Float = 1f,
    onPen: (() -> Unit)? = null,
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
    // Карандаш — у самой плашки: правит то, рядом с чем стоит. Место под ним растёт той же долей, что и блюдо,
    // и входит в его размер: у времени он появлялся в строке БЖУ, и пузырёк, меряющий ширину по содержимому,
    // расширялся под него в первом же кадре. Уходящий — с последним обработчиком.
    val penShown = opened && onPen != null
    var penAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    if (penShown) penAction = onPen
    val pen by animateFloatAsState(if (penShown) 1f else 0f, tween(DISH_RESIZE_MS, easing = FastOutSlowInEasing))
    val penComposed = penAction != null && (penShown || pen > 0f)
    val cardColor = colors.chipOnBubble.compositeOver(colors.bubble)
    val railColor = colors.onBubble.copy(alpha = LINE_ALPHA)
    val geometry = remember { RailGeometry() }

    Layout(
        modifier = Modifier
            .bringIntoViewRequester(reveal)
            .drawBehind { if (unfolded) drawRails(geometry, rails, railColor) },
        content = {
            SealedDish(name, grams, opened, tilt, shine, glint = { glint }, onTap)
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
            if (penComposed) Pen(progress = { pen }, onClick = { penAction?.invoke() })
        },
        measurePolicy = object : MeasurePolicy {
            // Пузырёк прошлого дня меряет ширину по содержимому. Без своего ответа блюдо мерилось бы при
            // бесконечной ширине — карточки там всегда «влезают в ряд», — и пузырёк раздувался под ряд, а на
            // кадрах роста карточки перескакивали из столбика в ряд и обратно. Отвечает — сколько нужно, чтобы
            // все названия были целиком, той же долей роста, что и сам размер.
            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
                openIntrinsic(measurables) { it.maxIntrinsicWidth(height) }

            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
                openIntrinsic(measurables) { it.minIntrinsicWidth(height) }

            private fun IntrinsicMeasureScope.openIntrinsic(measurables: List<IntrinsicMeasurable>, plaque: (IntrinsicMeasurable) -> Int): Int {
                val sealed = plaque(measurables[0])
                val need = dishCardsWidth(
                    natural = measurables.subList(1, 1 + cardsIn(measurables)).map { it.maxIntrinsicWidth(Constraints.Infinity) },
                    gap = CARD_GAP.roundToPx(),
                    indent = (RAIL_STUB + RAIL_BRANCH).roundToPx(),
                )
                val penWidth = if (hasPen(measurables)) measurables.last().maxIntrinsicWidth(Constraints.Infinity) else 0
                return maxOf(lerp(sealed, maxOf(sealed, need), grow), sealed + (penWidth * pen).roundToInt())
            }

            /** Карточки — следом за плашкой, карандаш — последним. */
            private fun cardsIn(measurables: List<IntrinsicMeasurable>) = measurables.size - 1 - if (hasPen(measurables)) 1 else 0

            private fun hasPen(measurables: List<IntrinsicMeasurable>) = penComposed && measurables.size > 1

            override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
                val sealed = measurables[0].measure(constraints.copy(minWidth = 0))
                val stepX = STACK_STEP.roundToPx()
                val stepY = STACK_DROP.roundToPx()
                val plaqueBottom = sealed.height - stepY * 2
                val gap = CARD_GAP.roundToPx()
                val penPlaceable = if (hasPen(measurables)) measurables.last().measure(Constraints()) else null
                val cardMeasurables = measurables.subList(1, 1 + cardsIn(measurables))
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
                // Карандаш — справа от плашки, по её середине; стопка под ней на это время гаснет.
                val penWidth = penPlaceable?.let { (it.width * pen).roundToInt() } ?: 0
                val width = maxOf(lerp(sealed.width, openWidth, grow), sealed.width + penWidth).coerceAtMost(constraints.maxWidth)
                // Карточки — под плашкой: из-под неё они и выезжают, со своего места в стопке. Вниз — без
                // проскока: пружинили бы ниже своего места, на строку под блюдом.
                val spots = placed.indices.map { i ->
                    val p = cards.getOrNull(i)?.value ?: 0f
                    val k = minOf(i + 1, 2)
                    IntOffset(lerp(stepX * k, slots[i].x, p), lerp(stepY * k, slots[i].y, p.coerceAtMost(1f)))
                }
                // Высота — по самим карточкам, кадр в кадр: растя своим ходом, пузырёк отставал от них, и
                // карточка на миг ложилась поверх строки под блюдом.
                val height = (placed.indices.maxOfOrNull { spots[it].y + placed[it].height } ?: 0)
                    .coerceIn(sealed.height, openHeight)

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

                return layout(width, height) {
                    placed.forEachIndexed { i, card -> card.place(spots[i]) }
                    penPlaceable?.place(sealed.width, (plaqueBottom - penPlaceable.height) / 2)
                    sealed.place(0, 0)
                }
            }
        },
    )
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
private fun SealedDish(name: String, grams: Int, opened: Boolean, tilt: State<Tilt>, shine: Float, glint: () -> Float, onTap: () -> Unit) {
    val colors = KcalTheme.colors
    val shape = RoundedCornerShape(KcalShapes.chip)
    val darkBubble = colors.bubble.luminance() < 0.5f
    val away by animateFloatAsState(if (opened) 1f else 0f, tween(STACK_MS, easing = FastOutSlowInEasing))
    // Верхняя плашка непрозрачная, иначе нижние просвечивали бы сквозь неё.
    val layer = { share: Float -> colors.chipOnBubble.copy(alpha = colors.chipOnBubble.alpha * share).compositeOver(colors.bubble) }

    Box(Modifier.padding(end = STACK_STEP * 2, bottom = STACK_DROP * 2)) {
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
                modifier = Modifier.weight(1f, fill = false),
            )
            ChipNumbers("· ${formatGrams(grams)}", colors.onBubble2)
        }
    }
}

/** Карандаш раскрытого блюда — правка всего блюда. Проявляется и подрастает вместе с местом под ним. */
@Composable
private fun Pen(progress: () -> Float, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    Box(
        Modifier
            .graphicsLayer {
                val p = progress()
                alpha = p
                scaleX = 0.6f + 0.4f * p
                scaleY = 0.6f + 0.4f * p
            }
            .size(PEN_SIZE)
            .clip(CircleShape)
            .background(colors.chipOnBubble)
            .clickable(onClickLabel = "Правка всего блюда", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Edit, contentDescription = "Правка всего блюда", tint = colors.onBubble, modifier = Modifier.size(15.dp))
    }
}

/**
 * Продукт раскрытого блюда — карточкой в одну строку, как продукт в пузырьке: название (длинное — с
 * многоточием) и граммы. Столбиком в две строки карточки выходили высокими и узкими: пузырёк — длинным, а справа
 * — пустым. Тап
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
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
            modifier = Modifier.weight(1f, fill = false),
        )
        ChipNumbers("· ${formatGrams(part.grams)}", colors.onBubble2)
    }
}

/**
 * Плёнка блюда — голограмма: тонкая радужная полоса едет по плашке за наклоном, по краю светлый кант. Плашка
 * обрезается по своей форме, поэтому блик не выходит за скруглённые углы. Наклон читается только при рисовании:
 * повернули — плашка перерисовывается, а не пересобирается.
 *
 * @param blend как полоса ложится на плашку: на тёмной — светлит, на светлой — красит
 * @param glint от 0 до 1 — по плёнке пробегает блик: полоса проезжает и ярче, а в конце — там же, где была
 */
private fun Modifier.dishFilm(tilt: State<Tilt>, shape: Shape, rim: Color, blend: BlendMode, strength: Float, glint: () -> Float): Modifier =
    this
        .clip(shape)
        // Своим слоем: смешение — с плашкой, а не со всем, что под ней.
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val t = tilt.value
            val g = sin(glint() * PI.toFloat())
            val span = hypot(size.width, size.height) * SPAN
            val along = (t.x * 0.8f + t.y * 0.4f) * span * 0.3f - g * span * 0.35f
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
            drawRect(brush, alpha = (FILM_ALPHA * strength * (1f + 0.7f * g)).coerceAtMost(1f), blendMode = blend)
            drawOutline(shape.createOutline(size, layoutDirection, this), rim, style = Stroke(RIM.toPx()))
        }

/** Как лягут карточки раскрытого блюда: [inRow] — рядом, иначе столбиком; [widths] — ширина каждой. */
internal data class DishCards(val inRow: Boolean, val widths: List<Int>)

/**
 * Раскладка карточек раскрытого блюда под плашкой.
 *
 * Влезают целиком — в ряд, каждая своей ширины. Нет — столбиком, веточкой от плашки: каждой достаётся вся
 * ширина за отступом [indent], и название читается, а не режется до пары букв, как в ужатом ряду. Шире места
 * — по месту, с многоточием. Ряд и так не шире столбика (одна карточка) — ряд.
 *
 * @param natural ширина каждой карточки целиком
 * @param room ширина под плашкой
 */
internal fun dishCards(natural: List<Int>, room: Int, gap: Int, indent: Int): DishCards {
    val row = rowWidth(natural, gap)
    if (row <= room || row <= columnWidth(natural, indent)) return DishCards(inRow = true, widths = natural.map { minOf(it, room) })
    return DishCards(inRow = false, widths = natural.map { minOf(it, (room - indent).coerceAtLeast(0)) })
}

/**
 * Сколько карточкам нужно в ширину, чтобы все названия были целиком: у самой узкой из раскладок. Этим блюдо
 * отвечает пузырьку, который меряет ширину по содержимому. С такой шириной [dishCards] выбирает ту же
 * раскладку, что и с любой меньшей, — растущий пузырёк не перекладывает карточки посреди роста.
 */
internal fun dishCardsWidth(natural: List<Int>, gap: Int, indent: Int): Int =
    if (natural.isEmpty()) 0 else minOf(rowWidth(natural, gap), columnWidth(natural, indent))

private fun rowWidth(natural: List<Int>, gap: Int): Int = natural.sum() + gap * (natural.size - 1).coerceAtLeast(0)

private fun columnWidth(natural: List<Int>, indent: Int): Int = indent + (natural.maxOrNull() ?: 0)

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
private val CARD_PADDING_H = 12.dp
private val CARD_PADDING_V = 8.dp
private val LINE_WIDTH = 1.5.dp
private val PEN_SIZE = 30.dp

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
