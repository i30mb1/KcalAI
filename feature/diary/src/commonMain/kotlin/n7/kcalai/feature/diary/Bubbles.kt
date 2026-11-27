package n7.kcalai.feature.diary

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.expandIn
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.Placeable
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.MutableTransitionState
import kotlinx.coroutines.delay
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloat
import n7.kcalai.model.DishPart
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import n7.kcalai.model.parseFoodRef
import n7.kcalai.model.FoodRef
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import n7.kcalai.ui.TightFlow
import androidx.compose.foundation.layout.BoxWithConstraints
import n7.kcalai.ui.rememberDust
import n7.kcalai.ui.dust
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import n7.kcalai.database.Choice
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.fiber
import n7.kcalai.database.totals
import n7.kcalai.mascot.MascotQuestion
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.Mascot
import n7.kcalai.model.MealType
import n7.kcalai.model.formatCentigrams
import n7.kcalai.model.formatFiber
import n7.kcalai.model.formatGrams
import n7.kcalai.model.formatHour
import n7.kcalai.model.genitive
import n7.kcalai.model.title
import n7.kcalai.personal.DayOutline
import n7.kcalai.personal.MealGap
import n7.kcalai.personal.PlanOption
import n7.kcalai.ui.CapsLabel
import n7.kcalai.ui.ChipNumbers
import n7.kcalai.ui.KcalChip
import n7.kcalai.ui.KcalShapes
import n7.kcalai.ui.KcalTheme
import n7.kcalai.ui.Macro
import n7.kcalai.ui.SproutIcon
import n7.kcalai.ui.colors
import n7.kcalai.ui.letter

/** Доля ширины, которую пузырёк не переступает: лента должна читаться как диалог. */
private const val BUBBLE_WIDTH = 0.88f

/** Поля пузырька — плотно, как в мессенджерах, но текст не липнет к краю. */
private val BUBBLE_PADDING_H = 12.dp
private val BUBBLE_PADDING_V = 8.dp

/** Между концом фразы и временем. */
private val TIME_GAP = 8.dp

/** Время чуть ниже строки, а не на её линии: так оно читается подписью, а не словом фразы. */
private val TIME_DROP = 3.dp

/**
 * Место персонажа у реплики. Крупнее, чем был аватар у каждой реплики:
 * теперь он один на всю ленту и может себе это позволить.
 */
private val AVATAR_WIDTH = 44.dp
private val AVATAR_HEIGHT = 37.dp

/** Персонаж на сцене пустого дня. */
private val STAGE_WIDTH = 92.dp
private val STAGE_HEIGHT = 77.dp

/**
 * Исходящий пузырёк: что записал человек. Тёмный и справа — у дневника два автора, и различать их
 * цветом и стороной дешевле, чем подписывать каждую реплику.
 *
 * Сегодняшний — «записал в этот раз»: в пузырьке только еда и время, как в сообщении, а калории и макросы
 * стоят слева от него. У прошлого дня пузырёк — приём пищи: с названием и цифрами внутри.
 */
@Composable
fun MealBubble(
    item: FeedItem.Meal,
    onEntry: (DiaryEntryEntity) -> Unit,
    /** Тап по цифрам пузырька — назвать его своим блюдом; у одного продукта не нажимаются. */
    onName: (List<DiaryEntryEntity>) -> Unit,
    vanishing: Long? = null,
    /** Свои продукты, которые блюда: их плашки под плёнкой. */
    dishes: Set<Long> = emptySet(),
    /** Блюдо, раскрытое прямо в пузырьке. */
    opened: OpenDish? = null,
    /** Тап по плашке блюда: раскрыть или собрать. */
    onDishTap: (DiaryEntryEntity) -> Unit = {},
    /** Долгое нажатие на карточку раскрытого блюда — вес продукта. */
    onEditPart: (DiaryEntryEntity, Int) -> Unit = { _, _ -> },
    /** Тап по карточке раскрытого блюда — зачеркнуть продукт или вернуть. */
    onTogglePart: (DiaryEntryEntity, Int) -> Unit = { _, _ -> },
) {
    // Удаляют единственный продукт — уходит весь пузырёк, значит и рассыпается весь.
    val whole = item.entries.size == 1 && item.entries.single().id == vanishing
    // У каждого блюда пузырька своё раскрытие: тапнули другое блюдо — одно собирается, другое раскрывается,
    // а не подменяют друг друга разом. Пока хоть одно раскрывается или собирается, размер карточки ведут
    // они, а не плавный размер карточки; раскрыто и стоит — плавный размер снова работает, и правка внутри
    // (убрали продукт — у плашки другой вес) меняет размер плавно.
    val dishIds = item.entries.filter { (parseFoodRef(it.foodRef) as? FoodRef.User)?.id in dishes }.map { it.id }
    val trees = remember { HashMap<Long, MutableTransitionState<Boolean>>() }
    dishIds.forEach { id ->
        val state = trees.getOrPut(id) { MutableTransitionState(false) }
        val target = opened?.entryId == id
        if (state.targetState != target) state.targetState = target
    }
    val resize = dishIds.all { trees[it]?.isIdle != false }
    val chip: @Composable (DiaryEntryEntity) -> Unit = { entry ->
        key(entry.id) {
            val dish = (parseFoodRef(entry.foodRef) as? FoodRef.User)?.id in dishes
            Vanishing(entry.id == vanishing && !whole) {
                if (dish) {
                    DishChip(
                        entry = entry,
                        open = opened?.takeIf { it.entryId == entry.id },
                        tree = trees[entry.id],
                        onTap = { onDishTap(entry) },
                        onPart = { index -> onEditPart(entry, index) },
                        onToggle = { index -> onTogglePart(entry, index) },
                    )
                } else {
                    EntryChip(entry) { onEntry(entry) }
                }
            }
        }
    }
    Vanishing(whole) {
        val name = { onName(item.entries) }.takeIf { item.entries.size > 1 }
        // Раскрыто блюдо этого пузырька — у времени карандаш: правка всего блюда.
        val pen = item.entries.firstOrNull { it.id == opened?.entryId }?.let { open -> { onEntry(open) } }
        if (item.timed) TimedBubble(item, chip, name, pen, resize) else PastBubble(item, chip, name, pen, resize, stacked = dishIds.isNotEmpty())
    }
}

/** Тёмная карточка пузырька: форма с «хвостом» справа и плавное изменение размера. */
@Composable
private fun Modifier.mealCard(key: String, resize: Boolean = true): Modifier = this
    .speechObstacle("meal:$key")
    // Форма и фон — снаружи плавного размера: они повторяют пузырёк на каждом кадре роста, и низ остаётся
    // скруглённым, а не обрезанным прямо.
    .clip(
        RoundedCornerShape(
            topStart = KcalShapes.bubble,
            topEnd = KcalShapes.bubble,
            bottomEnd = KcalShapes.bubbleTail,
            bottomStart = KcalShapes.bubble,
        )
    )
    .background(KcalTheme.colors.bubble)
    // Продукт добавился или пропал — пузырёк меняет размер плавно. Пока раскрывается или собирается блюдо,
    // размер ведёт оно само: два плавных размера разом спорили, и пузырёк рос криво.
    .then(if (resize) Modifier.animateContentSize(tween(RESIZE_MS, easing = FastOutSlowInEasing)) else Modifier)
    .padding(horizontal = BUBBLE_PADDING_H, vertical = BUBBLE_PADDING_V)

@Composable
private fun TimedBubble(
    item: FeedItem.Meal,
    chip: @Composable (DiaryEntryEntity) -> Unit,
    onName: (() -> Unit)?,
    onPen: (() -> Unit)?,
    resize: Boolean,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Bottom) {
        MealNumbers(item, onName)
        Spacer(Modifier.width(10.dp))
        // Продукты по одному в строке: так хватает места цифрам сбоку.
        Column(Modifier.weight(1f, fill = false).mealCard(item.key, resize), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item.entries.forEach { chip(it) }
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.Bottom) {
                PenSlot(onPen)
                Text(item.time, style = KcalTheme.type.time, color = KcalTheme.colors.onBubble2)
            }
        }
    }
}

/** Калории и макросы пузырька — слева от него. У одного продукта макросы в строку: столбик был бы выше пузырька. */
@Composable
private fun MealNumbers(item: FeedItem.Meal, onName: (() -> Unit)?) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
    val macros: @Composable () -> Unit = {
        MacroValue(Macro.PROTEIN, item.totals.protCg, onBubble = false)
        MacroValue(Macro.FAT, item.totals.fatCg, onBubble = false)
        MacroValue(Macro.CARB, item.totals.carbCg, onBubble = false)
        formatFiber(item.fiber)?.let { fiber ->
            Text("Кл $fiber", style = type.macro.copy(fontWeight = FontWeight.W700), color = colors.fiber.text)
        }
    }
    Column(
        horizontalAlignment = Alignment.End,
        modifier = Modifier
            // Цифры — итог всего пузырька, поэтому тап по ним делает из него блюдо.
            .then(
                if (onName != null) {
                    Modifier.clip(RoundedCornerShape(KcalShapes.tile)).clickable(onClickLabel = "Сохранить блюдом", onClick = onName)
                } else {
                    Modifier
                }
            )
            .padding(start = 4.dp, end = 4.dp, bottom = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("${item.totals.kcal}", style = type.number, color = colors.text)
            Text("ккал", style = type.label, color = colors.text3)
        }
        if (item.entries.size > 1) {
            Column(horizontalAlignment = Alignment.End) { macros() }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { macros() }
        }
    }
}

@Composable
private fun PastBubble(
    item: FeedItem.Meal,
    chip: @Composable (DiaryEntryEntity) -> Unit,
    onName: (() -> Unit)?,
    onPen: (() -> Unit)?,
    resize: Boolean,
    /** Есть блюдо — продукты по одному в строке: раскрываясь, блюдо растёт вширь, и в строках вперемешку соседи перескакивали бы со строки на строку. */
    stacked: Boolean,
) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = maxWidth * BUBBLE_WIDTH - BUBBLE_PADDING_H * 2
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(BUBBLE_WIDTH)
                    .wrapContentWidth(Alignment.End)
                    // Ширина — по самому широкому из заголовка, чипсов и макросов.
                    .width(IntrinsicSize.Max)
                    .mealCard(item.key, resize),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Заголовок с калориями — итог приёма: тап по нему делает из приёма блюдо.
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = if (onName != null) Modifier.clickable(onClickLabel = "Сохранить блюдом", onClick = onName) else Modifier,
                ) {
                    Text(
                        item.meal.title,
                        style = type.bubbleTitle,
                        // Перекус приглушён: это не полноценный приём пищи, и ставить
                        // его в ленте вровень с обедом значило бы врать про день.
                        color = if (item.meal == MealType.SNACK) colors.onBubble2 else colors.onBubble,
                    )
                    Spacer(Modifier.width(9.dp))
                    Text("${item.totals.kcal} ккал", style = type.numberSmall, color = colors.onBubble2)
                }

                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { item.entries.forEach { chip(it) } }
                } else {
                    TightFlow(maxWidth = room, spacing = 7.dp) { item.entries.forEach { chip(it) } }
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    MacroValue(Macro.PROTEIN, item.totals.protCg, onBubble = true)
                    Spacer(Modifier.width(12.dp))
                    MacroValue(Macro.FAT, item.totals.fatCg, onBubble = true)
                    Spacer(Modifier.width(12.dp))
                    MacroValue(Macro.CARB, item.totals.carbCg, onBubble = true)
                    Spacer(Modifier.width(12.dp))
                    // Клетчатка — следом за углеводами, цветом хохолка Зёрнышка. Неизвестная
                    // у всех продуктов приёма не показывается: «Кл 0» было бы неправдой.
                    formatFiber(item.fiber)?.let { fiber ->
                        Text("Кл $fiber", style = type.macro.copy(fontWeight = FontWeight.W700), color = colors.fiber.onBubble)
                        Spacer(Modifier.width(12.dp))
                    }
                    // Время — всегда у правого края, а не следом за макросами.
                    Spacer(Modifier.weight(1f))
                    PenSlot(onPen)
                    Text(item.time, style = type.time, color = colors.onBubble2)
                }
            }

            // Подпись есть только когда пузырёк действительно активен. Если запись
            // создаст новый — указывать на существующий было бы ложью.
            if (item.active) {
                CapsLabel(
                    text = "новое добавится сюда",
                    modifier = Modifier.padding(top = 5.dp, end = 6.dp),
                )
            }
        }
    }
}

/** Удаляемое рассыпается на крошки — как сообщения с корзинкой. */
@Composable
private fun Vanishing(gone: Boolean, content: @Composable () -> Unit) {
    val dust = rememberDust()
    val cell = with(LocalDensity.current) { CRUMB.roundToPx() }
    LaunchedEffect(gone) { if (gone) dust.scatter(cell) }
    // Снимок для крошек берётся из того, что уже нарисовано, поэтому обёртка стоит всегда.
    Box(Modifier.dust(dust)) { content() }
}

private val CRUMB = 2.dp
private const val RESIZE_MS = 340

/** Продукт внутри пузырька. Тап открывает правку — вес, приём пищи, удаление. */
@Composable
private fun EntryChip(entry: DiaryEntryEntity, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    KcalChip(onClick = onClick, background = colors.chipOnBubble) {
        // Длинное название — в две строки, а граммы остаются справа целиком.
        Text(
            entry.displayName,
            style = KcalTheme.type.chip,
            color = colors.onBubble,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        ChipNumbers("· ${formatGrams(entry.grams)}", colors.onBubble2)
        // Росток у порции, которая всерьёз добавила клетчатки: видно, что сработало.
        if (entry.fiber().cg >= FIBER_RICH_PORTION_CG) {
            SproutIcon(colors.fiber.onBubble, Modifier.padding(start = 5.dp), size = 10.dp)
        }
    }
}

/**
 * Своё блюдо в пузырьке: плашка под плёнкой-голограммой, блик которой едет за наклоном телефона, а под ней
 * стопка — это и есть продукты, лежат друг на друге со смещением в конце.
 *
 * Тап раскрывает его прямо здесь. Плашка остаётся на месте и светится — палец на том, что нажал, и видно, что
 * это одно блюдо, — а карточки из-под неё выезжают в ряд прямо под ней, и от плашки к ним дорисовываются
 * линии. Пузырёк растёт плавно и в высоту, и в ширину: цифры слева спокойно отъезжают, а не прыгают. Тот же
 * тап собирает: карточки уезжают обратно под плашку. Собирается и само, когда с ним ничего не делают, — перед
 * этим по плёнке пробегает блик.
 *
 * @param open раскрытое; `null` — собрано
 * @param tree состояние раскрытия пузырька, если это блюдо раскрыто или только что собиралось; `null` — собрано
 */
@Composable
private fun DishChip(
    entry: DiaryEntryEntity,
    open: OpenDish?,
    tree: MutableTransitionState<Boolean>?,
    onTap: () -> Unit,
    /** Долгое нажатие на карточку — вес продукта. */
    onPart: (Int) -> Unit,
    /** Тап по карточке — зачеркнуть продукт или вернуть. */
    onToggle: (Int) -> Unit,
) {
    val colors = KcalTheme.colors
    val opened = open != null
    // Пока раскрытое собирается, его продукты ещё видны.
    var parts by remember { mutableStateOf(emptyList<DishPart>()) }
    if (open != null) parts = open.parts
    val glint by animateFloatAsState(
        targetValue = if (open?.closing == true) 1f else 0f,
        animationSpec = if (open?.closing == true) tween(WARN_MS.toInt(), easing = LinearEasing) else snap(),
    )

    // Раскрытое не влезло на экран — лента доезжает ровно настолько, чтобы его было видно; влезло — не
    // двигается вовсе: лента целиком не прокручивается, и шапка не сворачивается.
    val reveal = remember { BringIntoViewRequester() }
    LaunchedEffect(opened) {
        if (!opened) return@LaunchedEffect
        delay(RESIZE_MS.toLong())
        reveal.bringIntoView()
    }

    // Размер ведёт само раскрытие — одной долей [grow]; плавный размер карточки на это время выключен
    // (см. MealBubble). Карточки едут каждая своей долей, чуть друг за другом.
    val closed = remember { MutableTransitionState(false) }
    val transition = rememberTransition(tree ?: closed, label = "dish")
    val grow by transition.animateFloat({ tween(RESIZE_MS, easing = FastOutSlowInEasing) }, label = "grow") { if (it) 1f else 0f }
    val count = parts.size
    val cards = List(count) { index ->
        transition.animateFloat(
            transitionSpec = {
                if (targetState) tween(PART_MS, delayMillis = index * PART_STAGGER, easing = SPRING)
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
            SealedDish(entry, opened, glint = { glint }, onTap)
            if (unfolded) {
                parts.forEachIndexed { index, part ->
                    key(index) {
                        PartCard(
                            part = part,
                            progress = { cards[index].value },
                            background = cardColor,
                            // Последний не зачёркивается: убрать всё — это удалить запись, для этого карандаш.
                            last = !part.removed && parts.count { !it.removed } == 1,
                            onToggle = { onToggle(index) },
                            onEdit = { onPart(index) },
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
        val rows = cardRows(
            natural = cardMeasurables.map { it.maxIntrinsicWidth(Constraints.Infinity) },
            room = constraints.maxWidth,
            gap = gap,
            min = CARD_MIN.roundToPx(),
        )
        val placed = ArrayList<Placeable>(cardMeasurables.size)
        val slots = ArrayList<IntOffset>(cardMeasurables.size)
        var y = plaqueBottom + RAIL_GAP.roundToPx()
        var openWidth = sealed.width
        var index = 0
        for (row in rows) {
            var x = 0
            var rowHeight = 0
            for (width in row) {
                val card = cardMeasurables[index++].measure(Constraints.fixedWidth(width))
                placed += card
                slots += IntOffset(x, y)
                x += width + gap
                rowHeight = maxOf(rowHeight, card.height)
            }
            openWidth = maxOf(openWidth, x - gap)
            y += rowHeight + gap
        }
        val openHeight = if (placed.isEmpty()) sealed.height else y - gap
        val width = lerp(sealed.width, openWidth, grow)
        val height = lerp(sealed.height, openHeight, grow)

        // Линии — к карточкам первого ряда: от плашки вниз, вдоль ряда и к каждой.
        geometry.stubX = RAIL_STUB.toPx()
        geometry.top = plaqueBottom.toFloat()
        geometry.railY = plaqueBottom + RAIL_GAP.toPx() / 2
        geometry.cardTop = (plaqueBottom + RAIL_GAP.roundToPx()).toFloat()
        geometry.centers = placed.indices.filter { slots[it].y == slots.firstOrNull()?.y }.map { slots[it].x + placed[it].width / 2f }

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
    var stubX = 0f
    var top = 0f
    var railY = 0f
    var cardTop = 0f
    var centers: List<Float> = emptyList()
}

/**
 * Линии от плашки к карточкам: ствол вниз, перекладина вдоль ряда и короткие отводы к каждой. Перекладина
 * дорисовывается от ствола в обе стороны по [progress].
 */
private fun DrawScope.drawRails(geometry: RailGeometry, progress: Float, color: Color) {
    if (progress <= 0f || geometry.centers.isEmpty()) return
    val width = LINE_WIDTH.toPx()
    val x0 = geometry.stubX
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
private fun SealedDish(entry: DiaryEntryEntity, opened: Boolean, glint: () -> Float, onTap: () -> Unit) {
    val colors = KcalTheme.colors
    val shape = RoundedCornerShape(KcalShapes.chip)
    val tilt = rememberTilt()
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
                glint = glint,
            ),
        ) {
            Text(
                entry.displayName,
                style = KcalTheme.type.chip,
                color = colors.onBubble,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            ChipNumbers("· ${formatGrams(entry.grams)}", colors.onBubble2)
        }
    }
}

/**
 * Продукт раскрытого блюда — карточкой: название в одну строку (длинное — с многоточием, целиком оно в окне
 * веса), под ним граммы. Тап зачёркивает продукт — сегодня его не было — и возвращает; зачёркнутый бледный.
 * Долгое нажатие — вес продукта в этой записи. Последний не зачёркивается — карточка вздрагивает.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PartCard(part: DishPart, progress: () -> Float, background: Color, last: Boolean, onToggle: () -> Unit, onEdit: () -> Unit) {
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
                onLongClickLabel = "Вес продукта",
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

/** Карандаш у времени — правка всего блюда, пока оно раскрыто; собранному места не занимает. */
@Composable
private fun PenSlot(onPen: (() -> Unit)?) {
    val colors = KcalTheme.colors
    var last by remember { mutableStateOf<(() -> Unit)?>(null) }
    if (onPen != null) last = onPen
    AnimatedVisibility(
        visible = onPen != null,
        // Место под карандашом растёт и сжимается вместе с пузырьком, той же долей: он выше подписи времени,
        // и появлявшийся или пропадавший разом, он дёргал низ пузырька — в начале раскрытия и в конце сборки.
        enter = expandIn(tween(RESIZE_MS, easing = FastOutSlowInEasing), expandFrom = Alignment.BottomEnd) +
            fadeIn(tween(FADE_MS, delayMillis = PART_DELAY)) + scaleIn(tween(PART_MS, delayMillis = PART_DELAY, easing = SPRING), initialScale = 0.6f),
        exit = shrinkOut(tween(RESIZE_MS, easing = FastOutSlowInEasing), shrinkTowards = Alignment.BottomEnd) + fadeOut(tween(FADE_MS)),
    ) {
        Box(
            Modifier
                .padding(end = 8.dp)
                .size(PEN_SIZE)
                .clip(CircleShape)
                .background(colors.chipOnBubble)
                .clickable(onClickLabel = "Правка всего блюда") { last?.invoke() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Edit, contentDescription = "Правка всего блюда", tint = colors.onBubble, modifier = Modifier.size(15.dp))
        }
    }
}

/** Пружинящий заход: карточка чуть проскакивает место и встаёт. */
private val SPRING = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1.12f)
private const val STACK_MS = 250
private const val PART_MS = 460
private const val PART_DELAY = 0
private const val PART_STAGGER = 50
private const val PART_CLOSE_MS = 300
private const val CLOSE_STAGGER = 30
private const val LINE_MS = 220
private const val LINE_DELAY = 260
private const val LINE_CLOSE_MS = 120
private const val FADE_MS = 200
private const val LINE_ALPHA = 0.34f
private const val REMOVED_ALPHA = 0.42f
private const val SHAKE_MS = 260

/** От низа плашки до карточек: здесь идёт перекладина линий. */
private val RAIL_GAP = 14.dp
/** Ствол линий — под началом названия на плашке. */
private val RAIL_STUB = 16.dp
private val CARD_GAP = 6.dp
/** Уже карточку не ужимают: дальше — второй ряд. */
private val CARD_MIN = 64.dp
private val CARD_PADDING_H = 10.dp
private val CARD_PADDING_V = 6.dp
private val LINE_WIDTH = 1.5.dp
private val PEN_SIZE = 30.dp

/** Смещение плашек стопки — на шаг вправо и вниз. */
private val STACK_STEP = 4.dp
private val STACK_DROP = 3.dp
private const val RIM_ALPHA = 0.16f

/** От трёх грамм клетчатки порция отмечается ростком — столько даёт тарелка гречки. */
private const val FIBER_RICH_PORTION_CG = 300

/** «Б 65» — буква и граммы одним цветом: подпись и значение здесь неразделимы. */
@Composable
private fun MacroValue(macro: Macro, centigrams: Int, onBubble: Boolean) {
    val palette = macro.colors()
    Text(
        "${macro.letter} ${formatCentigrams(centigrams)}",
        style = KcalTheme.type.macro,
        color = if (onBubble) palette.onBubble else palette.text,
    )
}

/**
 * Входящий пузырёк: то, что говорит приложение.
 *
 * Все шесть моделей персонализации приходят сюда — и это главная находка экрана.
 * Раньше каждая требовала себе баннер, карточку или строку, и они дрались за место
 * в шапке. Реплика в диалоге места не требует: она просто следующая.
 */
@Composable
fun IncomingBubble(
    speaking: FeedItem,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
    /** Корзинка: убрать сообщение из переписки, чтобы не мешало записывать еду. */
    onHide: (() -> Unit)? = null,
    /**
     * Корзинка появится позже — после ответа: место под неё держится с самого начала, иначе текст
     * переносится заново, когда она встаёт.
     */
    hideLater: Boolean = false,
    /** Что встаёт справа от пузырька, как в мессенджере, — кнопка «поделиться». */
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = KcalTheme.colors

    // Место персонажа у нижнего края, как аватар в мессенджере: там, где хвостик
    // пузырька. Сам он рисуется слоем сверху и встаёт только к последней своей
    // реплике — у остальных место пустует.
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        if (speakerOf(speaking) != null) {
            Box(Modifier.size(width = AVATAR_WIDTH, height = AVATAR_HEIGHT).mascotAnchor(speaking.key))
            Spacer(Modifier.width(4.dp))
        }
        // Пузырёк облегает реплику, как в мессенджере, а не тянется на всю ширину:
        // короткое «Записал 82,4 кг» в широком пузыре — полэкрана пустоты.
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(BUBBLE_WIDTH)
                .wrapContentWidth(Alignment.Start)
                .speechObstacle("bubble:${speaking.key}")
                .clip(
                    RoundedCornerShape(
                        topStart = KcalShapes.bubble,
                        topEnd = KcalShapes.bubble,
                        bottomEnd = KcalShapes.bubble,
                        bottomStart = KcalShapes.bubbleTail,
                    )
                )
                .background(colors.surface)
                .padding(horizontal = BUBBLE_PADDING_H, vertical = BUBBLE_PADDING_V),
        ) {
            Column(Modifier.weight(1f, fill = false)) { content() }

            // Крестик закрывает вопрос до завтра — и это обязательный ответ.
            // Вопрос, от которого нельзя отказаться, через неделю становится упрёком.
            if (onDismiss != null) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .offset(x = 8.dp, y = (-6).dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Скрыть",
                        tint = colors.text3,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        // Корзинка — за пузырём, у его верхнего края, как кнопки в мессенджере: внутри пузыря время всегда
        // в правом нижнем углу. Появится позже — место держится заранее, и пузырь не сужается под неё.
        if (onHide != null || hideLater) {
            Box(
                modifier = Modifier
                    .align(Alignment.Top)
                    .size(36.dp)
                    .then(if (onHide != null) Modifier.clip(CircleShape).clickable(onClick = onHide) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (onHide != null) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Удалить",
                        tint = colors.text3.copy(alpha = HIDE_ALPHA),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

/** Фраза в реплике приложения. С [time] — время в углу, в строку с концом фразы. */
@Composable
private fun BubbleText(text: String, modifier: Modifier = Modifier, time: String? = null) {
    if (time != null) {
        TimedText(text, time, modifier)
    } else {
        Text(text, style = KcalTheme.type.body, color = KcalTheme.colors.text, modifier = modifier)
    }
}

/**
 * Фраза со временем в углу — как в мессенджере.
 *
 * Время не занимает своей строки: оно встаёт в строку с концом фразы, чуть ниже
 * её, а пузырёк при нужде становится чуть шире. Последняя строка длинная — время
 * уходит строкой ниже, к правому краю. Где кончается последняя строка, знает
 * только раскладка текста, поэтому она запоминается прямо во время замера.
 */
@Composable
private fun TimedText(text: String, time: String, modifier: Modifier = Modifier) {
    val colors = KcalTheme.colors
    val laidOut = remember { arrayOfNulls<TextLayoutResult>(1) }

    Layout(
        content = {
            Text(
                remember(text) { mailLinked(text) },
                style = KcalTheme.type.body,
                color = colors.text,
                onTextLayout = { laidOut[0] = it },
            )
            Text(time, style = KcalTheme.type.time, color = colors.text3)
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val body = measurables[0].measure(constraints.copy(minWidth = 0))
        val stamp = measurables[1].measure(Constraints())
        val lastLineRight = laidOut[0]?.let { ceil(it.getLineRight(it.lineCount - 1)).toInt() } ?: body.width
        val slot = timeSlot(body.width, lastLineRight, stamp.width, TIME_GAP.roundToPx(), constraints.maxWidth)
        val stampY = if (slot.inline) {
            body[LastBaseline] + TIME_DROP.roundToPx() - stamp[LastBaseline]
        } else {
            body.height
        }
        val width = constraints.constrainWidth(slot.width)
        layout(width, constraints.constrainHeight(maxOf(body.height, stampY + stamp.height))) {
            body.place(0, 0)
            stamp.place(width - stamp.width, stampY)
        }
    }
}

/** Заголовок реплики приложения. */
@Composable
private fun BubbleTitle(text: String) {
    Text(text, style = KcalTheme.type.bubbleTitle, color = KcalTheme.colors.text)
}

/**
 * Сводка дня.
 *
 * Показывается, пока записей за день нет, — вместо пустого экрана с надписью
 * «Пока пусто». Пустой дневник это не ошибка и не повод молчать: утром человеку
 * полезнее всего услышать, сколько ему можно и как обычно выглядит его день.
 */
@Composable
fun SummaryBubble(item: FeedItem.Summary, onSetGoal: () -> Unit) {
    Column {
        SummaryText(item, onSetGoal)
        // Пустой первый день: места полно, и все трое выходят знакомиться крупно.
        if (item.intro) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                Mascot.entries.forEach { mascot ->
                    Box(Modifier.size(width = STAGE_WIDTH, height = STAGE_HEIGHT).mascotAnchor(stageAnchor(mascot)))
                }
            }
        }
    }
}

@Composable
private fun SummaryText(item: FeedItem.Summary, onSetGoal: () -> Unit) {
    val colors = KcalTheme.colors

    IncomingBubble(item) {
        BubbleTitle(item.greeting)
        if (item.intro) {
            // Яйцо говорит само, двух других оно представляет: без этого
            // персонажи для новичка — просто картинки.
            BubbleText("Масло следит за жирами, Зёрнышко — за углеводами.", Modifier.padding(top = 4.dp))
            BubbleText(
                "Напиши, что было на тарелке, — например, «гречка 200». Цифры посчитаем сами.",
                Modifier.padding(top = 8.dp),
            )
        }
        item.outline?.let { outline ->
            BubbleText(outlineSentence(outline), Modifier.padding(top = 4.dp))
            DayOutlineBar(outline, Modifier.padding(top = 8.dp))
        }
        if (item.needsGoal) {
            KcalChip(onClick = onSetGoal, background = colors.bubble, modifier = Modifier.padding(top = 8.dp)) {
                Text("Задать цель", style = KcalTheme.type.chip, color = colors.onBubble)
            }
        }
    }
}

/**
 * Раскладка дня полоской.
 *
 * Приёмы идут по ходу дня и занимают доли по своим типичным калориям. Оттенки
 * одного цвета, а не разные цвета: это один день, разделённый на части, а не
 * четыре независимые категории.
 */
@Composable
private fun DayOutlineBar(outline: DayOutline, modifier: Modifier = Modifier) {
    val colors = KcalTheme.colors
    if (outline.totalKcal <= 0) return

    Column(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp)),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            outline.meals.forEachIndexed { index, meal ->
                Box(
                    Modifier
                        .weight(meal.kcal.toFloat())
                        .fillMaxWidth()
                        .height(7.dp)
                        .background(colors.text.copy(alpha = OUTLINE_ALPHA[index % OUTLINE_ALPHA.size]))
                )
            }
        }
        Text(
            outline.meals.joinToString("  ·  ") { "${mealNameLower(it.meal)} ${it.kcal}" },
            style = KcalTheme.type.time,
            color = colors.text3,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private val OUTLINE_ALPHA = floatArrayOf(0.85f, 0.6f, 0.4f, 0.25f)

/** Корзинка тише текста: действие на случай, а не главное в пузырьке. */
private const val HIDE_ALPHA = 0.7f

/** Кнопка ответа — небольшая, в строке со временем; строка этой высоты и после ответа — пузырёк не прыгает. */
private const val ANSWER_DP = 32

/**
 * Идея 4: приём пищи, который человек, похоже, забыл записать.
 *
 * Формулировка намеренно нейтральная. «Ты не обедал» — упрёк, повод удалить
 * приложение, да ещё и с родом, который приложению неизвестен; «Обед был?» —
 * вопрос, на который есть три ответа в один тап и четвёртый, закрывающий его до завтра.
 *
 * Ответ тапом вопрос не убирает: чипсы гаснут, выбранный отмечен. Крестик — другое
 * дело: это просьба скрыть, и вопрос уходит.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GapBubble(
    item: FeedItem.Gap,
    onPick: (FoodCandidate) -> Unit,
    onDismiss: () -> Unit,
) {
    val gap: MealGap = item.gap
    val picked = item.picked

    IncomingBubble(item, onDismiss = onDismiss.takeIf { picked == null }) {
        BubbleTitle("${gap.meal.title} был?")
        BubbleText(
            "Обычно ты ${mealVerb(gap.meal)} около ${formatHour(gap.typicalHour)}, " +
                "а сегодня ${gap.meal.genitive} в дневнике нет. " +
                "Если был — добавь одним тапом.",
            Modifier.padding(top = 4.dp),
        )
        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            gap.suggestions.forEach { candidate ->
                CandidateChip(candidate, chosen = picked?.let { it == candidate }) { onPick(candidate) }
            }
        }
    }
}

/**
 * Идея 5: остаток и чем его закрыть.
 *
 * Ничего не советует и не придумывает: варианты собраны из того, что человек уже
 * ест, порции — его собственные медианы, а отбор это точный перебор по остатку
 * калорий с максимизацией недобранного белка.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemainingBubble(item: FeedItem.Remaining, onPick: (PlanOption) -> Unit) {
    val plan = item.plan

    IncomingBubble(item) {
        BubbleText(
            buildString {
                append(item.mealTitle.replaceFirstChar(Char::uppercase))
                append(" остаётся ")
                append(plan.remainingKcal)
                append(" ккал")
                if (plan.remainingProtCg > 0) {
                    append(" и ")
                    append(formatCentigrams(plan.remainingProtCg))
                    append(" г белка")
                }
                append(". Из твоего обычного подходит:")
            }
        )
        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            plan.options.forEach { option ->
                OptionChip(option) { onPick(option) }
            }
        }
    }
}

/**
 * Съедено больше цели. Констатация и обещание, а не оценка поступка.
 *
 * Про прошедший день — только итог: «завтра это учтётся» о вчерашнем дне
 * звучит странно, завтра уже наступило.
 */
@Composable
fun OverBubble(item: FeedItem.Over) {
    IncomingBubble(item) {
        BubbleText(
            if (item.past) {
                "В этот день цель закрыта с перебором в ${item.overKcal} ккал."
            } else {
                "Цель на сегодня закрыта с перебором в ${item.overKcal} ккал. " +
                    "Ничего страшного — завтра это учтётся в раскладке дня."
            }
        )
    }
}

/** Прошлый день без записей: что можно сделать прямо здесь. */
@Composable
fun EmptyDayBubble(item: FeedItem.EmptyDay) {
    IncomingBubble(item) {
        BubbleTitle(item.title)
        BubbleText(
            "Записей за этот день нет. Напиши, что было, — запишу сюда. " +
                "Приём выбери над строкой ввода.",
            Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * Набранного нет в базе — Яйцо сразу предлагает добавить.
 *
 * Тап открывает форму с уже вписанным названием: цифры на 100 г и, если есть, штрих-код.
 * Реплика не исчезает, пока слово в строке ввода: закрыл форму — можно открыть снова.
 */
@Composable
fun NotFoundBubble(item: FeedItem.NotFound, onAsk: () -> Unit, onAdd: () -> Unit) {
    val colors = KcalTheme.colors

    IncomingBubble(item) {
        BubbleText(notFoundText(item.query, item.assist))
        KcalChip(onClick = onAdd, background = colors.bubble, modifier = Modifier.padding(top = 8.dp)) {
            Text("Добавить", style = KcalTheme.type.chip, color = colors.onBubble)
        }
        // Нейросеть — четвёртый выход, и только по просьбе: разбор идёт секунды
        // и греет телефон, а запускать его на каждую паузу в наборе незачем.
        if (item.assist == Assist.OFFER || item.assist == Assist.THINKING) {
            val thinking = item.assist == Assist.THINKING
            KcalChip(
                onClick = if (thinking) null else onAsk,
                background = if (thinking) colors.chip else colors.bubble,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(
                    if (thinking) "Разбираю…" else "Разобрать нейросетью",
                    style = KcalTheme.type.chip,
                    color = if (thinking) colors.text3 else colors.onBubble,
                )
            }
        }
    }
}

/**
 * Вопрос к дневнику — справа и тёмным, как всё, что пишет человек.
 *
 * Свой пузырёк, а не [MealBubble]: у вопроса нет ни приёма, ни калорий,
 * а форма и сторона те же — это реплика того же собеседника.
 */
@Composable
fun QuestionBubble(item: FeedItem.Question) {
    val colors = KcalTheme.colors

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Row(
            modifier = Modifier
                .fillMaxWidth(BUBBLE_WIDTH)
                .wrapContentWidth(Alignment.End)
                .speechObstacle("question:${item.key}")
                .clip(
                    RoundedCornerShape(
                        topStart = KcalShapes.bubble,
                        topEnd = KcalShapes.bubble,
                        bottomEnd = KcalShapes.bubbleTail,
                        bottomStart = KcalShapes.bubble,
                    )
                )
                .background(colors.bubble)
                .padding(horizontal = BUBBLE_PADDING_H, vertical = BUBBLE_PADDING_V),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(item.text, style = KcalTheme.type.body, color = colors.onBubble, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(TIME_GAP))
            Text(item.time, style = KcalTheme.type.time, color = colors.onBubble2)
        }
    }
}

/** Ответ нейросети. Пока модель не написала ни слова — многоточие, а не пустой пузырёк. */
@Composable
fun AnswerBubble(item: FeedItem.Answer) {
    IncomingBubble(item) {
        when {
            item.text.isEmpty() -> BubbleText("…")
            item.done -> BubbleText(item.text, time = item.time)
            else -> BubbleText(item.text)
        }
    }
}

/** Вес записан. Подтверждение действия, у которого больше нет своего экрана. */
@Composable
fun WeightBubble(item: FeedItem.WeightLogged) {
    IncomingBubble(item) {
        BubbleText("Записал ${formatKg(item.grams)}", time = item.time)
    }
}

/** Ответ на действие — «Отправлено: 2 сессии». */
@Composable
fun ReplyBubble(item: FeedItem.Reply) {
    IncomingBubble(item) {
        BubbleText(item.text, time = item.time)
    }
}

/**
 * Запись удалена — и её можно вернуть.
 *
 * Удаление в шите идёт без вопроса «вы уверены?», а значит, отмена обязана
 * быть под рукой: случайный тап не должен стирать завтрак насовсем. Вернули —
 * реплика остаётся, а «Вернуть» гаснет с галочкой.
 */
@Composable
fun DeletedBubble(item: FeedItem.Deleted, onUndo: () -> Unit) {
    val colors = KcalTheme.colors

    IncomingBubble(item) {
        // Время — в строку с кнопкой, у правого края: своей строки ему не нужно.
        Column(Modifier.width(IntrinsicSize.Max)) {
            BubbleText("Удалил «${item.entry.displayName} · ${formatGrams(item.entry.grams)}»")
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                AnswerChip("Вернуть", chosen = if (item.restored) true else null, primary = true, onClick = onUndo)
                Spacer(Modifier.weight(1f).widthIn(min = TIME_GAP))
                Text(item.time, style = KcalTheme.type.time, color = colors.text3)
            }
        }
    }
}

/**
 * Сообщение персонажа — из шторки или ответ на имя и согласие.
 *
 * Обычный входящий пузырёк со временем: персонаж в переписке такой же
 * собеседник, как в шторке, и его слова стоят там же, где были сказаны.
 */
@Composable
fun SaidBubble(item: FeedItem.Said, onHide: (() -> Unit)? = null) {
    val share = LocalShareText.current
    val link = item.share
    IncomingBubble(
        speaking = item,
        // Как в мессенджере: иконка справа от сообщения, а не кнопка в нём. Это не ответ,
        // а действие — она не гаснет, и делиться можно сколько угодно раз.
        trailing = link?.let { { ShareButton(onClick = { share.share(it) }) } },
        onHide = onHide,
    ) {
        BubbleText(item.text, time = item.time)
    }
}

/** Круглая кнопка «поделиться» рядом с сообщением. */
@Composable
private fun ShareButton(onClick: () -> Unit) {
    val colors = KcalTheme.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(colors.chip)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.Share, contentDescription = "Поделиться", tint = colors.text2, modifier = Modifier.size(18.dp))
    }
}

/**
 * Персонаж спрашивает — ответ одним тапом.
 *
 * Оба ответа равноправны: «Не скажу» и «Не надо» — такие же кнопки, а не мелкий
 * текст снизу. Вопрос, от которого неудобно отказаться, перестаёт быть вопросом.
 *
 * Ответили — вопрос остаётся в переписке: кнопки гаснут, выбранная с галочкой.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskBubble(item: FeedItem.Ask, onYes: () -> Unit, onNo: () -> Unit, onHide: (() -> Unit)? = null) {
    val (yes, no) = when (item.question) {
        MascotQuestion.NAME -> "Сказать" to "Не скажу"
        MascotQuestion.WRITE -> "Пишите" to "Не надо"
        MascotQuestion.TREADMILL -> "Подключить" to "Не надо"
        MascotQuestion.STEPS -> "Считать" to "Не надо"
        MascotQuestion.REPEAT -> "Как вчера" to "Нет"
        MascotQuestion.WEB -> "Расскажи" to "Не сейчас"
        MascotQuestion.DISH -> "Расскажи" to "Не сейчас"
    }
    IncomingBubble(item, onHide = onHide, hideLater = true) {
        Answerable(item.choice, yes, no, onYes, onNo, item.text, item.time)
    }
}

/**
 * Рядом кто-то свой — Зёрнышко зовёт отправить ему еду.
 *
 * Имя соседа — чипс: их бывает несколько, и выбор между ними делает тап,
 * а не список с заголовком.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NearbyBubble(item: FeedItem.Nearby, onSend: (String) -> Unit) {
    IncomingBubble(item) {
        BubbleText(nearbyOffer(item.people.map { it.name }))
        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            item.people.forEach { person ->
                AnswerChip(person.name, chosen = null, primary = true, onClick = { onSend(person.id) })
            }
        }
    }
}

/**
 * Телефон рядом предлагает записать еду — ответ одним тапом.
 *
 * Устроено как вопрос персонажа, и теми же кнопками: отвеченное остаётся
 * в переписке, выбранная с галочкой, повторный тап не вешается вовсе.
 * `FlowRow`, а не `Row`: у чужой еды подписи бывают длинными.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfferBubble(item: FeedItem.Offer, onYes: () -> Unit, onNo: () -> Unit, onHide: (() -> Unit)? = null) {
    IncomingBubble(item, onHide = onHide, hideLater = true) {
        Answerable(item.choice, "Записать", "Не надо", onYes, onNo, peerOffer(item.fromName, item.food, item.grams), item.time)
    }
}

/**
 * Браузер просится в дневник — Яйцо спрашивает, пустить ли. Теми же кнопками,
 * что вопрос персонажа: отвеченное остаётся в переписке с отметкой выбора.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserBubble(item: FeedItem.Browser, onYes: () -> Unit, onNo: () -> Unit, onHide: (() -> Unit)? = null) {
    IncomingBubble(item, onHide = onHide, hideLater = true) {
        Answerable(item.choice, "Пустить", "Нет", onYes, onNo, browserAsks(item.label, item.code), item.time)
    }
}

/**
 * Реплика с ответом в две тихие кнопки рядом со временем: галочка — да, крестик — нет. Пузырёк не растёт
 * и не кричит цветом; слова ответов — подпись для экранного диктора. Ответили — на месте кнопок остаётся
 * выбранное словом («✓ Сказать»), и второй тап ничего не запускает.
 *
 * Кнопки со временем встают в строку с концом фразы, если там хватает места, как время в мессенджере;
 * иначе — строкой ниже. Место меряется по самому широкому варианту строки — кнопкам или любому ответу
 * словом, — поэтому после ответа пузырёк не перескакивает.
 */
@Composable
private fun Answerable(chosen: Choice?, yes: String, no: String, onYes: () -> Unit, onNo: () -> Unit, text: String, time: String) {
    val colors = KcalTheme.colors
    val laidOut = remember { arrayOfNulls<TextLayoutResult>(1) }
    val footer: @Composable (Choice?) -> Unit = { state ->
        Row(
            modifier = Modifier.heightIn(min = ANSWER_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (state) {
                null -> {
                    AnswerIcon(Icons.Default.Check, yes, colors.carb.fill, onYes)
                    AnswerIcon(Icons.Default.Close, no, colors.text3, onNo)
                }
                Choice.YES -> Answered(Icons.Default.Check, yes, colors.carb.fill)
                Choice.NO -> Answered(Icons.Default.Close, no, colors.text3)
            }
            Text(time, style = KcalTheme.type.time, color = colors.text3)
        }
    }
    Layout(
        content = {
            Text(remember(text) { mailLinked(text) }, style = KcalTheme.type.body, color = colors.text, onTextLayout = { laidOut[0] = it })
            footer(chosen)
            // Только замер: самый широкий вариант строки держит место, сам не рисуется.
            Column {
                footer(null)
                footer(Choice.YES)
                footer(Choice.NO)
            }
        },
    ) { measurables, constraints ->
        val body = measurables[0].measure(constraints.copy(minWidth = 0))
        val shown = measurables[1].measure(Constraints())
        val widest = measurables[2].measure(Constraints())
        val text = laidOut[0]
        val last = (text?.lineCount ?: 1) - 1
        val lastLineRight = text?.let { ceil(it.getLineRight(last)).toInt() } ?: body.width
        val slot = timeSlot(body.width, lastLineRight, widest.width, TIME_GAP.roundToPx(), constraints.maxWidth)
        val placed = footerPlacement(
            inline = slot.inline,
            lastLineTop = text?.getLineTop(last)?.toInt() ?: 0,
            lastLineBottom = text?.getLineBottom(last)?.toInt() ?: body.height,
            bodyHeight = body.height,
            footerHeight = shown.height,
            gapPx = ANSWER_GAP.roundToPx(),
        )
        val width = constraints.constrainWidth(slot.width)
        layout(width, constraints.constrainHeight(placed.height)) {
            body.place(0, placed.textY)
            shown.place(width - shown.width, placed.footerY)
        }
    }
}

/** Кнопки ответа строкой ниже фразы — на таком расстоянии от неё. */
private val ANSWER_GAP = 6.dp

/** Тихая круглая кнопка ответа: фон чипа, значок своим цветом. */
@Composable
private fun AnswerIcon(icon: ImageVector, description: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(ANSWER_DP.dp)
            .clip(CircleShape)
            .background(KcalTheme.colors.chip)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(18.dp))
    }
}

/** Выбранный ответ — значком и словом, на месте кнопок. */
@Composable
private fun Answered(icon: ImageVector, word: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(word, style = KcalTheme.type.chip, color = KcalTheme.colors.text2, modifier = Modifier.padding(start = 4.dp))
    }
}

/**
 * Кнопка ответа в реплике.
 *
 * Пока ответа нет — живая. Ответили — гаснут все, а выбранная отмечена галочкой:
 * лента — переписка, отвеченное в ней остаётся видно, но второй раз событие
 * не запускает.
 *
 * @param chosen `null` — ответа ещё нет; `true` — выбрали эту; `false` — другую
 * @param primary главный ответ: пока живой, он тёмный, как реплика человека
 */
@Composable
private fun AnswerChip(text: String, chosen: Boolean?, primary: Boolean, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    val open = chosen == null

    KcalChip(onClick = if (open) onClick else null, background = if (open && primary) colors.bubble else colors.chip) {
        Text(
            if (chosen == true) "✓ $text" else text,
            style = KcalTheme.type.chip,
            color = when {
                open && primary -> colors.onBubble
                open -> colors.text
                chosen == true -> colors.text2
                else -> colors.text3
            },
        )
    }
}

/**
 * Яйцо предлагает отправить новые продукты в общую базу.
 *
 * Без согласия в сборке для людей ничего не уходит. Ответ пузырёк не убирает: обе
 * кнопки гаснут, выбранная отмечена — после «Отправить» под ним встаёт итог.
 */
@Composable
fun OutboxBubble(item: FeedItem.Outbox, onSend: () -> Unit, onDecline: () -> Unit) {
    val answered = item.sending || item.done || item.declined
    IncomingBubble(item) {
        BubbleText(outboxOffer(item.count))
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnswerChip(
                text = if (item.sending) "Отправляю…" else "Отправить",
                chosen = if (answered) item.done else null,
                primary = true,
                onClick = onSend,
            )
            AnswerChip(
                text = "Не сейчас",
                chosen = if (answered) item.declined else null,
                primary = false,
                onClick = onDecline,
            )
        }
    }
}

/**
 * Предсказанный продукт: тап добавляет его целиком, вместе с типичной порцией.
 *
 * @param chosen `null` — ответа ещё нет; иначе чипс погас, а выбранный отмечен галочкой
 */
@Composable
fun CandidateChip(candidate: FoodCandidate, chosen: Boolean? = null, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    val grams = candidate.servingG ?: 0

    KcalChip(onClick = if (chosen == null) onClick else null, background = colors.chip) {
        if (chosen == true) {
            Text("✓", style = KcalTheme.type.chip, color = colors.text2, modifier = Modifier.padding(end = 7.dp))
        }
        Text(
            candidate.displayName,
            style = KcalTheme.type.chip,
            color = when (chosen) {
                null -> colors.text
                true -> colors.text2
                false -> colors.text3
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        ChipNumbers("· ${formatGrams(grams)}", colors.text3)
    }
}

/** Вариант добора целиком: «Лосось 150 г + рис 100 г · 510». */
@Composable
private fun OptionChip(option: PlanOption, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    KcalChip(onClick = onClick, background = colors.chip) {
        Text(
            option.items.joinToString(" + ") { "${it.displayName} ${formatGrams(it.servingG ?: 0)}" },
            style = KcalTheme.type.chip,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        ChipNumbers("· ${option.totals.kcal}", colors.text3)
    }
}

/** Чья это переписка: «сегодня», «вчера», «четверг, 29 окт». Один на ленту. */
@Composable
fun DaySeparator(label: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CapsLabel(label, color = KcalTheme.colors.text2)
    }
}
