package n7.kcalai.web

import n7.kcalai.ui.DishSpring
import n7.kcalai.ui.DishPlaque
import n7.kcalai.ui.DishCard
import n7.kcalai.ui.DISH_WARN_MS
import n7.kcalai.ui.DISH_RESIZE_MS
import n7.kcalai.ui.DISH_RESEAL_MS
import n7.kcalai.model.Tilt
import kotlinx.coroutines.delay
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.State
import androidx.compose.material.icons.filled.Edit
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import n7.kcalai.webapi.minute
import n7.kcalai.webapi.bubbles
import n7.kcalai.ui.TightFlow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.browser.window
import kotlinx.datetime.LocalDate
import n7.kcalai.model.MealType
import n7.kcalai.model.dayLabel
import n7.kcalai.model.formatCentigrams
import n7.kcalai.model.formatFiber
import n7.kcalai.model.formatGrams
import n7.kcalai.model.title
import n7.kcalai.ui.Crumbling
import n7.kcalai.ui.CapsLabel
import n7.kcalai.ui.KcalShapes
import n7.kcalai.ui.KcalTheme
import n7.kcalai.ui.Macro
import n7.kcalai.ui.colors
import n7.kcalai.ui.letter
import n7.kcalai.ui.mascot.MascotFigure
import n7.kcalai.ui.mascot.MascotPose
import n7.kcalai.ui.mascot.macro
import n7.kcalai.webapi.PageLine
import n7.kcalai.webapi.WebSaid
import n7.kcalai.webapi.PageState
import n7.kcalai.webapi.ToPhone
import n7.kcalai.webapi.WEB_GRAMS_MAX
import n7.kcalai.webapi.WEB_NAME_MAX
import n7.kcalai.webapi.WebEntry
import n7.kcalai.webapi.stepGrams
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import n7.kcalai.webapi.fiber
import n7.kcalai.webapi.line
import n7.kcalai.webapi.peersLine
import n7.kcalai.webapi.totals

/** Ширина пузырька приёма: как в мессенджере, реплика не тянется от края до края. */
private const val BUBBLE_WIDTH = 0.82f
private const val SEPARATOR_DP = 10

/** Плашки под подписями: почти цвет страницы — над миром прогулки они читаются, а дома их не видно. */
internal const val PLATE_ALPHA = 0.9f

/** Строка ленты: разделитель дня, приём или реплика персонажа. */
private sealed interface FeedRow {
    val key: String

    data class Separator(val label: String) : FeedRow {
        override val key get() = "separator"
    }

    data class Meal(val meal: MealType?, val entries: List<WebEntry>) : FeedRow {
        override val key get() = "meal-${entries.first().id}"
    }

    data class Said(val line: PageLine, val links: List<Pair<String, String>> = emptyList()) : FeedRow {
        override val key get() = "said-${line.mascot}"
    }

    /** Итог прогулки: его сказал персонаж в ленте телефона, и он там остаётся — как переписка. */
    data class Walked(val said: WebSaid) : FeedRow {
        override val key get() = "walked-${said.minute}-${said.text.hashCode()}"
    }
}

/**
 * Лента дня — переписка, прижатая к строке ввода: мало записей — они внизу, у поля,
 * как в мессенджере; новая запись — лента доезжает до неё.
 */
@Composable
fun Feed(diary: PageState.Diary, link: PhoneLink, modifier: Modifier) {
    val day = diary.day
    var editing by remember { mutableStateOf<Long?>(null) }
    /** Пузырёк, которому сейчас дают название, — по его первой записи. */
    var naming by remember { mutableStateOf<Long?>(null) }
    // Раскрытое блюдо — как в приложении: одно на ленту, собирается само, когда с ним ничего не делают, а перед
    // этим по плёнке пробегает блик. Пока правят его вес — ждёт.
    var openDish by remember { mutableStateOf<Long?>(null) }
    var closing by remember { mutableStateOf(false) }
    var touched by remember { mutableStateOf(0) }
    val open = openDish?.takeIf { id -> day.entries.any { it.id == id && it.parts != null } }
    LaunchedEffect(open, touched, editing) {
        closing = false
        if (open == null || editing != null) return@LaunchedEffect
        delay(DISH_RESEAL_MS - DISH_WARN_MS)
        closing = true
        delay(DISH_WARN_MS)
        openDish = null
        closing = false
    }
    // Блик на плёнке блюда — за мышью: у компьютера наклона нет.
    val tilt = remember { mutableStateOf(Tilt.FLAT) }
    val rows = buildList {
        add(FeedRow.Separator(dayLabel(LocalDate.fromEpochDays(day.date), LocalDate.fromEpochDays(day.today))))
        // Сегодня реплики стоят между пузырьками по времени; у прошлого дня времени записей нет — после них.
        val said = day.said.sortedBy { it.minute }.toMutableList()
        day.bubbles().forEach { bubble ->
            if (bubble.meal == null) {
                val first = bubble.entries.first().minute
                while (said.isNotEmpty() && said.first().minute <= first) add(FeedRow.Walked(said.removeAt(0)))
            }
            add(FeedRow.Meal(bubble.meal, bubble.entries))
        }
        said.forEach { add(FeedRow.Walked(it)) }
        // Персонажи говорят последними, у поля: это ответ на то, что сейчас на экране.
        diary.line()?.let { add(FeedRow.Said(it)) }
        diary.peersLine()?.let { add(FeedRow.Said(it, day.peers.map { peer -> peer.name to peer.url })) }
    }
    val list = rememberLazyListState()
    LaunchedEffect(rows.size, day.entries.size) { list.animateScrollToItem(rows.lastIndex.coerceAtLeast(0)) }

    LazyColumn(
        modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val position = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull()?.position ?: continue
                        tilt.value = Tilt(
                            x = (position.x / size.width * 2f - 1f).coerceIn(-1f, 1f),
                            y = (position.y / size.height * 2f - 1f).coerceIn(-1f, 1f),
                        )
                    }
                }
            },
        state = list,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
    ) {
        items(rows, key = { it.key }) { row ->
            // Удалённое пропадает сразу, как в ленте приложения: затухающий пузырёк повисал
            // призраком поверх новых строк, когда лента становилась короче экрана.
            // Сдвиг соседей — без своей пружины: пузырёк раскрытого блюда растёт плавно сам, и соседи идут за ним
            // кадр в кадр, как в приложении.
            Box(Modifier.animateItem(fadeOutSpec = null, placementSpec = null)) {
                when (row) {
                    // Подпись дня — на своей плашке цвета страницы: читается и над миром прогулки без стекла.
                    is FeedRow.Separator -> CapsLabel(
                        row.label,
                        modifier = Modifier
                            .fillMaxWidth()
                            .wrapContentWidth(Alignment.CenterHorizontally)
                            .clip(RoundedCornerShape(SEPARATOR_DP.dp))
                            .background(KcalTheme.colors.bg.copy(alpha = PLATE_ALPHA))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    is FeedRow.Meal -> MealBubble(
                        meal = row.meal,
                        entries = row.entries,
                        editing = editing,
                        onEdit = { id -> editing = id },
                        onGrams = { id, grams -> link.send(ToPhone.SetGrams(id, grams)) },
                        onDelete = { id -> link.send(ToPhone.Delete(id)) },
                        naming = naming == row.entries.first().id,
                        onName = { naming = row.entries.first().id }.takeIf { row.entries.size > 1 },
                        onNamed = { name ->
                            name?.let { link.send(ToPhone.SaveDish(row.entries.map { it.id }, it)) }
                            naming = null
                        },
                        dish = DishView(
                            open = open,
                            closing = closing,
                            tilt = tilt,
                            onTap = { id -> openDish = if (openDish == id) null else id },
                            onToggle = { id, index ->
                                link.send(ToPhone.TogglePart(id, index))
                                touched++
                            },
                        ),
                    )
                    is FeedRow.Said -> IncomingLine(row.line, links = row.links)
                    // Корзинка рассыпает реплику на крошки, и только потом она уходит — здесь и на телефоне.
                    is FeedRow.Walked -> Crumbling(onHide = { link.send(ToPhone.Hide(row.said.id)) }) { hide ->
                        IncomingLine(PageLine(row.said.mascot, row.said.text), onHide = hide)
                    }
                }
            }
        }
    }
}

/**
 * Пузырёк еды, как в приложении: сегодняшний — только еда и время, калории и макросы слева от него;
 * прошлого дня — приём с названием и цифрами внутри. Клик по цифрам — назвать пузырёк своим блюдом:
 * поле названия встаёт над ним.
 */
@Composable
private fun MealBubble(
    meal: MealType?,
    entries: List<WebEntry>,
    editing: Long?,
    onEdit: (Long?) -> Unit,
    onGrams: (Long, Int) -> Unit,
    onDelete: (Long) -> Unit,
    naming: Boolean,
    /** Клик по цифрам; `null` — продукт один, и блюда из него не бывает. */
    onName: (() -> Unit)?,
    /** Название дано; `null` — передумали. */
    onNamed: (String?) -> Unit,
    dish: DishView,
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (naming) DishNamer(onNamed)
        MealCard(meal, entries, editing, onEdit, onGrams, onDelete, onName, dish)
    }
}

/**
 * Своё блюдо на странице — та же плашка, что в приложении: раскрывается кликом, продукты зачёркиваются
 * кликом по карточке, правится карандашом у времени.
 *
 * @param open раскрытое блюдо ленты — по записи; `null` — все собраны
 */
private class DishView(
    val open: Long?,
    val closing: Boolean,
    val tilt: State<Tilt>,
    val onTap: (Long) -> Unit,
    val onToggle: (Long, Int) -> Unit,
)

@Composable
private fun MealCard(
    meal: MealType?,
    entries: List<WebEntry>,
    editing: Long?,
    onEdit: (Long?) -> Unit,
    onGrams: (Long, Int) -> Unit,
    onDelete: (Long) -> Unit,
    onName: (() -> Unit)?,
    dish: DishView,
) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
    val totals = entries.totals()
    val time = entries.firstOrNull()?.time.orEmpty()
    // У каждого блюда пузырька своё раскрытие: другое блюдо — одно собирается, другое раскрывается.
    val trees = remember { HashMap<Long, MutableTransitionState<Boolean>>() }
    entries.filter { it.parts != null }.forEach { entry ->
        val state = trees.getOrPut(entry.id) { MutableTransitionState(false) }
        val target = dish.open == entry.id
        if (state.targetState != target) state.targetState = target
    }
    // Раскрыто блюдо этого пузырька — у времени карандаш: правка веса всей записи.
    val pen = entries.firstOrNull { it.id == dish.open && editing != it.id }?.let { open -> { onEdit(open.id) } }
    val chips: @Composable () -> Unit = {
        entries.forEach { entry ->
            key(entry.id) {
                val parts = entry.parts
                if (parts != null && editing != entry.id) {
                    DishPlaque(
                        name = entry.name,
                        grams = entry.grams,
                        open = parts.takeIf { dish.open == entry.id }?.map { DishCard(it.name, it.grams, it.removed) },
                        closing = dish.closing && dish.open == entry.id,
                        warnMs = DISH_WARN_MS.toInt(),
                        state = trees[entry.id],
                        tilt = dish.tilt,
                        onTap = { dish.onTap(entry.id) },
                        onToggle = { index -> dish.onToggle(entry.id, index) },
                        // На большом экране та же полоса бьёт в глаза — здесь она вдвое тише.
                        shine = WEB_SHINE,
                    )
                } else if (editing == entry.id) {
                    EntryEditor(
                        entry = entry,
                        onDone = { grams ->
                            grams?.let { onGrams(entry.id, it) }
                            onEdit(null)
                        },
                        onDelete = {
                            onDelete(entry.id)
                            onEdit(null)
                        },
                    )
                } else {
                    EntryChip(entry, onClick = { onEdit(entry.id) })
                }
            }
        }
    }
    val macros: @Composable (onBubble: Boolean) -> Unit = { onBubble ->
        MacroValue(Macro.PROTEIN, totals.protCg, onBubble)
        MacroValue(Macro.FAT, totals.fatCg, onBubble)
        MacroValue(Macro.CARB, totals.carbCg, onBubble)
        // Клетчатка — следом за углеводами, цветом хохолка Зёрнышка. Неизвестная у всех — не показывается.
        formatFiber(entries.fiber())?.let { fiber ->
            Text("Кл $fiber", style = type.macro.copy(fontWeight = FontWeight.W700), color = if (onBubble) colors.fiber.onBubble else colors.fiber.text)
        }
    }
    val card = Modifier
        .clip(
            RoundedCornerShape(
                topStart = KcalShapes.bubble,
                topEnd = KcalShapes.bubble,
                bottomEnd = KcalShapes.bubbleTail,
                bottomStart = KcalShapes.bubble,
            )
        )
        .background(colors.bubble)
        .padding(horizontal = 16.dp, vertical = 14.dp)

    if (meal == null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Bottom) {
            // Своя плашка: над миром прогулки цифры должны читаться и без стекла.
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    // Цифры — итог всего пузырька: клик по ним делает из него блюдо.
                    .then(
                        if (onName != null) {
                            Modifier.press(RoundedCornerShape(KcalShapes.chip), colors.text.copy(alpha = HOVER_ALPHA), onName)
                        } else {
                            Modifier
                        }
                    )
                    .clip(RoundedCornerShape(KcalShapes.chip))
                    .background(colors.bg.copy(alpha = PLATE_ALPHA))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${totals.kcal}", style = type.number, color = colors.text)
                    Text("ккал", style = type.label, color = colors.text3)
                }
                if (entries.size > 1) {
                    Column(horizontalAlignment = Alignment.End) { macros(false) }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { macros(false) }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(card, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chips()
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.Bottom) {
                    DishPen(pen)
                    Text(time, style = type.time, color = colors.onBubble2)
                }
            }
        }
        return
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = maxWidth * BUBBLE_WIDTH - 16.dp * 2
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(BUBBLE_WIDTH)
                    .wrapContentWidth(Alignment.End)
                    .width(IntrinsicSize.Max)
                    .then(card),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = if (onName != null) {
                        Modifier.press(RoundedCornerShape(8.dp), colors.onBubble.copy(alpha = HOVER_ALPHA), onName)
                    } else {
                        Modifier
                    },
                ) {
                    // Перекус приглушён, как в приложении: это не полноценный приём пищи.
                    Text(meal.title, style = type.bubbleTitle, color = if (meal == MealType.SNACK) colors.onBubble2 else colors.onBubble)
                    Spacer(Modifier.width(9.dp))
                    Text("${totals.kcal} ккал", style = type.numberSmall, color = colors.onBubble2)
                }
                // Есть блюдо — продукты по одному в строке: раскрываясь, оно растёт вширь, и в строках вперемешку
                // соседи перескакивали бы со строки на строку.
                if (entries.any { it.parts != null }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
                } else {
                    TightFlow(maxWidth = room, spacing = 7.dp) { chips() }
                }
                // Время — всегда у правого края, а не следом за макросами.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    macros(true)
                    Spacer(Modifier.weight(1f))
                    DishPen(pen)
                    if (time.isNotEmpty()) Text(time, style = type.time, color = colors.onBubble2)
                }
            }
        }
    }
}

/**
 * Карандаш у времени — правка веса всей записи, пока блюдо раскрыто. Место под ним растёт и сжимается вместе с
 * пузырьком: он выше подписи времени, и появлявшийся разом, он дёргал бы низ пузырька.
 */
@Composable
private fun DishPen(onPen: (() -> Unit)?) {
    val colors = KcalTheme.colors
    var last by remember { mutableStateOf<(() -> Unit)?>(null) }
    if (onPen != null) last = onPen
    AnimatedVisibility(
        visible = onPen != null,
        enter = expandIn(tween(DISH_RESIZE_MS, easing = FastOutSlowInEasing), expandFrom = Alignment.BottomEnd) +
            fadeIn(tween(PEN_FADE_MS)) + scaleIn(tween(PEN_MS, easing = DishSpring), initialScale = 0.6f),
        exit = shrinkOut(tween(DISH_RESIZE_MS, easing = FastOutSlowInEasing), shrinkTowards = Alignment.BottomEnd) + fadeOut(tween(PEN_FADE_MS)),
    ) {
        Icon(
            Icons.Default.Edit,
            contentDescription = "Правка блюда",
            tint = colors.onBubble,
            modifier = Modifier
                .padding(end = 8.dp)
                .press(CircleShape, colors.onBubble.copy(alpha = HOVER_ALPHA)) { last?.invoke() }
                .background(colors.chipOnBubble)
                .padding(8.dp)
                .size(15.dp),
        )
    }
}

/** Блик плёнки блюда на странице — тише, чем на телефоне. */
private const val WEB_SHINE = 0.45f
private const val PEN_MS = 460
private const val PEN_FADE_MS = 200

/** Продукт в пузырьке: название и вес. Клик — правка порции на месте, удаление — там же, словом. */
@Composable
private fun EntryChip(entry: WebEntry, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    Row(
        modifier = Modifier
            .enter()
            .press(RoundedCornerShape(KcalShapes.chip), colors.onBubble.copy(alpha = HOVER_ALPHA), onClick)
            .background(colors.chipOnBubble)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            entry.name,
            style = KcalTheme.type.chip,
            color = colors.onBubble,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 280.dp),
        )
        Text(
            "· ${formatGrams(entry.grams)}",
            style = KcalTheme.type.time,
            color = colors.onBubble2,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/**
 * Правка порции на месте — как шит правки в приложении, только в пузырьке: вес полем и шагами по десять,
 * под ним — сколько выйдет. Enter или «Сохранить» — сохранить, Esc или клик мимо — по фону, ленте, строке
 * ввода — оставить как было. «Удалить» — словом, а не крестиком: крестик читается как «закрыть».
 *
 * @param onDone новые граммы; `null` — правку отменили
 */
@Composable
private fun EntryEditor(entry: WebEntry, onDone: (Int?) -> Unit, onDelete: () -> Unit) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
    var typed by remember {
        val grams = entry.grams.toString()
        mutableStateOf(TextFieldValue(grams, selection = TextRange(0, grams.length)))
    }
    val grams = typed.text.toIntOrNull()?.takeIf { it in 1..WEB_GRAMS_MAX }
    val totals = entry.at(grams ?: 0)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun step(by: Int) {
        val next = stepGrams(grams, by).toString()
        typed = TextFieldValue(next, selection = TextRange(next.length))
    }

    Column(
        modifier = Modifier
            .dismissOutside { onDone(null) }
            .enter()
            .width(EDITOR_DP.dp)
            .clip(RoundedCornerShape(KcalShapes.chip))
            .background(colors.surface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(entry.name, style = type.chip, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        // Вес — посередине, шаги по бокам; поле одной ширины при любом числе — кнопки не съезжают.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            StepChip("−$GRAMS_STEP") { step(-GRAMS_STEP) }
            Row(verticalAlignment = Alignment.Bottom) {
                BasicTextField(
                    value = typed,
                    onValueChange = { value -> typed = value.copy(text = value.text.filter(Char::isDigit).take(5)) },
                    singleLine = true,
                    textStyle = type.number.copy(fontSize = GRAMS_SP.sp, lineHeight = GRAMS_SP.sp, color = colors.text, textAlign = TextAlign.End),
                    cursorBrush = SolidColor(colors.text),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .width(GRAMS_FIELD_DP.dp)
                        .focusRequester(focus)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.Enter, Key.NumPadEnter -> {
                                    grams?.let(onDone)
                                    true
                                }
                                Key.Escape -> {
                                    onDone(null)
                                    true
                                }
                                else -> false
                            }
                        },
                )
                Text("г", style = type.title, color = colors.text3, modifier = Modifier.padding(start = 2.dp, bottom = 2.dp))
            }
            StepChip("+$GRAMS_STEP") { step(GRAMS_STEP) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${totals.kcal} ккал", style = type.number, color = colors.text2)
            Spacer(Modifier.weight(1f))
            MacroValue(Macro.PROTEIN, totals.protCg, onBubble = false)
            MacroValue(Macro.FAT, totals.fatCg, onBubble = false)
            MacroValue(Macro.CARB, totals.carbCg, onBubble = false)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Удалить",
                style = type.chip,
                color = colors.error,
                modifier = Modifier
                    .press(RoundedCornerShape(KcalShapes.chip), colors.error.copy(alpha = HOVER_ALPHA), onDelete)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
            Spacer(Modifier.weight(1f))
            PageChip("Сохранить", primary = grams != null, onClick = { grams?.let(onDone) })
        }
    }
}

/** Шаг веса — кнопкой, без клавиатуры. */
@Composable
private fun StepChip(text: String, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    Text(
        text,
        style = KcalTheme.type.number,
        color = colors.text,
        modifier = Modifier
            .press(RoundedCornerShape(KcalShapes.chip), colors.text.copy(alpha = HOVER_ALPHA), onClick)
            .background(colors.chip)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/** Правка порции — одной ширины, что бы ни набрали: соседи в пузырьке не прыгают. */
private const val EDITOR_DP = 300
private const val GRAMS_STEP = 10
private const val GRAMS_FIELD_DP = 76
private const val GRAMS_SP = 24

/**
 * Название для пузырька — полем над ним, сразу с фокусом: Enter — сохранить блюдом, Esc или клик мимо (по фону,
 * ленте, строке ввода) — передумать.
 */
@Composable
private fun DishNamer(onDone: (String?) -> Unit) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
    var typed by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val ready = typed.isNotBlank()

    Row(
        modifier = Modifier
            .dismissOutside { onDone(null) }
            .clip(RoundedCornerShape(KcalShapes.chip))
            .background(colors.surface)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(DISH_NAME_DP.dp)) {
            if (typed.isEmpty()) Text("Как назвать?", style = type.body, color = colors.text3)
            BasicTextField(
                value = typed,
                onValueChange = { typed = it.take(WEB_NAME_MAX) },
                singleLine = true,
                textStyle = type.body.copy(color = colors.text),
                cursorBrush = SolidColor(colors.text),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Enter, Key.NumPadEnter -> {
                                if (ready) onDone(typed.trim())
                                true
                            }
                            Key.Escape -> {
                                onDone(null)
                                true
                            }
                            else -> false
                        }
                    },
            )
        }
        Spacer(Modifier.width(8.dp))
        PageChip("Сохранить блюдом", primary = ready, onClick = { if (ready) onDone(typed.trim()) })
    }
}

private const val DISH_NAME_DP = 220

@Composable
private fun MacroValue(macro: Macro, centigrams: Int, onBubble: Boolean) {
    val palette = macro.colors()
    Text("${macro.letter} ${formatCentigrams(centigrams)}", style = KcalTheme.type.macro, color = if (onBubble) palette.onBubble else palette.text)
}

/**
 * Реплика персонажа — слева, с ним самим у хвостика пузырька, как в ленте приложения.
 *
 * @param action главный ответ — тёмный чипс; [links] — ссылки на чужие страницы
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IncomingLine(
    line: PageLine?,
    action: Pair<String, () -> Unit>? = null,
    links: List<Pair<String, String>> = emptyList(),
    /** Корзинка: убрать реплику из переписки — на странице и на телефоне. */
    onHide: (() -> Unit)? = null,
) {
    val colors = KcalTheme.colors
    if (line == null) return
    key(line) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            MascotFigure(line.mascot, MascotPose.WAVE, Modifier.size(54.dp, 45.dp))
            Spacer(Modifier.width(6.dp))
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(BUBBLE_WIDTH)
                    .wrapContentWidth(Alignment.Start)
                    .enter()
                    .clip(
                        RoundedCornerShape(
                            topStart = KcalShapes.bubble,
                            topEnd = KcalShapes.bubble,
                            bottomEnd = KcalShapes.bubble,
                            bottomStart = KcalShapes.bubbleTail,
                        )
                    )
                    .background(colors.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(line.text, style = KcalTheme.type.body, color = colors.text, modifier = Modifier.weight(1f, fill = false))
                    if (onHide != null) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Удалить",
                            tint = colors.text3,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .press(RoundedCornerShape(8.dp), colors.text.copy(alpha = HOVER_ALPHA), onHide)
                                .padding(2.dp)
                                .size(16.dp),
                        )
                    }
                }
                if (action != null || links.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        action?.let { (text, onClick) -> PageChip(text, primary = true, onClick = onClick) }
                        links.forEach { (name, url) -> PageChip(name, primary = false, onClick = { window.open(url, "_blank") }) }
                    }
                }
            }
        }
    }
}

