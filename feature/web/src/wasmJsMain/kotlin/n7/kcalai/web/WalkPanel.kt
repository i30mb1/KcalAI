package n7.kcalai.web

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.KeyboardType
import n7.kcalai.model.DEFAULT_HEIGHT_CM
import n7.kcalai.model.TreadmillSample
import n7.kcalai.model.heightInput
import n7.kcalai.model.stepsGoalInput
import n7.kcalai.ui.KcalTheme
import n7.kcalai.webapi.WebDay
import n7.kcalai.webapi.WebWalk
import n7.kcalai.model.clockLabel
import n7.kcalai.model.durationLabel
import n7.kcalai.model.kmLabel
import n7.kcalai.model.speedLabel
import n7.kcalai.webapi.stepsPerSecond
import n7.kcalai.webapi.stepsShown
import n7.kcalai.model.stepsLabel
import n7.kcalai.ui.tightGroups
import n7.kcalai.model.timerLabel
import n7.kcalai.ui.filterInput
import n7.kcalai.ui.rememberExternalTextField

/**
 * Шагомер дня: шаги к цели, темп, путь и время прогулки, полоса суток — когда ходили, и прогулки
 * дня с их темпом. Фон свой, плотный: читается и над миром прогулки без стекла.
 *
 * На широком экране он стоит отдельной панелью в поле справа от колонки ([docked]) — всегда раскрыт,
 * место там свободно. На узком поля нет: окошко в углу ленты, раскрыто само, пока идут, а стоят —
 * от него остаётся плашка с шагами дня, тап раскрывает снова. Шагов и дорожки нет — нет и окошка.
 *
 * Цель шагов и рост правятся здесь же: тап по «/ 8 000» — число цели становится полем, под ним готовые
 * цели чипсами и рост, по которому меряется шаг дорожки.
 *
 * @param ribbon идёт мир прогулки: вместо панели — маленькая бумажная ленточка, подробности по тапу на неё
 * @param width ширина раскрытой панели
 * @param onSetSteps цель шагов и рост — телефону; рост `null` — не трогать
 */
@Composable
fun WalkPanel(
    day: WebDay,
    live: TreadmillSample?,
    walking: Boolean,
    onSetSteps: (goal: Int, heightCm: Int?) -> Unit,
    modifier: Modifier = Modifier,
    docked: Boolean = false,
    ribbon: Boolean = false,
    width: Dp = CARD_DP.dp,
) {
    val colors = KcalTheme.colors
    var opened by remember { mutableStateOf(false) }
    val any = day.steps > 0 || day.walks.isNotEmpty() || walking
    if (!any) return
    // С ленточкой раскрывают только тапом: мир не закрывают сами.
    val open = if (ribbon) opened else docked || walking || opened

    Box(modifier, contentAlignment = Alignment.TopEnd) {
        // Плашка и окошко — в одном углу: раскрытие растёт из плашки, а не из ниоткуда.
        AnimatedVisibility(
            visible = !open,
            enter = fadeIn(tween(PANEL_MS)),
            exit = fadeOut(tween(PANEL_MS / 2)),
        ) {
            if (ribbon) Ribbon(day, live, walking) { opened = true } else Text(
                "${stepsLabel(day.steps)} шагов",
                style = KcalTheme.type.number,
                color = colors.steps.text,
                modifier = Modifier
                    .shadow(4.dp, RoundedCornerShape(PILL_DP.dp))
                    .clip(RoundedCornerShape(PILL_DP.dp))
                    .background(colors.surface)
                    .press(RoundedCornerShape(PILL_DP.dp), colors.text.copy(alpha = HOVER_ALPHA)) { opened = true }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(tween(PANEL_MS, easing = EaseOutStrong)) + scaleIn(tween(PANEL_MS, easing = EaseOutStrong), initialScale = 0.96f, transformOrigin = TransformOrigin(1f, 0f)),
            exit = fadeOut(tween(PANEL_MS / 2)) + scaleOut(tween(PANEL_MS / 2), targetScale = 0.96f, transformOrigin = TransformOrigin(1f, 0f)),
        ) {
            Card(day, live, walking, width, onSetSteps, closeOnWalk = ribbon, onClose = { opened = false }.takeUnless { docked && !ribbon })
        }
    }
}

@Composable
private fun Card(
    day: WebDay,
    live: TreadmillSample?,
    walking: Boolean,
    width: Dp,
    onSetSteps: (goal: Int, heightCm: Int?) -> Unit,
    closeOnWalk: Boolean,
    onClose: (() -> Unit)?,
) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
    // Правка цели: набранное живёт, пока правят; закрыли — в следующий раз снова от заданного.
    var editing by remember { mutableStateOf(false) }
    var goalText by remember(editing) { mutableStateOf(day.stepsGoal.toString()) }
    var heightText by remember(editing) { mutableStateOf(day.heightCm?.toString().orEmpty()) }
    val pickedGoal = stepsGoalInput(goalText)
    val pickedHeight = heightInput(heightText)
    val canSave = pickedGoal != null && (pickedHeight != null || heightText.isEmpty())
    val save = {
        if (canSave) {
            onSetSteps(pickedGoal, pickedHeight)
            editing = false
        }
    }
    // Пока идут, шаги бегут по одному в такт ходьбе, а не скачками раз в секунду, когда приходит итог.
    val steps = rememberTickingSteps(day.steps, live?.speedKmh ?: 0.0, walking)
    // Цель одна на сумму; полоса — из двух отрезков: дорожка ярче, телефон тише.
    val phone = day.phoneSteps
    val treadmill = (steps - (phone ?: 0)).coerceAtLeast(0)
    val goal = day.stepsGoal.coerceAtLeast(1).toFloat()
    val treadmillPart by animateFloatAsState(treadmill / goal, tween(NUMBER_MS, easing = EaseOutStrong))
    val phonePart by animateFloatAsState((phone ?: 0) / goal, tween(NUMBER_MS, easing = EaseOutStrong))
    Column(
        Modifier
            .width(width)
            .shadow(12.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .then(if ((walking && !closeOnWalk) || onClose == null || editing) Modifier else Modifier.press(RoundedCornerShape(18.dp), colors.text.copy(alpha = HOVER_ALPHA / 2), onClose))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(tightGroups(stepsLabel(steps)), style = type.hero, color = colors.text)
            Spacer(Modifier.width(6.dp))
            if (editing) {
                Text("/ ", style = type.number, color = colors.text3, modifier = Modifier.padding(bottom = 4.dp))
                PanelNumber(goalText, { goalText = it }, digits = GOAL_DIGITS, fieldWidth = GOAL_FIELD_DP.dp, focus = true, onEnter = save, onEscape = { editing = false })
            } else {
                // Число цели и есть кнопка цели: подписи «задать цель» не нужно.
                Text(
                    "/ ${stepsLabel(day.stepsGoal)}",
                    style = type.number,
                    color = colors.text3,
                    modifier = Modifier
                        .padding(bottom = 2.dp)
                        .press(RoundedCornerShape(8.dp), colors.text.copy(alpha = HOVER_ALPHA)) { editing = true }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
        if (editing) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                STEP_PRESETS.forEach { preset ->
                    PageChip(stepsLabel(preset), primary = pickedGoal == preset) { goalText = preset.toString() }
                }
            }
            // Рост — по нему меряется шаг дорожки, поэтому он здесь, только если её сигнал ловили;
            // не знают — пусто, и шаг по среднему.
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (day.treadmillSeen) {
                    Text("рост", style = type.label, color = colors.text2)
                    Spacer(Modifier.width(10.dp))
                    PanelNumber(heightText, { heightText = it }, digits = HEIGHT_DIGITS, fieldWidth = HEIGHT_FIELD_DP.dp, placeholder = DEFAULT_HEIGHT_CM.toString(), onEnter = save, onEscape = { editing = false })
                    Text(" см", style = type.label, color = colors.text3)
                }
                Spacer(Modifier.weight(1f))
                PageChip("Сохранить", primary = canSave, onClick = save)
            }
        }
        SplitBar(treadmillPart, phonePart)
        // Откуда шаги: телефон — если он их отдаёт, дорожка — если по ней ходили. Цвет точки — цвет отрезка полосы.
        if (phone != null) Source("телефон", phone, colors.steps.fill.copy(alpha = PHONE_ALPHA))
        if (treadmill > 0 || day.walks.isNotEmpty()) Source("дорожка", treadmill, colors.steps.fill)
        // Идут — темп, путь и время этой прогулки прямо с дорожки; стоят — путь и время всего дня.
        // Ширина колонок одна: цифры не прыгают.
        Row(Modifier.fillMaxWidth()) {
            val now = live?.takeIf { walking }
            val distance = now?.distanceM ?: day.walks.sumOf { it.distanceM }
            val seconds = now?.elapsedS ?: day.walks.sumOf { it.elapsedS }
            val pace = now?.speedKmh ?: if (seconds > 0) distance * KMH_PER_MPS / seconds else 0.0
            Stat(speedLabel(pace), Modifier.weight(1f), TextAlign.Start)
            Stat(kmLabel(distance), Modifier.weight(1f), TextAlign.Center)
            Stat(if (walking) timerLabel(seconds) else durationLabel(seconds), Modifier.weight(1f), TextAlign.End)
        }
        if (day.walks.isNotEmpty()) {
            DayTrack(day.walks, walking)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                day.walks.asReversed().take(WALKS_SHOWN).forEachIndexed { i, walk -> WalkRow(walk, live = walking && i == 0) }
            }
        }
    }
}

/**
 * Бумажная ленточка прогулки — в стиле мира: кольцо до цели, шаги, скорость и путь в одну строку. Мир она почти
 * не закрывает; тап раскрывает панель с подробностями и целью.
 */
@Composable
private fun Ribbon(day: WebDay, live: TreadmillSample?, walking: Boolean, onOpen: () -> Unit) {
    val steps = rememberTickingSteps(day.steps, live?.speedKmh ?: 0.0, walking)
    val part by animateFloatAsState((steps.toFloat() / day.stepsGoal.coerceAtLeast(1)).coerceIn(0f, 1f), tween(NUMBER_MS, easing = EaseOutStrong))
    val now = live?.takeIf { walking }
    val distance = now?.distanceM ?: day.walks.sumOf { it.distanceM }
    val seconds = day.walks.sumOf { it.elapsedS }
    val pace = now?.speedKmh ?: if (seconds > 0) day.walks.sumOf { it.distanceM } * KMH_PER_MPS / seconds else 0.0
    val shape = RoundedCornerShape(PILL_DP.dp)
    Row(
        Modifier
            .shadow(8.dp, shape)
            .clip(shape)
            .background(PAPER)
            .border(3.dp, PAPER_EDGE, shape)
            .press(shape, PAPER_INK.copy(alpha = HOVER_ALPHA), onOpen)
            .padding(start = 9.dp, top = 8.dp, end = 18.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                val ring = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
                drawArc(PAPER_TRACK, 0f, 360f, useCenter = false, style = ring)
                drawArc(PAPER_GREEN, -90f, 360f * part, useCenter = false, style = ring)
            }
            Text("⚑", style = KcalTheme.type.label, color = PAPER_FLAG)
        }
        Column {
            Text(stepsLabel(steps), style = KcalTheme.type.number, color = PAPER_INK)
            Text("из ${stepsLabel(day.stepsGoal)}", style = KcalTheme.type.label, color = PAPER_INK.copy(alpha = 0.6f))
        }
        Column {
            Text(speedLabel(pace), style = KcalTheme.type.number, color = PAPER_INK)
            Text(kmLabel(distance), style = KcalTheme.type.label, color = PAPER_INK.copy(alpha = 0.6f))
        }
    }
}

private val PAPER = Color(0xFFFDF8EA)
private val PAPER_EDGE = Color(0xFFD9C9A3)
private val PAPER_INK = Color(0xFF2C2618)
private val PAPER_TRACK = Color(0xFFEADFC3)
private val PAPER_GREEN = Color(0xFF4C8F5A)
private val PAPER_FLAG = Color(0xFFD95B4A)

/**
 * Шаги дня, бегущие по одному: между итогами с телефона — в темпе ходьбы, свежий итог догоняется
 * плавно, назад число не идёт (см. [stepsShown]). Стоят — точный итог. Большой разрыв (другой день,
 * страницу открыли посреди прогулки) — сразу к итогу, без пробежки через тысячи.
 */
@Composable
private fun rememberTickingSteps(target: Int, speedKmh: Double, walking: Boolean): Int {
    var shown by remember { mutableDoubleStateOf(target.toDouble()) }
    val latest by rememberUpdatedState(target)
    val speed by rememberUpdatedState(speedKmh)
    LaunchedEffect(walking) {
        if (!walking) return@LaunchedEffect
        shown = latest.toDouble()
        var lastFrame = -1L
        var seen = -1
        var seenAt = 0L
        while (true) {
            withFrameMillis { now ->
                val goal = latest
                if (goal != seen) {
                    seen = goal
                    seenAt = now
                    if (goal - shown > SNAP_STEPS || shown - goal > SNAP_STEPS) shown = goal.toDouble()
                }
                val frame = if (lastFrame < 0) 0L else now - lastFrame
                lastFrame = now
                shown = stepsShown(shown, goal, now - seenAt, stepsPerSecond(speed), frame)
            }
        }
    }
    return if (walking) shown.toInt() else target
}

/**
 * Число в панели — поле с чертой снизу, тем же кеглем, что и надпись на его месте: правка не сдвигает
 * соседей. Enter сохраняет, Escape бросает правку.
 */
@Composable
private fun PanelNumber(
    value: String,
    onValue: (String) -> Unit,
    digits: Int,
    fieldWidth: Dp,
    onEnter: () -> Unit,
    onEscape: () -> Unit,
    focus: Boolean = false,
    placeholder: String = "",
) {
    val colors = KcalTheme.colors
    val style = KcalTheme.type.number
    val requester = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) { requester.requestFocus() }
    Box(
        Modifier
            .width(fieldWidth)
            .padding(bottom = 2.dp)
            .drawBehind {
                val y = size.height
                drawLine(colors.steps.fill, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
            }
            .padding(bottom = 2.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, style = style, color = colors.text3)
        BasicTextField(
            state = rememberExternalTextField(value, onValue),
            inputTransformation = filterInput { it.filter(Char::isDigit).take(digits) },
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = style.copy(color = colors.text),
            cursorBrush = SolidColor(colors.text),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(requester)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Enter, Key.NumPadEnter -> { onEnter(); true }
                        Key.Escape -> { onEscape(); true }
                        else -> false
                    }
                },
        )
    }
}

/** Полоса к цели из двух отрезков: дорожка, за ней телефон. */
@Composable
private fun SplitBar(treadmill: Float, phone: Float) {
    val colors = KcalTheme.colors
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(colors.text.copy(alpha = 0.12f), cornerRadius = r)
        val a = size.width * treadmill.coerceIn(0f, 1f)
        val b = size.width * (treadmill + phone).coerceIn(0f, 1f)
        if (b > 0f) drawRoundRect(colors.steps.fill.copy(alpha = PHONE_ALPHA), size = Size(b, size.height), cornerRadius = r)
        if (a > 0f) drawRoundRect(colors.steps.fill, size = Size(a, size.height), cornerRadius = r)
    }
}

/** Строка источника шагов: точка цвета его отрезка, откуда и сколько. */
@Composable
private fun Source(label: String, steps: Int, color: Color) {
    val colors = KcalTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, style = KcalTheme.type.label, color = colors.text2, modifier = Modifier.weight(1f))
        Text(stepsLabel(steps), style = KcalTheme.type.number, color = colors.text)
    }
}

@Composable
private fun Stat(text: String, modifier: Modifier, align: TextAlign) {
    Text(text, style = KcalTheme.type.number, color = KcalTheme.colors.text2, textAlign = align, modifier = modifier)
}

/** Сутки полосой: где ходили — цветом шагов; идущая прогулка — ярче. Подписи — шесть, двенадцать, восемнадцать. */
@Composable
private fun DayTrack(walks: List<WebWalk>, walking: Boolean) {
    val colors = KcalTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Canvas(Modifier.fillMaxWidth().height(TRACK_DP.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(colors.text.copy(alpha = 0.08f), cornerRadius = r)
            walks.forEachIndexed { i, walk ->
                val from = size.width * walk.startMinute / DAY_MINUTES
                val to = maxOf(from + MIN_SEGMENT_PX, size.width * walk.endMinute / DAY_MINUTES)
                val fill = if (walking && i == walks.lastIndex) colors.steps.fill else colors.steps.fill.copy(alpha = 0.7f)
                drawRoundRect(fill, topLeft = Offset(from, 0f), size = Size(to - from, size.height), cornerRadius = r)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (hour in TRACK_HOURS) Text(hour, style = KcalTheme.type.time, color = colors.text3)
        }
    }
}

/** «18:20–18:52 · 32 мин · 2,14 км · 4,0 км/ч» — идущая отмечена точкой. */
@Composable
private fun WalkRow(walk: WebWalk, live: Boolean) {
    val colors = KcalTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(if (live) colors.steps.fill else colors.text.copy(alpha = 0f)))
        Spacer(Modifier.width(6.dp))
        Text("${clockLabel(walk.startMinute)}–${clockLabel(walk.endMinute)}", style = KcalTheme.type.number, color = colors.text, modifier = Modifier.weight(1f))
        Text(
            "${durationLabel(walk.elapsedS)} · ${kmLabel(walk.distanceM)} · ${speedLabel(walk.avgSpeedKmh)}",
            style = KcalTheme.type.time,
            color = colors.text2,
        )
    }
}

private const val PANEL_MS = 240

/** Готовые цели шагов — те же, что в шите шагов на телефоне. */
private val STEP_PRESETS = listOf(6_000, 8_000, 10_000, 12_000)
private const val GOAL_DIGITS = 5
private const val HEIGHT_DIGITS = 3
private const val GOAL_FIELD_DP = 64
private const val HEIGHT_FIELD_DP = 40

/** Шаги телефона — тем же цветом шагов, но тише: главное в этой панели — прогулка. */
private const val PHONE_ALPHA = 0.45f

/** Разрыв больше — не пробегать шаги, а сразу показать итог. */
private const val SNAP_STEPS = 300
private const val CARD_DP = 300
private const val PILL_DP = 16
private const val TRACK_DP = 8
private const val WALKS_SHOWN = 4
private const val DAY_MINUTES = 24 * 60
private const val MIN_SEGMENT_PX = 3f

private const val KMH_PER_MPS = 3.6

/** Подписи под полосой суток — по краям и четвертям. */
private val TRACK_HOURS = listOf("00", "06", "12", "18", "24")
