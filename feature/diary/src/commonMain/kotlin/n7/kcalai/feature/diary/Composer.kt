package n7.kcalai.feature.diary

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.MealType
import n7.kcalai.model.chipGrams
import n7.kcalai.model.title
import n7.kcalai.resolver.ResolvedItem
import n7.kcalai.ui.CapsLabel
import n7.kcalai.ui.ChipNumbers
import n7.kcalai.ui.KcalChip
import n7.kcalai.ui.KcalShapes
import n7.kcalai.ui.KcalTheme
import n7.kcalai.ui.MorphShape
import n7.kcalai.ui.RIM_ALPHA
import n7.kcalai.ui.Resize
import n7.kcalai.ui.SwapIn
import n7.kcalai.ui.SwapOut
import n7.kcalai.ui.colors
import n7.kcalai.ui.dishFilm
import n7.kcalai.ui.physicalKeyboardConnected
import n7.kcalai.ui.popIn
import n7.kcalai.ui.rememberExternalTextField

/**
 * Композер: строка ввода и ряд подсказок над ней.
 *
 * Как в мессенджере: набрал — кнопка отправляет, и записывается первый чипс; другой
 * вариант выбирается тапом. Чипсы стоят прямо над кнопкой, так что вслепую это не выбор.
 *
 * Пока строка пуста, та же кнопка — камера. Она одна на штрих-код и этикетку: это
 * одно окно, и две кнопки в него вели бы в одно и то же место с разных шагов.
 */
@Composable
fun Composer(
    input: String,
    row: ComposerRow,
    /** Чем сейчас стала кнопка у строки ввода: сканером или ✓. */
    action: ComposerAction,
    pastMeal: MealType?,
    /** Клавиатура открыта и не уезжает. См. [KeyboardShown]. */
    typing: Boolean = false,
    /** В конце ряда подсказок — «поделиться». См. [DiaryUiState.canShare]. */
    canShare: Boolean = false,
    /** Ряд «кому» вместо ряда еды; `null` — ряд еды. */
    share: ShareRow? = null,
    onShare: () -> Unit = {},
    onCancelShare: () -> Unit = {},
    onShareTo: (String) -> Unit = {},
    onShareByLink: () -> Unit = {},
    onPickMeal: (MealType) -> Unit,
    onInputChange: (String) -> Unit,
    onPick: (ResolvedItem) -> Unit,
    onPickScanned: (ResolvedItem) -> Unit,
    onPickCandidate: (FoodCandidate) -> Unit,
    onLogWeight: () -> Unit,
    onCommand: (ComposerRow) -> Unit,
    onSubmit: () -> Boolean,
    onOpenScan: () -> Unit,
    /** Просьбы поставить курсор в строку — тап по строке виджета. */
    inputFocus: Flow<Unit> = emptyFlow(),
    onOpenLabelDebug: (() -> Unit)?,
    /** Строка ввода получила или потеряла курсор: от этого зависит, видны ли подсказки «обычно». */
    onFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Поле справа в широком окне: стекло идёт до края, строка ввода — нет. */
    endInset: Dp = 0.dp,
) {
    val colors = KcalTheme.colors
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    // После скана в строке уже стоит название товара, и дописать к нему вес
    // человек должен сразу — иначе подстановка экономит ровно ноль движений.
    // Курсор уводится в конец строки: иначе он встаёт перед названием.
    val scannedItem = (row as? ComposerRow.Scanned)?.item?.sourceText
    LaunchedEffect(scannedItem) {
        if (scannedItem != null) {
            requester.requestFocus()
            keyboard?.show()
        }
    }

    // С виджета приходят раньше, чем окно получило фокус: клавиатуру система тогда не открывает.
    val window = LocalWindowInfo.current
    LaunchedEffect(inputFocus) {
        inputFocus.collect {
            snapshotFlow { window.isWindowFocused }.first { it }
            requester.requestFocus()
            keyboard?.show()
        }
    }

    // Облачко персонажа над чипсом не должно ложиться на чипсы и строку.
    // Лента идёт и под строкой ввода: фон — то же стекло, что у шапки.
    Column(
        modifier
            .fillMaxWidth()
            .speechObstacle("composer")
            .meshGlass(flipped = true)
            .imePadding()
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = colors.line)
        Spacer(Modifier.height(10.dp))
        // Пока открыта клавиатура, место под чипсы занято заранее: набор не двигает ни строку, ни ленту.
        HintRow(
            row, input, typing, onPick, onPickScanned, onPickCandidate, onLogWeight, onCommand,
            // Пример встаёт в строку, как набранный: дальше его разбирает поиск, а человек видит, что получилось.
            onExample = onInputChange,
            canShare = canShare, share = share, onShare = onShare, onCancelShare = onCancelShare, onShareTo = onShareTo,
            onShareByLink = onShareByLink, endInset = endInset,
        )

        if (pastMeal != null) {
            MealPicker(pastMeal, onPickMeal)
        }

        Row(
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp + endInset)
                .fillMaxWidth()
                .clip(RoundedCornerShape(KcalShapes.input))
                .background(colors.surface)
                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                // Состояние едет через combine и возвращается на кадр позже набранного,
                // а название после скана приходит извне — поле сверяется с тем, что
                // само отправило (см. ExternalTextField): эхо не откатывает последнюю
                // букву, подстановка встаёт с курсором в конце, и вес дописывается после названия.
                BasicTextField(
                    state = rememberExternalTextField(input, onInputChange),
                    textStyle = KcalTheme.type.input.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.text),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    // ✓ записывает вес и отсканированный товар — там чипс один,
                    // и тянуться к нему мимо клавиатуры незачем. Клавиатура
                    // при этом остаётся: следующее блюдо набирают сразу, как
                    // после тапа по чипсу. Нечего записать — ✓ просто её прячет.
                    onKeyboardAction = { hideKeyboard -> if (submitHidesKeyboard(onSubmit(), physicalKeyboardConnected())) hideKeyboard() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(requester)
                        .onFocusChanged { onFocusChange(it.isFocused) },
                )
                if (input.isEmpty()) {
                    Text(
                        COMPOSER_PLACEHOLDER,
                        style = KcalTheme.type.input,
                        color = colors.text3,
                    )
                }
            }

            // Штрих-код опознаёт товар в упаковке точнее любого названия, и
            // заставлять человека набирать «активиа натуральная 4%» вместо
            // одного наведения камеры незачем. Кнопка одна на код и этикетку:
            // окно съёмки само переходит к этикетке — по промаху кода или по
            // «Нет штрих-кода».
            //
            // Набрано что-то — кнопка становится ✓ и делает то же, что ✓ на клавиатуре:
            // палец уже здесь. Записывать нечего — так же прячет клавиатуру, и реплика
            // «ничего не нашлось» видна целиком. См. composerAction.
            //
            // Долгое нажатие уводит в отладочную съёмку: кнопок в шапке экран
            // больше не носит, а проверять разбор этикетки по-прежнему нужно.
            // В сборке для людей жеста нет — см. DiaryRoute.
            ComposerButton(
                action = action,
                onScan = onOpenScan,
                onRecord = { if (submitHidesKeyboard(onSubmit(), physicalKeyboardConnected())) keyboard?.hide() },
                onLongClick = onOpenLabelDebug,
            )
        }
        Spacer(Modifier.height(10.dp))
    }
}

/**
 * Какой ряд подсказок видно.
 *
 * «Обычно в это время» — только когда человек собрался писать и тапнул в строку:
 * иначе ряд висел над пустым полем постоянно и закрывал ленту. Выдача поиска,
 * вес и скан появляются от набранного — им фокус не нужен, он и так есть.
 *
 * Привычек ещё нет — в пустой строке на их месте примеры, как писать: иначе над клавиатурой
 * новичка стояла пустая полоса, а что набирать, он помнил только из приветствия.
 */
fun visibleRow(row: ComposerRow, inputFocused: Boolean, inputBlank: Boolean): ComposerRow = when {
    row is ComposerRow.Predictions && !inputFocused -> ComposerRow.None
    row is ComposerRow.None && inputFocused && inputBlank -> ComposerRow.Examples
    else -> row
}

/** Что можно набрать: вес в граммах, несколько продуктов разом и просто название. Тап подставляет пример в строку. */
val INPUT_EXAMPLES = listOf("гречка 200", "яйцо 2, хлеб 30", "кофе с молоком")

/**
 * Ряд подсказок.
 *
 * Ряд ровно один, и что в нём — решает состояние. Показывать предсказания вместе
 * с выдачей поиска значило бы предлагать человеку выбирать между тем, что он
 * набрал, и тем, что он обычно ест, — выбор, которого он не просил.
 */
@Composable
internal fun HintRow(
    row: ComposerRow,
    input: String,
    typing: Boolean,
    onPick: (ResolvedItem) -> Unit,
    onPickScanned: (ResolvedItem) -> Unit,
    onPickCandidate: (FoodCandidate) -> Unit,
    onLogWeight: () -> Unit,
    onCommand: (ComposerRow) -> Unit,
    onExample: (String) -> Unit,
    canShare: Boolean,
    share: ShareRow?,
    onShare: () -> Unit,
    onCancelShare: () -> Unit,
    onShareTo: (String) -> Unit,
    onShareByLink: () -> Unit,
    /** Поле справа в широком окне: чипсы уезжают за край окна, а не обрываются на пустом месте. */
    endInset: Dp = 0.dp,
) {
    // Ряд разворачивается и сворачивается, а не выскакивает: иначе композер
    // меняет высоту скачком, и лента над ним дёргается на каждую подсказку.
    // Сворачиваться должны чипсы, а не пустое место: уходящий ряд показан
    // последним кадром, хотя подсказок в состоянии уже нет.
    CapturedAnimatedVisibility(
        visible = typing || row !is ComposerRow.None || share != null,
        enter = expandVertically(Resize) + fadeIn(),
        exit = shrinkVertically(Resize) + fadeOut(),
    ) {
        // «Поделиться» — редкое: маленький кружок в конце ряда, а еда уходит под него, затухая.
        val button = canShare || share != null
        Box(Modifier.fillMaxWidth()) {
            // Высоту держит один невидимый ряд, а всё видимое кладётся в неё: что бы ни сменилось в ряду,
            // панель и лента над ней стоят на месте.
            HintPlaceholder()
            CapturedAnimatedVisibility(
                visible = row !is ComposerRow.None && share == null,
                enter = SwapIn,
                exit = SwapOut,
                modifier = Modifier.matchParentSize(),
            ) {
                HintChips(row, input, onPick, onPickScanned, onPickCandidate, onLogWeight, onCommand, onExample, shareRoom = button, endInset = endInset)
            }
            CapturedAnimatedVisibility(visible = share != null, enter = SwapIn, exit = SwapOut, modifier = Modifier.matchParentSize()) {
                // Уходящий ряд показан последним кадром: в состоянии его уже нет.
                var shown by remember { mutableStateOf(share) }
                if (share != null) shown = share
                shown?.let { ShareChips(it, withMascot = chipOwner(row) != null, onShareTo, onShareByLink, endInset) }
            }
            CapturedAnimatedVisibility(
                visible = button,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.matchParentSize(),
            ) {
                // По центру чипса: под той же подписью и с тем же отступом снизу.
                Column {
                    CapsLabel(" ", Modifier.padding(bottom = CAPTION_GAP).clearAndSetSemantics {})
                    Box(Modifier.weight(1f).fillMaxWidth().padding(end = ROW_PADDING + endInset, bottom = ROW_BOTTOM), contentAlignment = Alignment.CenterEnd) {
                        ShareButton(open = share != null, onClick = if (share != null) onCancelShare else onShare)
                    }
                }
            }
        }
    }
}

/** Того же роста, что ряд подсказок, и ничего не показывает. */
@Composable
private fun HintPlaceholder() {
    Column(Modifier.alpha(0f).clearAndSetSemantics {}) {
        CapsLabel(" ", Modifier.padding(bottom = CAPTION_GAP))
        KcalChip(onClick = null, background = KcalTheme.colors.chip, modifier = Modifier.padding(bottom = ROW_BOTTOM)) {
            Text(" ", style = KcalTheme.type.chip)
        }
    }
}

/**
 * В какой приём писать прошлый день.
 *
 * У прошлого дня нет «сейчас», по которому приём угадывается сам, — его
 * выбирает человек. Выбранный подписан и в ленте: «новое добавится сюда»
 * стоит под его пузырьком.
 */
@Composable
private fun MealPicker(selected: MealType, onPick: (MealType) -> Unit) {
    val colors = KcalTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = ROW_PADDING, end = ROW_PADDING, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CapsLabel("записать в")
        MealType.entries.forEach { meal ->
            val chosen = meal == selected
            KcalChip(
                onClick = { onPick(meal) },
                background = if (chosen) colors.bubble else colors.surface,
                modifier = Modifier.semantics { this.selected = chosen },
            ) {
                Text(meal.title, style = KcalTheme.type.chip, color = if (chosen) colors.onBubble else colors.text)
            }
        }
    }
}

/**
 * Подпись над товаром, который стоит в строке ввода.
 *
 * Сюда приходят тремя путями: скан опознал код, человек только что завёл
 * продукт с этикетки — или взял вместо этого похожий из справочника по названию
 * с пачки. Второй и третий по коду не находили, и у развесного кода нет вовсе —
 * «найдено по коду» над ними путало. А «сохранён» над третьим было бы неправдой:
 * не сохраняется ничего.
 */
internal fun scannedCaption(item: ResolvedItem): String = when (item.source) {
    EntrySource.BARCODE -> "найдено по коду"
    EntrySource.VISION -> "похоже по названию с пачки"
    else -> "продукт сохранён"
}

/**
 * Кнопка у строки ввода: круг сканера перетекает в «печеньку» с ✓.
 *
 * Форма, поворот и значки меняются в слое отрисовки, а шаг перехода читается
 * только там: пружина гонит кадры, но композицию не пересобирает.
 */
@Composable
private fun ComposerButton(
    action: ComposerAction,
    onScan: () -> Unit,
    onRecord: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val colors = KcalTheme.colors
    val morph = remember { Morph(RoundedPolygon.circle(numVertices = 8), COOKIE) }
    val record = action == ComposerAction.RECORD
    val progress = animateFloatAsState(
        targetValue = if (record) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 380f),
    )

    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .combinedClickable(onClick = if (record) onRecord else onScan, onLongClick = onLongClick)
            .semantics { contentDescription = if (record) "Отправить" else "Сканировать штрих-код" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .graphicsLayer {
                    val step = progress.value
                    shape = MorphShape(morph, step)
                    clip = true
                    // Форма доворачивается на 45°, пока перетекает: так переход читается
                    // как движение, а не как подмена картинки.
                    rotationZ = TURN_DEGREES * step
                }
                .background(colors.bubble),
            contentAlignment = Alignment.Center,
        ) {
            // Значки стоят ровно: поворот формы они гасят своим.
            Icon(
                Icons.Default.QrCodeScanner,
                contentDescription = null,
                tint = colors.onBubble,
                modifier = Modifier.size(18.dp).graphicsLayer {
                    alpha = (1f - 2f * progress.value).coerceIn(0f, 1f)
                    rotationZ = -TURN_DEGREES * progress.value
                },
            )
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = colors.onBubble,
                modifier = Modifier.size(20.dp).graphicsLayer {
                    alpha = (2f * progress.value - 1f).coerceIn(0f, 1f)
                    rotationZ = -TURN_DEGREES * progress.value
                },
            )
        }
    }
}

/** Четыре мягких лепестка: форма «записать», непохожая на круг сканера ни на кадр. */
private val COOKIE = RoundedPolygon.star(
    numVerticesPerRadius = 4,
    innerRadius = 0.62f,
    rounding = CornerRounding(0.5f),
    innerRounding = CornerRounding(0.2f),
)
private const val TURN_DEGREES = 45f

/** Что делает кнопка у строки ввода. */
enum class ComposerAction { SCAN, RECORD }

/**
 * Кнопка у строки ввода: что-то набрано — «отправить», пусто — сканер.
 *
 * Только по строке, и ни по чему больше. Пока кнопка зависела от того, разобрался ли
 * вес и есть ли нейросеть, человек не мог понять, почему она сейчас такая. Что именно
 * сделает «отправить» — решает [DiaryViewModel.onSubmit].
 */
internal fun composerAction(input: String): ComposerAction =
    if (input.isBlank()) ComposerAction.SCAN else ComposerAction.RECORD

@Composable
private fun HintChips(
    row: ComposerRow,
    input: String,
    onPick: (ResolvedItem) -> Unit,
    onPickScanned: (ResolvedItem) -> Unit,
    onPickCandidate: (FoodCandidate) -> Unit,
    onLogWeight: () -> Unit,
    onCommand: (ComposerRow) -> Unit,
    onExample: (String) -> Unit,
    shareRoom: Boolean = false,
    endInset: Dp = 0.dp,
) {
    val caption = when (row) {
        is ComposerRow.Weight -> "похоже на вес"
        ComposerRow.Page -> ""
        ComposerRow.Steps, is ComposerRow.Treadmill, ComposerRow.Send -> ""
        is ComposerRow.Results -> "нашлось"
        is ComposerRow.Several -> "запишу всё"
        is ComposerRow.Scanned -> scannedCaption(row.item)
        is ComposerRow.Chosen -> "запишу"
        is ComposerRow.Predictions -> row.meal?.let { "обычно ${mealNameTarget(it)}" } ?: "обычно в это время"
        ComposerRow.Examples -> "например"
        ComposerRow.None -> ""
    }

    Column {
        // Подпись стоит правее персонажа, выглядывающего из-за первого чипса:
        // раньше он стоял у конца чипса и над коротким чипсом закрывал её
        // буквы — «найдено по [Масло]ду». Теперь он у начала чипса, а подпись
        // начинается за ним и читается как его реплика.
        val withMascot = chipOwner(row) != null
        CapsLabel(
            caption,
            Modifier.padding(start = if (withMascot) CAPTION_AFTER_MASCOT else ROW_PADDING, bottom = CAPTION_GAP),
        )

        // Ключ — позиция плюс продукт: чипс подпрыгивает, когда на его месте
        // появилось что-то другое, и стоит на месте, пока выдача та же. Один
        // продукт может стоять в ряду дважды («молоко и молоко»), поэтому
        // ключ без позиции падал бы на дубликате.
        LazyRow(
            // Под кружком «поделиться» — место: последний чипс докручивается из-под него целиком.
            contentPadding = PaddingValues(start = ROW_PADDING, end = if (shareRoom) ROW_PADDING + SHARE_ROOM else ROW_PADDING + endInset),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            // Кружок стоит у края строки ввода — с ним ряд там и гаснет, а без него идёт до края окна.
            modifier = Modifier.fillMaxWidth().padding(end = if (shareRoom) endInset else 0.dp, bottom = ROW_BOTTOM)
                .then(if (shareRoom) Modifier.fadeUnderShare() else Modifier),
        ) {
            when (row) {
                is ComposerRow.Weight -> item(key = "weight") {
                    Chip { WeightChip(row.grams, onLogWeight) }
                }

                ComposerRow.Page -> item(key = "page") {
                    Chip(first = true) { CommandChip(Icons.Default.Computer, "Дневник на компьютере") { onCommand(row) } }
                }

                ComposerRow.Steps -> item(key = "steps") {
                    Chip(first = true) { CommandChip(Icons.AutoMirrored.Filled.DirectionsWalk, "Считать шаги") { onCommand(row) } }
                }

                is ComposerRow.Treadmill -> item(key = "treadmill") {
                    val text = if (row.change) "Сменить дорожку" else "Подключить дорожку"
                    Chip(first = true) { CommandChip(Icons.AutoMirrored.Filled.DirectionsWalk, text) { onCommand(row) } }
                }

                ComposerRow.Send -> item(key = "send") {
                    Chip(first = true) { CommandChip(Icons.Default.CloudUpload, "Отправить на сервер") { onCommand(row) } }
                }

                is ComposerRow.Results -> items(
                    count = row.items.size,
                    key = { index -> "$index:${row.items[index].candidate?.ref ?: row.items[index].sourceText}" },
                ) { index ->
                    val resolved = row.items[index]
                    Chip(first = index == 0) { ResolvedChip(resolved, withGrams = resolved.namedBy(input)) { onPick(resolved) } }
                }

                is ComposerRow.Several -> items(
                    count = row.items.size,
                    key = { index -> "$index:${row.items[index].candidate?.ref}" },
                ) { index ->
                    val resolved = row.items[index]
                    Chip(first = index == 0) { ResolvedChip(resolved) { onPick(resolved) } }
                }

                is ComposerRow.Scanned -> item(key = "scanned:${row.item.candidate?.ref}") {
                    Chip(first = true) { ResolvedChip(row.item, withGrams = true) { onPickScanned(row.item) } }
                }

                is ComposerRow.Predictions -> items(
                    count = row.items.size,
                    key = { index -> "$index:${row.items[index].ref}" },
                ) { index ->
                    val candidate = row.items[index]
                    Chip(first = index == 0) { PredictionChip(candidate) { onPickCandidate(candidate) } }
                }

                is ComposerRow.Chosen -> item(key = "chosen:${row.item.candidate?.ref}") {
                    Chip(first = true) { ResolvedChip(row.item, withGrams = true) { onPick(row.item) } }
                }

                ComposerRow.Examples -> items(INPUT_EXAMPLES, key = { it }) { example ->
                    Chip { ExampleChip(example) { onExample(example) } }
                }

                ComposerRow.None -> Unit
            }
        }
    }
}

/**
 * Чипс вырастает из своего левого нижнего угла — оттуда, где стоит курсор.
 *
 * Из-за первого [first] выглядывает персонаж его макроса. Низ места — ровно
 * верхняя кромка чипса: срез по ней и выглядит как «из-за». Стоит на прямом
 * участке у начала чипса, а не на скруглении — там прямой срез с загибом края
 * не сходится. У начала, а не у конца: подпись ряда стоит за ним, и короткий
 * чипс больше не загоняет персонажа на её буквы.
 *
 * Место персонажа не растит ни чипс, ни ряд ([weightless]): он выше чипса, и ряд с ним был на 7 dp выше
 * ряда без него — панель прыгала на каждую их смену. И не пружинит вместе с чипсом: чипсы сменились,
 * а персонаж как стоял, так и стоит.
 */
@Composable
private fun LazyItemScope.Chip(first: Boolean = false, content: @Composable () -> Unit) {
    Box(Modifier.animateItem(fadeOutSpec = null)) {
        Box(Modifier.popIn(origin = TransformOrigin(0f, 1f))) { content() }
        if (first) {
            Box(
                Modifier
                    .weightless()
                    .offset(x = MASCOT_INSET, y = -MASCOT_HEIGHT)
                    .size(width = MASCOT_WIDTH, height = MASCOT_HEIGHT)
                    .mascotAnchor(CHIP_ANCHOR)
            )
        }
    }
}

/** Стоит от левого верхнего угла родителя, а места в раскладке не занимает. */
private fun Modifier.weightless(): Modifier = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints())
    layout(0, 0) { placeable.place(0, 0) }
}

/** Отступ ряда подсказок от края экрана. */
private val ROW_PADDING = 16.dp

/** От подписи ряда до чипсов и от чипсов до строки ввода. */
private val CAPTION_GAP = 8.dp
private val ROW_BOTTOM = 10.dp

/** Персонаж на чипсе: отступ от его левого края — за скругление в 13 dp — и размер. */
private val MASCOT_INSET = 14.dp
private val MASCOT_WIDTH = 48.dp
private val MASCOT_HEIGHT = 40.dp

/** Подпись ряда начинается за персонажем. */
private val CAPTION_AFTER_MASCOT = ROW_PADDING + MASCOT_INSET + MASCOT_WIDTH + 4.dp

/**
 * Единственная точка ввода веса тела.
 *
 * Отдельного диалога и кнопки в шапке больше нет: поле, в которое человек и так
 * пишет «овсянка 200», прекрасно принимает «вес 82,4», а распознать это дешевле,
 * чем заводить экран с одним числом.
 */
@Composable
private fun WeightChip(grams: Int, onClick: () -> Unit) {
    val colors = KcalTheme.colors

    KcalChip(onClick = onClick, background = colors.bubble) {
        Icon(
            Icons.Default.MonitorWeight,
            contentDescription = null,
            tint = colors.onBubble,
            modifier = Modifier.size(14.dp),
        )
        Text(
            "Записать вес ${formatKg(grams)}",
            style = KcalTheme.type.chip,
            color = colors.onBubble,
            modifier = Modifier.padding(start = 7.dp),
        )
    }
}

/** Слово-команда в строке — «компьютер», «шаги», «дорожка»: чипс Зёрнышка, тап — то же, что ✓. */
@Composable
private fun CommandChip(icon: ImageVector, text: String, onClick: () -> Unit) {
    val colors = KcalTheme.colors

    KcalChip(onClick = onClick, background = colors.bubble) {
        Icon(
            icon,
            contentDescription = null,
            tint = colors.onBubble,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text,
            style = KcalTheme.type.chip,
            color = colors.onBubble,
            modifier = Modifier.padding(start = 7.dp),
        )
    }
}

/**
 * Предложение поиска, найденное по коду или вписанное в строку.
 *
 * Подсказки выбирают по названию — на них только оно. Граммы [withGrams] — у того, что тап запишет
 * в дневник: чьё название уже стоит в строке или что найдено по коду; угаданные — с «~». Калории видны у записи.
 */
@Composable
private fun ResolvedChip(item: ResolvedItem, withGrams: Boolean = false, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    val candidate = item.candidate

    // Неопознанный сегмент фразы остаётся видимым, но не кликается: тап по нему
    // добавил бы в дневник неизвестно что.
    if (candidate == null) {
        KcalChip(onClick = null, background = colors.chip) {
            Text(item.sourceText, style = KcalTheme.type.chip, color = colors.text3, maxLines = 1)
        }
        return
    }

    KcalChip(onClick = onClick, background = colors.surface) {
        Text(
            candidate.displayName,
            style = KcalTheme.type.chip,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // Лента подсказок прокручивается вбок, ширина у чипа не ограничена: длинное название — до своей ширины.
            modifier = Modifier.widthIn(max = NAME_MAX_DP.dp),
        )
        if (withGrams) ChipNumbers(chipGrams(item.grams, item.gramsGuessed), colors.text3)
    }
}

/**
 * Идея 1: что человек, скорее всего, съест прямо сейчас.
 *
 * Модель биграмм над личной историей знает, что после овсянки идёт кофе с молоком,
 * и превращает самый частый сценарий трекинга из набора текста в один тап.
 */
@Composable
private fun PredictionChip(candidate: FoodCandidate, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    KcalChip(onClick = onClick, background = colors.surface) {
        Text(
            candidate.displayName,
            style = KcalTheme.type.chip,
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // Лента подсказок прокручивается вбок, ширина у чипа не ограничена: длинное название — до своей ширины.
            modifier = Modifier.widthIn(max = NAME_MAX_DP.dp),
        )
    }
}

/** Пример, как писать: тише подсказки «обычно» — это не его еда, а образец. */
@Composable
private fun ExampleChip(text: String, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    KcalChip(onClick = onClick, background = colors.chip) {
        Text(text, style = KcalTheme.type.chip, color = colors.text2, maxLines = 1)
    }
}

/** Самое длинное название на чипе подсказки: дальше — многоточие, чтобы один чип не занимал всю ленту. */
private const val NAME_MAX_DP = 220

/** Кружок «поделиться» и зазор перед ним. */
private val SHARE_SIZE = 30.dp
private val SHARE_ROOM = SHARE_SIZE + 7.dp

/** Еда в ряду гаснет к кружку «поделиться», а не обрывается о него. Ряд — во всю ширину: иначе гаснет конец короткого. */
private fun Modifier.fadeUnderShare(): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val end = size.width - (ROW_PADDING + SHARE_SIZE / 2).toPx()
            drawRect(
                Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = end - (SHARE_ROOM + 24.dp).toPx(), endX = end),
                blendMode = BlendMode.DstOut,
            )
        }

/**
 * «Поделиться» — маленький кружок под той же плёнкой-голограммой, что плашка блюда: дневник для себя,
 * делятся редко, и кружок не зовёт, но видно, что вещь особая. Появился — по нему один раз пробегает
 * блик, дальше полоса едет только за наклоном. Открыт ряд «кому» — кружок стал ✕: вернуться к еде.
 */
@Composable
private fun ShareButton(open: Boolean, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    val glint = remember { Animatable(0f) }
    LaunchedEffect(Unit) { glint.animateTo(1f, tween(SHARE_GLINT_MS, delayMillis = SHARE_GLINT_DELAY, easing = LinearEasing)) }
    Box(
        Modifier
            .size(SHARE_SIZE)
            .clip(CircleShape)
            .background(colors.chip)
            .dishFilm(
                tilt = rememberTilt(),
                shape = CircleShape,
                rim = colors.text.copy(alpha = RIM_ALPHA),
                blend = if (colors.chip.luminance() < 0.5f) BlendMode.Screen else BlendMode.Multiply,
                glint = { glint.value },
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = if (open) "Не делиться" else "Поделиться" },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(open, label = "share-icon") { closes ->
            Icon(
                if (closes) Icons.Filled.Close else Icons.Filled.Share,
                contentDescription = null,
                tint = colors.text,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Ряд «кому»: кто нашёлся рядом. Пока ищем — так и сказано; никого — тоже.
 *
 * Персонаж [withMascot] остаётся на первом чипсе, как стоял на еде. «Ссылкой» — первой: соседи находятся
 * уже при открытом ряде и встают за ней, а не сдвигают её из-под пальца.
 */
@Composable
private fun ShareChips(share: ShareRow, withMascot: Boolean, onShareTo: (String) -> Unit, onShareByLink: () -> Unit, endInset: Dp) {
    val colors = KcalTheme.colors
    Column {
        CapsLabel(
            if (share.looking) "кому — ищу рядом…" else "кому",
            Modifier.padding(start = if (withMascot) CAPTION_AFTER_MASCOT else ROW_PADDING, bottom = CAPTION_GAP),
        )
        LazyRow(
            contentPadding = PaddingValues(start = ROW_PADDING, end = ROW_PADDING + SHARE_ROOM),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(end = endInset, bottom = ROW_BOTTOM),
        ) {
            // Ссылкой — всегда: тем, кто не рядом, и когда рядом никого не нашлось.
            item(key = "link") {
                Chip(first = withMascot) {
                    KcalChip(onClick = onShareByLink, background = colors.chip) {
                        Text("ссылкой", style = KcalTheme.type.chip, color = colors.text, maxLines = 1)
                    }
                }
            }
            items(share.people, key = { it.id }) { person ->
                Chip {
                    KcalChip(onClick = { onShareTo(person.id) }, background = colors.chip) {
                        Text(person.name, style = KcalTheme.type.chip, color = colors.text, maxLines = 1)
                    }
                }
            }
        }
    }
}

private const val SHARE_GLINT_MS = 900
private const val SHARE_GLINT_DELAY = 250

/** Приглашение в пустой строке ввода — на «ты», как говорят персонажи, и без рода: «съел» или «съела», не угадать. */
const val COMPOSER_PLACEHOLDER = "Что было на тарелке…"
