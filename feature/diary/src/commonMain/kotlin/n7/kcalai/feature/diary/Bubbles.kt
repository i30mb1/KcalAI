package n7.kcalai.feature.diary

import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import n7.kcalai.ui.DUST_CLOSE_MS
import kotlin.math.roundToInt
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.Animatable
import n7.kcalai.ui.DISH_RESIZE_MS
import n7.kcalai.ui.DishCard
import n7.kcalai.ui.DishPlaque
import androidx.compose.animation.core.MutableTransitionState
import n7.kcalai.model.parseFoodRef
import n7.kcalai.model.FoodRef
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
import n7.kcalai.database.feedName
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
import n7.kcalai.model.nameVariants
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
import n7.kcalai.ui.Unfold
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
    // Пока продукт рассыпается и его место схлопывается, рамка идёт за содержимым кадр в кадр: догоняя его
    // своей анимацией, она отставала, и пузырёк будто обрезало.
    val follow = item.entries.any { it.id == vanishing }
    val chip: @Composable (DiaryEntryEntity) -> Unit = { entry ->
        key(entry.id) {
            val dish = (parseFoodRef(entry.foodRef) as? FoodRef.User)?.id in dishes
            Vanishing(entry.id == vanishing && !whole, narrow = true) {
                if (dish) {
                    DishChip(
                        entry = entry,
                        open = opened?.takeIf { it.entryId == entry.id },
                        tree = trees[entry.id],
                        onTap = { onDishTap(entry) },
                        onPart = { index -> onEditPart(entry, index) },
                        onToggle = { index -> onTogglePart(entry, index) },
                        onPen = { onEntry(entry) },
                    )
                } else {
                    EntryChip(entry) { onEntry(entry) }
                }
            }
        }
    }
    Vanishing(whole, narrow = false) {
        val name = { onName(item.entries) }.takeIf { item.entries.size > 1 }
        val size = BubbleSize(resize, follow)
        val stacked = dishIds.isNotEmpty()
        if (item.timed) TimedBubble(item, chip, name, size, stacked) else PastBubble(item, chip, name, size, stacked)
    }
}

/**
 * Как пузырёк меняет размер.
 *
 * @param resize плавно; `false` — размер ведёт раскрывающееся блюдо
 * @param follow кадр в кадр за содержимым — пока схлопывается место удалённого
 */
private data class BubbleSize(val resize: Boolean, val follow: Boolean)

/** Тёмная карточка пузырька: форма с «хвостом» справа и плавное изменение размера. */
@Composable
private fun Modifier.mealCard(key: String, size: BubbleSize): Modifier = this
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
    .then(
        if (size.resize) {
            Modifier.animateContentSize(if (size.follow) snap() else tween(RESIZE_MS, easing = FastOutSlowInEasing))
        } else {
            Modifier
        }
    )
    .padding(horizontal = BUBBLE_PADDING_H, vertical = BUBBLE_PADDING_V)

@Composable
private fun TimedBubble(
    item: FeedItem.Meal,
    chip: @Composable (DiaryEntryEntity) -> Unit,
    onName: (() -> Unit)?,
    size: BubbleSize,
    /** Есть блюдо — продукты по одному в строке: раскрываясь, блюдо растёт вширь, и соседи перескакивали бы. */
    stacked: Boolean,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Bottom) {
        MealNumbers(item, onName)
        Spacer(Modifier.width(10.dp))
        if (stacked) {
            Column(Modifier.weight(1f, fill = false).mealCard(item.key, size), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.entries.forEach { chip(it) }
                Text(item.time, style = KcalTheme.type.time, color = KcalTheme.colors.onBubble2, modifier = Modifier.align(Alignment.End))
            }
        } else {
            // Еда — потоком, друг за другом, а время — в конце последней строки: ни пустой строки под ним,
            // ни строки на каждый короткий продукт.
            TightFlow(
                maxWidth = TIMED_FLOW_MAX,
                spacing = 6.dp,
                modifier = Modifier.weight(1f, fill = false).mealCard(item.key, size),
                trailing = {
                    Text(
                        item.time,
                        style = KcalTheme.type.time,
                        color = KcalTheme.colors.onBubble2,
                        modifier = Modifier.padding(start = TIME_GAP - 6.dp, bottom = 1.dp),
                    )
                },
            ) { item.entries.forEach { chip(it) } }
        }
    }
}

/** Ширина, по которой сегодняшний поток отвечает на вопрос «сколько тебе нужно»; меряется он по месту в строке. */
private val TIMED_FLOW_MAX = 480.dp

/**
 * Калории и макросы пузырька — слева от него. Макросы всегда в два столбца, «Б Ж» над «У Кл»: три строки —
 * рост пузырька в одну строку, а еда идёт потоком, и пузырёк в строку — обычное дело. Столбиком цифры были бы
 * выше пузырька, а смена раскладки от числа продуктов дёргала бы их при каждом добавлении и удалении.
 */
@Composable
private fun MealNumbers(item: FeedItem.Meal, onName: (() -> Unit)?) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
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
        // Буквы — друг под другом: столбцы ровные по левому краю.
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Column {
                MacroValue(Macro.PROTEIN, item.totals.protCg, onBubble = false)
                MacroValue(Macro.CARB, item.totals.carbCg, onBubble = false)
            }
            Column {
                MacroValue(Macro.FAT, item.totals.fatCg, onBubble = false)
                formatFiber(item.fiber)?.let { fiber -> FiberValue(fiber, colors.fiber.text) }
            }
        }
    }
}

@Composable
private fun PastBubble(
    item: FeedItem.Meal,
    chip: @Composable (DiaryEntryEntity) -> Unit,
    onName: (() -> Unit)?,
    size: BubbleSize,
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
                    .mealCard(item.key, size),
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
                    // у всех продуктов приёма не показывается: ноль был бы неправдой.
                    formatFiber(item.fiber)?.let { fiber ->
                        FiberValue(fiber, colors.fiber.onBubble)
                        Spacer(Modifier.width(12.dp))
                    }
                    // Время — всегда у правого края, а не следом за макросами.
                    Spacer(Modifier.weight(1f))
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
private fun Vanishing(
    gone: Boolean,
    /** Схлопывается и вширь: продукт среди соседей. Весь пузырёк — только по высоте, он во всю ширину ленты. */
    narrow: Boolean,
    content: @Composable () -> Unit,
) {
    val dust = rememberDust()
    val cell = with(LocalDensity.current) { CRUMB.roundToPx() }
    // Доля места, что ещё занята. Рассыпалось — место праха схлопывается само, и соседи съезжают плавно; а
    // не разом в миг, когда запись уходит из дневника. Раз схлопнувшись, назад не раскрывается.
    val left = remember { Animatable(1f) }
    LaunchedEffect(gone) {
        if (gone) {
            dust.scatter(cell)
            left.animateTo(0f, tween(DUST_CLOSE_MS, easing = FastOutSlowInEasing))
        }
    }
    // Снимок для крошек берётся из того, что уже нарисовано, поэтому обёртка стоит всегда.
    Layout({ Box(Modifier.dust(dust)) { content() } }) { measurables, constraints ->
        val placeable = measurables.single().measure(constraints)
        val share = left.value
        val width = if (narrow) (placeable.width * share).roundToInt() else placeable.width
        layout(width, (placeable.height * share).roundToInt()) { placeable.place(0, 0) }
    }
}


private val CRUMB = 2.dp
private const val RESIZE_MS = DISH_RESIZE_MS

/** Продукт внутри пузырька. Тап открывает правку — вес, приём пищи, удаление. */
@Composable
private fun EntryChip(entry: DiaryEntryEntity, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    KcalChip(onClick = onClick, background = colors.chipOnBubble) {
        // Название — одной строкой, а граммы остаются справа целиком.
        OneLineName(
            nameVariants(entry.displayName, entry.shortName, entry.foodRef),
            color = colors.onBubble,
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
 * Название одной строкой: первый из [variants], что влез в ширину, — ширина у всех своя (узкий телефон,
 * крупный шрифт, раскрытый складной). Не влез и самый короткий — многоточие.
 */
@Composable
private fun OneLineName(variants: List<String>, color: Color, modifier: Modifier = Modifier) {
    val style = KcalTheme.type.chip
    // Все варианты в составе, на месте — первый влезший. Не BoxWithConstraints: карточка приёма меряет
    // ширину по содержимому (IntrinsicSize.Max), а он на такой вопрос роняет приложение.
    Layout(
        content = { variants.forEach { Text(it, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0)
        val fits = measurables.indexOfFirst { it.maxIntrinsicWidth(constraints.maxHeight) <= constraints.maxWidth }
        val name = measurables[if (fits >= 0) fits else measurables.lastIndex].measure(loose)
        layout(name.width.coerceAtLeast(constraints.minWidth), name.height) { name.place(0, 0) }
    }
}

/**
 * Своё блюдо в пузырьке — общей плашкой (см. [DishPlaque]): та же, что на странице с компьютера. Блик — за
 * наклоном телефона; долгое нажатие на карточку — вес продукта в этой записи.
 *
 * @param open раскрытое; `null` — собрано
 * @param tree раскрытие этого блюда; `null` — собрано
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
    /** Карандаш у раскрытого — правка всего блюда. */
    onPen: () -> Unit,
) {
    DishPlaque(
        name = entry.feedName,
        grams = entry.grams,
        open = open?.parts?.map { DishCard(it.name, it.grams, it.removed) },
        closing = open?.closing == true,
        warnMs = WARN_MS.toInt(),
        state = tree,
        tilt = rememberTilt(),
        onTap = onTap,
        onToggle = onToggle,
        onEdit = onPart,
        onPen = onPen,
    )
}


/** От трёх грамм клетчатки порция отмечается ростком — столько даёт тарелка гречки. */
private const val FIBER_RICH_PORTION_CG = 300

/** Клетчатка приёма: росток и граммы — её знак везде один, букв «Кл» у неё нет. */
@Composable
private fun FiberValue(fiber: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        SproutIcon(color, size = 10.dp)
        Text(fiber, style = KcalTheme.type.macro.copy(fontWeight = FontWeight.W700), color = color)
    }
}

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
        // короткое «Записал 82,4 кг» в широком пузыре — полэкрана пустоты. Длинной реплике —
        // вся строка до корзинки: узкий столбик из коротких строк читается хуже.
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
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
            if (onHide != null) HideButton(onHide, Modifier.align(Alignment.Top)) else Spacer(Modifier.size(HIDE_SLOT))
        }
        if (trailing != null) {
            // Вплотную к пузырю, как в мессенджере: кнопка — про это сообщение, а не отдельно стоящая.
            Spacer(Modifier.width(4.dp))
            trailing()
        } else if (onHide == null && !hideLater) {
            // Без корзинки пузырёк всё равно не доходит до края: со стороны собеседника — воздух.
            Spacer(Modifier.width(HIDE_SLOT))
        }
    }
}

/** Место корзинки рядом с пузырьком. */
private val HIDE_SLOT = 36.dp

/** Корзинка: убрать сообщение из переписки. */
@Composable
private fun HideButton(onHide: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(HIDE_SLOT).clip(CircleShape).clickable(onClick = onHide),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Default.Delete,
            contentDescription = "Удалить",
            tint = KcalTheme.colors.text3.copy(alpha = HIDE_ALPHA),
            modifier = Modifier.size(17.dp),
        )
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
                "Напиши, что было на тарелке, — например, «гречка 200, яйцо 2». Цифры посчитаем сами.",
                Modifier.padding(top = 8.dp),
            )
        }
        item.outline?.let { outline ->
            BubbleText(outlineSentence(outline), Modifier.padding(top = 4.dp))
            DayOutlineBar(outline, Modifier.padding(top = 8.dp))
        }
        // Лента — переписка: цель задана — кнопка не пропадает, а гаснет с галочкой.
        if (item.needsGoal || item.intro) {
            Box(Modifier.padding(top = 8.dp)) {
                AnswerChip(SET_GOAL_ANSWER, chosen = if (item.needsGoal) null else true, primary = true, onClick = onSetGoal)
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

/**
 * Кнопка ответа — в строке со временем; строка этой высоты и после ответа — пузырёк не прыгает.
 * 40 dp: в 32 две кнопки рядом — «да» и «нет» — путались под пальцем.
 */
private const val ANSWER_DP = 40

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
        if (item.told == null) {
            BubbleTitle("${gap.meal.title} был?")
            BubbleText(
                "Обычно ты ${mealVerb(gap.meal)} около ${formatHour(gap.typicalHour)}, " +
                    "а сегодня ${gap.meal.genitive} в дневнике нет. " +
                    "Если был — добавь одним тапом.",
                Modifier.padding(top = 4.dp),
            )
        }
        FlowRow(
            modifier = Modifier.padding(top = if (item.told == null) 8.dp else 0.dp),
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
 *
 * Подсказку можно не хотеть: «Не предлагай» гасит варианты и отмечается галочкой, а сама
 * подсказка месяц молчит. Корзинка встаёт после ответа — место под неё держится заранее.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemainingBubble(
    item: FeedItem.Remaining,
    onPick: (PlanOption) -> Unit,
    onDecline: () -> Unit,
    onHide: (() -> Unit)? = null,
) {
    val plan = item.plan
    val declined = item.declined

    IncomingBubble(item, onHide = onHide, hideLater = true) {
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
                OptionChip(option, enabled = !declined) { onPick(option) }
            }
            AnswerChip("Не предлагай", chosen = if (declined) true else null, primary = false, onClick = onDecline)
        }
    }
}

/**
 * Съедено больше цели. Констатация, а не оценка поступка, см. [overText].
 */
@Composable
fun OverBubble(item: FeedItem.Over) {
    IncomingBubble(item) {
        BubbleText(overText(item.overKcal, item.past))
    }
}

/** Прошлый день без записей: что можно сделать прямо здесь. */
@Composable
fun EmptyDayBubble(item: FeedItem.EmptyDay) {
    IncomingBubble(item) {
        BubbleText(EMPTY_DAY_TEXT)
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
            Text(ADD_FOOD_ANSWER, style = KcalTheme.type.chip, color = colors.onBubble)
        }
        // Нейросеть — четвёртый выход, и только по просьбе: разбор идёт секунды
        // и греет телефон, а запускать его на каждую паузу в наборе незачем.
        Unfold(item.assist.takeIf { it == Assist.OFFER || it == Assist.THINKING }) { assist ->
            val thinking = assist == Assist.THINKING
            KcalChip(
                onClick = if (thinking) null else onAsk,
                background = if (thinking) colors.chip else colors.bubble,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(
                    if (thinking) "Разбираю…" else ASK_AI_ANSWER,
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

/**
 * Еда, отправленная другому, — справа, как всё, что делает человек, но светлее записей: себе она не записана.
 *
 * Пометка меняется на месте. Самая длинная держит ширину с самого начала — карточка не дёргается,
 * когда друг ответил.
 */
@Composable
fun SentBubble(item: FeedItem.Sent, onAgain: () -> Unit, onHide: (() -> Unit)? = null) {
    val colors = KcalTheme.colors
    val shape = RoundedCornerShape(
        topStart = KcalShapes.bubble,
        topEnd = KcalShapes.bubble,
        bottomEnd = KcalShapes.bubbleTail,
        bottomStart = KcalShapes.bubble,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        if (onHide != null) HideButton(onHide, Modifier.align(Alignment.Top))
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .speechObstacle("bubble:${item.key}")
                .clip(shape)
                .background(colors.surface)
                .then(if (item.state == SentState.FAILED) Modifier.clickable(onClickLabel = "Отправить ещё раз", onClick = onAgain) else Modifier)
                .padding(horizontal = BUBBLE_PADDING_H, vertical = BUBBLE_PADDING_V),
            horizontalAlignment = Alignment.End,
        ) {
            BubbleText(item.text)
            Row(horizontalArrangement = Arrangement.spacedBy(TIME_GAP)) {
                item.state.mark?.let { mark ->
                    Box(contentAlignment = Alignment.CenterEnd) {
                        SentState.entries.forEach { other ->
                            other.mark?.let { Text(it, style = KcalTheme.type.time, modifier = Modifier.alpha(0f).clearAndSetSemantics { }) }
                        }
                        Text(
                            mark,
                            style = KcalTheme.type.time,
                            color = when (item.state) {
                                SentState.ACCEPTED -> colors.carb.text
                                SentState.FAILED -> colors.text
                                else -> colors.text2
                            },
                        )
                    }
                }
                Text(item.time, style = KcalTheme.type.time, color = colors.text3)
            }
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
fun ReplyBubble(item: FeedItem.Reply, onHide: (() -> Unit)? = null) {
    IncomingBubble(item, onHide = onHide) {
        BubbleText(item.text, time = item.time)
    }
}

/**
 * Запись удалена — и её можно вернуть.
 *
 * Удаление в шите идёт без вопроса «вы уверены?», а значит, отмена обязана
 * быть под рукой: случайный тап не должен стирать завтрак насовсем. Вернули —
 * реплика остаётся, а «Верни» гаснет с галочкой.
 */
@Composable
fun DeletedBubble(item: FeedItem.Deleted, onUndo: () -> Unit, onHide: () -> Unit) {
    val colors = KcalTheme.colors

    IncomingBubble(item, onHide = onHide) {
        // Время — в строку с кнопкой, у правого края: своей строки ему не нужно.
        Column(Modifier.width(IntrinsicSize.Max)) {
            BubbleText(deletedText(item.entries))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                AnswerChip(UNDO_ANSWER, chosen = if (item.restored) true else null, primary = true, onClick = onUndo)
                Spacer(Modifier.weight(1f).widthIn(min = TIME_GAP))
                Text(item.time, style = KcalTheme.type.time, color = colors.text3)
            }
        }
    }
}

/** «Удалил «Кола · 300 г»», а удалённых подряд — по названиям: «Удалил «Кола», «Орех» и ещё 2». */
internal fun deletedText(entries: List<DiaryEntryEntity>): String {
    if (entries.size == 1) return "Удалил «${entries.single().feedName} · ${formatGrams(entries.single().grams)}»"
    val named = entries.take(DELETED_NAMED).joinToString { "«${it.feedName}»" }
    val more = entries.size - DELETED_NAMED
    return "Удалил $named" + if (more > 0) " и ещё $more" else ""
}

private const val DELETED_NAMED = 3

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
    val (yes, no) = askAnswers(item.question)
    IncomingBubble(item, onHide = onHide, hideLater = true) {
        Answerable(item.choice, yes, no, onYes, onNo, item.text, item.time)
    }
}

/**
 * Кнопки «да» и «нет» под вопросом — слова человека в переписке: «Скажу», а не безличное «Сказать».
 * Отвечают на сам вопрос: на «Считать шаги телефона?» — «Считай», просьбой Зёрнышку.
 */
internal fun askAnswers(question: MascotQuestion): Pair<String, String> = when (question) {
    MascotQuestion.NAME -> "Скажу" to "Не скажу"
    MascotQuestion.WRITE -> "Пишите" to "Не надо"
    MascotQuestion.STEPS -> "Считай" to "Не надо"
    MascotQuestion.REPEAT -> "Как вчера" to "Нет"
    MascotQuestion.WEB -> "Расскажи" to "Не сейчас"
    MascotQuestion.SHARE -> "Расскажи" to "Не сейчас"
    MascotQuestion.YESTERDAY -> "Давай" to "Не помню"
    MascotQuestion.WEIGHT -> "Расскажи" to "Не надо"
    MascotQuestion.DISH -> "Расскажи" to "Не сейчас"
    MascotQuestion.WIDGET -> "Заходи" to "Не надо"
    MascotQuestion.WIDGET_TRIO -> "Заходите" to "Не надо"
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
        Answerable(item.choice, OFFER_ANSWERS.first, OFFER_ANSWERS.second, onYes, onNo, peerOffer(item.fromName, item.food, item.grams), item.time)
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
        Answerable(item.choice, BROWSER_ANSWERS.first, BROWSER_ANSWERS.second, onYes, onNo, browserAsks(item.label, item.code), item.time)
    }
}

/**
 * Реплика с ответом в две тихие кнопки рядом со временем: галочка — да, крестик — нет. Пузырёк не растёт
 * и не кричит цветом; слова ответов — подпись для экранного диктора. Ответили — на месте кнопок остаётся
 * выбранное словом («✓ Скажу»), и второй тап ничего не запускает.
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
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(20.dp))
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
 * кнопки гаснут, выбранная отмечена — после «Отправляй» под ним встаёт итог. Убирает его корзинка,
 * и только отвеченный.
 */
@Composable
fun OutboxBubble(item: FeedItem.Outbox, onSend: () -> Unit, onDecline: () -> Unit, onHide: (() -> Unit)? = null) {
    val answered = item.sending || item.done || item.declined
    // Корзинка встаёт после ответа — место под неё держится заранее, текст не переносится заново.
    IncomingBubble(item, onHide = onHide, hideLater = true) {
        BubbleText(outboxOffer(item.count))
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnswerChip(
                text = if (item.sending) "Отправляю…" else SEND_ANSWER,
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
private fun OptionChip(option: PlanOption, enabled: Boolean, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    KcalChip(onClick = if (enabled) onClick else null, background = colors.chip) {
        Text(
            option.items.joinToString(" + ") { "${it.displayName} ${formatGrams(it.servingG ?: 0)}" },
            style = KcalTheme.type.chip,
            color = if (enabled) colors.text else colors.text3,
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

/*
 * Слова кнопок-ответов. Говорит ими человек: после ответа кнопка остаётся в переписке
 * его репликой, поэтому «Запиши» и «Верни», а не «Записать» и «Вернуть».
 */

/** На «Записать?» от соседа. */
internal val OFFER_ANSWERS = "Запиши" to "Не надо"

/** На просьбу браузера пустить его в дневник. */
internal val BROWSER_ANSWERS = "Пусти" to "Не пускай"

internal const val SET_GOAL_ANSWER = "Задам цель"

/** На «Добавим?» — тем же словом. */
internal const val ADD_FOOD_ANSWER = "Добавим"
internal const val ASK_AI_ANSWER = "Разбери нейросетью"
internal const val UNDO_ANSWER = "Верни"
internal const val SEND_ANSWER = "Отправляй"

/** Прошлый день без записей. Число стоит разделителем над репликой, приём — над строкой ввода: пересказывать их незачем. */
internal const val EMPTY_DAY_TEXT = "За этот день записей нет. Напиши, что было, — запишу сюда."
