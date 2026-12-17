package n7.kcalai.feature.scanner

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.Nutriments
import n7.kcalai.ui.CapsLabel
import n7.kcalai.ui.SproutIcon
import n7.kcalai.ui.ChipNumbers
import n7.kcalai.ui.KcalChip
import n7.kcalai.ui.KcalShapes
import n7.kcalai.ui.KcalTheme
import n7.kcalai.ui.Macro
import n7.kcalai.ui.MiniBar
import n7.kcalai.ui.WideButton
import n7.kcalai.ui.colors
import n7.kcalai.ui.filterInput
import n7.kcalai.ui.rememberExternalTextField

/**
 * Карточка нового продукта под камерой.
 *
 * Сверху — плитка названия, под ней четыре окошка чисел в порядке строк этикетки.
 * Пустое окошко — то, что осталось: в нём ползёт полоска голосов камеры.
 * Заполненное окрашено цветом своего макроса. Тап по окошку — клавиатура телефона,
 * только цифры; тап по кадру или «назад» — она уходит, и снова читает камера.
 *
 * Кнопка сохранения появляется, только когда всё заполнено и сходится, — она и
 * есть «проверь и подтверди». Сама карточка не сохраняет ничего: заполнилось всё
 * с камеры — человек всё равно смотрит и жмёт сам.
 */
@Composable
internal fun ProductCard(
    state: ScanState,
    hint: String?,
    onSave: (Nutriments) -> Unit,
    /** Похожий из справочника взят — подтверждён, см. [ScanState.confirming]: он вместо нового продукта. */
    onPickMatch: (FoodCandidate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KcalTheme.colors
    val check = state.check
    val typing = state.typing

    // Набирать больше нечего: фокус уходит, и клавиатура вместе с ним.
    val focus = LocalFocusManager.current
    LaunchedEffect(typing) {
        if (typing == null) focus.clearFocus()
    }
    // Обратное тоже: клавиатуру убрали её же кнопкой или системным «назад» — набор окончен.
    val keyboardShown = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(state, keyboardShown) { state.onKeyboard(keyboardShown) }

    ScanPanel(modifier) {
        // Содержимое сжимается и прокручивается, а кнопка стоит на месте:
        // она под пальцем, и уезжать из-под него ей нельзя.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            // Клавиатура забирает полэкрана, и над ней остаётся только то, что сейчас
            // вписывают: иначе вдвоём они закрывают окно целиком.
            NameTile(state)
            // Длинное название растянуло бы чипс в ленте на две строки — под ним короткое имя, уже предложенное.
            AnimatedVisibility(
                visible = state.needsShortName && (typing == null || typing === state.name),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                ShortNameLine(state)
            }
            if (typing == null || typing === state.name) NameChoices(state)
            if (typing == null || typing === state.barcode) BarcodeLine(state)
            // Числа на пачке бывают и «на порцию» — без подписи вписывали их.
            CapsLabel("на 100 г", color = colors.text3, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            FieldCards(state)
            if (typing == null || typing === state.fiber) FiberTile(state)
            if (typing == null || typing === state.name) {
                state.match?.let { MatchChoice(it, onPick = { state.askPick(it) }) }
            }

            // Ошибка прячет кнопку, замечание — нет. Расходящиеся цифры бывают
            // напечатаны на реальной упаковке, и спорить с упаковкой мы не вправе.
            check?.error?.let { Note(it, colors.error) }
            state.warning?.let { Note(it, colors.text2) }
            if (state.barcode.filled && state.gtin == null) {
                Note("Код не сходится по контрольной цифре — проверь цифры", colors.error)
            }
            if (typing == null) hint?.let { Note(it, colors.text3) }
        }

        AnimatedVisibility(
            visible = state.canSave,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            WideButton(
                text = state.saveTitle,
                enabled = true,
                onClick = { state.nutriments?.let(onSave) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }

    }

    state.confirming?.let { candidate ->
        PickMatchDialog(candidate, onPick = { onPickMatch(candidate) }, onKeep = state::cancelPick)
    }
}

/**
 * Поле карточки — настоящее, с клавиатурой телефона.
 *
 * Фокус ходит за [ScanState.typing] в обе стороны: тап ставит поле набираемым, а
 * просьба вписать руками и «дальше» на клавиатуре приводят фокус сюда сами.
 *
 * @param placeholder что видно в пустом поле
 */
@Composable
private fun FieldInput(
    state: ScanState,
    field: ScanField,
    style: TextStyle,
    cursor: Color,
    placeholder: String,
    placeholderStyle: TextStyle,
    imeAction: ImeAction,
    modifier: Modifier = Modifier,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
) {
    val requester = remember { FocusRequester() }
    val typing = state.typing === field
    // Текст меняет не только клавиатура: пишет камера, нейросеть, чипс с названием.
    val text = rememberExternalTextField(field.text, { state.input(field, it) }, key = field)
    // Позже тапа, поставившего курсор: иначе он перебил бы выделение.
    LaunchedEffect(typing) {
        if (typing) {
            requester.requestFocus()
            text.edit {
                val selection = field.focusSelection
                this.selection = TextRange(selection.start.coerceIn(0, length), selection.end.coerceIn(0, length))
            }
        }
    }

    BasicTextField(
        state = text,
        // Лишний знак отбрасывается ещё в поле — курсор не прыгает посреди числа.
        inputTransformation = state.numberKind(field)?.let { kind -> filterInput { kind.clean(it) } },
        textStyle = style,
        cursorBrush = SolidColor(cursor),
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(
            capitalization = capitalization,
            keyboardType = state.numberKind(field)?.keyboard ?: KeyboardType.Text,
            imeAction = imeAction,
        ),
        onKeyboardAction = { if (imeAction == ImeAction.Next) state.typeNext() else state.stopTyping() },
        modifier = modifier
            .focusRequester(requester)
            .onFocusChanged { if (it.isFocused) state.startTyping(field) },
        decorator = { inner ->
            HintOnBaseline(
                hint = { if (field.text.isEmpty()) Text(placeholder, style = placeholderStyle, maxLines = 1) },
                field = inner,
            )
        },
    )
}

/**
 * Поле и подсказка пустого поля поверх него — на одной строке текста. Шрифт у подсказки мельче,
 * и прижатая к верху поля она висела выше подписи рядом: «КЛЕТЧАТКА» на одной строке,
 * «если есть на пачке» — на другой.
 */
@Composable
private fun HintOnBaseline(hint: @Composable () -> Unit, field: @Composable () -> Unit) {
    Layout(contents = listOf(field, hint)) { (fields, hints), constraints ->
        val placedField = fields.first().measure(constraints)
        val placedHint = hints.firstOrNull()?.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val fieldLine = placedField[FirstBaseline]
        val hintLine = placedHint?.get(FirstBaseline) ?: AlignmentLine.Unspecified
        val drop = if (fieldLine == AlignmentLine.Unspecified || hintLine == AlignmentLine.Unspecified) 0 else fieldLine - hintLine
        val width = maxOf(placedField.width, placedHint?.width ?: 0).coerceIn(constraints.minWidth, constraints.maxWidth)

        layout(width, placedField.height) {
            placedField.place(0, 0)
            placedHint?.place(0, drop)
        }
    }
}

/**
 * Название — то, что камера угадывает, а человек знает. Плитка та же, что у чисел:
 * голая строка над ними читалась заголовком, и вписать своё никому не приходило в голову.
 */
@Composable
private fun NameTile(state: ScanState) {
    val colors = KcalTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val typing = state.typing === state.name
    val shape = RoundedCornerShape(KcalShapes.tile)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (typing) colors.surface else colors.chip)
            .then(if (typing) Modifier.border(2.dp, colors.text, shape) else Modifier)
            .clickable {
                state.startTyping(state.name)
                keyboard?.show()
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text("НАЗВАНИЕ", style = KcalTheme.type.capsTile, color = colors.text2, maxLines = 1)
        FieldInput(
            state = state,
            field = state.name,
            style = KcalTheme.type.input.copy(color = colors.text),
            cursor = colors.text,
            placeholder = "Впиши название",
            placeholderStyle = KcalTheme.type.input.copy(color = colors.text3),
            imeAction = ImeAction.Done,
            capitalization = KeyboardCapitalization.Sentences,
            modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
        )
    }
}

/** Короткое имя для ленты — под названием, мельче его; камера в него не пишет. Стёрли — в ленте полное название. */
@Composable
private fun ShortNameLine(state: ScanState) {
    val colors = KcalTheme.colors
    val value = state.shortNameShown
    BasicTextField(
        state = rememberExternalTextField(value, { state.shortName = it }),
        inputTransformation = filterInput { it.take(SHORT_NAME_INPUT) },
        textStyle = KcalTheme.type.chip.copy(color = colors.text),
        cursorBrush = SolidColor(colors.text),
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        decorator = { field ->
            Box {
                if (value.isEmpty()) Text("Коротко — для ленты", style = KcalTheme.type.chip, color = colors.text3)
                field()
            }
        },
        modifier = Modifier
            .padding(top = 7.dp)
            .fillMaxWidth()
            .semantics { contentDescription = "Как звать в ленте" }
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(colors.chip)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

private const val SHORT_NAME_INPUT = 40

/** Варианты названия, набравшие голоса кадров. Тап подставляет в поле. */
@Composable
private fun NameChoices(state: ScanState) {
    val choices = state.nameChoices.filter { it != state.name.text }
    if (choices.isEmpty()) return

    LazyRow(
        modifier = Modifier.padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items(choices.size) { index ->
            val choice = choices[index]
            KcalChip(onClick = { state.name.type(choice) }, background = KcalTheme.colors.chip) {
                Text(
                    choice,
                    style = KcalTheme.type.chip,
                    color = KcalTheme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Штрихкод — строкой под названием. Необязателен: продукт без кода находит
 * только его автор, но завести его можно.
 */
@Composable
private fun BarcodeLine(state: ScanState) {
    val colors = KcalTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val typing = state.typing === state.barcode

    Row(
        modifier = Modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable {
                state.startTyping(state.barcode)
                keyboard?.show()
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Подпись, цифры и подсказка — на одной строке текста: шрифты разные, и по центру они расходились.
        CapsLabel("штрихкод", color = colors.text3, modifier = Modifier.alignByBaseline())
        Spacer(Modifier.size(8.dp))
        FieldInput(
            state = state,
            field = state.barcode,
            style = KcalTheme.type.number.copy(fontSize = 13.sp, color = colors.text2),
            cursor = colors.text,
            placeholder = if (typing) "" else "необязательно",
            placeholderStyle = KcalTheme.type.time.copy(color = colors.text3),
            imeAction = ImeAction.Done,
            modifier = Modifier.weight(1f).alignByBaseline(),
        )
    }
}

/**
 * Клетчатка — плиткой под числами, как у них и у названия: голая строка читалась подписью,
 * и вписать в неё никому не приходило в голову. Необязательна — на многих пачках её нет;
 * пустая — «неизвестно», а не ноль.
 */
@Composable
private fun FiberTile(state: ScanState) {
    val colors = KcalTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val field = state.fiber
    val typing = state.typing === field
    val tint = colors.fiber
    val shape = RoundedCornerShape(KcalShapes.tile)
    val background by animateColorAsState(
        when {
            typing -> colors.surface
            field.filled -> tint.tile
            else -> colors.chip
        },
        tween(FILL_MS),
    )

    Row(
        modifier = Modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(if (typing) Modifier.border(2.dp, tint.fill, shape) else Modifier)
            .clickable {
                state.startTyping(field)
                keyboard?.show()
            }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SproutIcon(tint.fill, size = 12.dp)
        Spacer(Modifier.size(6.dp))
        // Подпись, число, подсказка и «г» — на одной строке текста: шрифты разные, и по центру они расходились.
        Text("КЛЕТЧАТКА", style = KcalTheme.type.capsTile, color = tint.text, maxLines = 1, modifier = Modifier.alignByBaseline())
        Spacer(Modifier.size(12.dp))
        val style = KcalTheme.type.number.copy(fontSize = 17.sp)
        FieldInput(
            state = state,
            field = field,
            style = style.copy(color = colors.text),
            cursor = tint.fill,
            placeholder = if (typing) "" else "если есть на пачке",
            placeholderStyle = KcalTheme.type.chip.copy(color = colors.text3),
            imeAction = ImeAction.Done,
            // Пустое — подсказка до края плитки; вписанное — по ширине числа, и «г» встаёт за ним.
            modifier = (if (field.filled || typing) Modifier.width(IntrinsicSize.Min) else Modifier.weight(1f)).alignByBaseline(),
        )
        if (field.filled) Text(" г", style = KcalTheme.type.time, color = colors.text3, modifier = Modifier.alignByBaseline())
    }
}

/** Четыре окошка в порядке строк этикетки: белки, жиры, углеводы, калории. */
@Composable
private fun FieldCards(state: ScanState) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldCard(state, state.prot, "белки", "Б", Macro.PROTEIN, Modifier.weight(1f))
        FieldCard(state, state.fat, "жиры", "Ж", Macro.FAT, Modifier.weight(1f))
        FieldCard(state, state.carb, "углеводы", "У", Macro.CARB, Modifier.weight(1f))
        FieldCard(state, state.kcal, "ккал", "ккал", null, Modifier.weight(1f))
    }
}

/**
 * Окошко одного числа.
 *
 * Пустое — серое, с полоской набранных голосов: значение встаёт, только когда
 * несколько кадров подряд прочитали одно и то же, и видеть надо, **какое**
 * не набирается, — это подсказывает, что подвинуть. Заполненное — цвета своего
 * макроса. Набираемое — с рамкой.
 *
 * @param macro `null` — калории: своего цвета у них нет, они складываются из всех трёх
 */
@Composable
private fun FieldCard(
    state: ScanState,
    field: ScanField,
    label: String,
    key: String,
    macro: Macro?,
    modifier: Modifier,
) {
    val colors = KcalTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val tint = macro?.colors()
    val typing = state.typing === field
    val missing = state.isMissing(field)
    val accent = tint?.fill ?: colors.text
    val shape = RoundedCornerShape(KcalShapes.tile)

    val background by animateColorAsState(
        when {
            typing -> colors.surface
            !missing -> tint?.tile ?: colors.chip
            else -> colors.chip
        },
        tween(FILL_MS),
    )
    val progress by animateFloatAsState(if (missing) state.progress(key) else 1f, tween(FILL_MS))

    Column(
        modifier = modifier
            .clip(shape)
            .background(background)
            .then(if (typing) Modifier.border(2.dp, accent, shape) else Modifier)
            .clickable {
                state.startTyping(field)
                keyboard?.show()
            }
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        Text(
            label.uppercase(),
            style = KcalTheme.type.capsTile,
            color = tint?.text ?: colors.text2,
            maxLines = 1,
        )
        Row(
            modifier = Modifier.padding(top = 3.dp).height(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val style = KcalTheme.type.number.copy(fontSize = 17.sp)
            FieldInput(
                state = state,
                field = field,
                style = style.copy(color = if (missing && !typing) colors.text3 else colors.text),
                cursor = accent,
                placeholder = if (typing) "" else "—",
                placeholderStyle = style.copy(color = colors.text3),
                imeAction = ImeAction.Next,
                modifier = Modifier.width(IntrinsicSize.Min),
            )
            if (macro != null && field.text.isNotEmpty()) {
                Text(" г", style = KcalTheme.type.time, color = colors.text3)
            }
        }
        MiniBar(
            fraction = progress,
            fill = if (missing) accent.copy(alpha = 0.55f) else accent,
            height = 3.dp,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

/**
 * Похожий продукт из справочника — под числами, потому что он их альтернатива:
 * таблицу не прочесть, а «Творог 5%» в справочнике есть. Подписан своими
 * калориями, чтобы человек сверил их с пачкой, прежде чем взять.
 */
@Composable
private fun MatchChoice(candidate: FoodCandidate, onPick: () -> Unit) {
    val colors = KcalTheme.colors
    Column(Modifier.padding(top = 12.dp)) {
        CapsLabel("похоже на")
        KcalChip(onClick = onPick, background = colors.chip, modifier = Modifier.padding(top = 6.dp)) {
            Text(
                candidate.displayName,
                style = KcalTheme.type.chip,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            ChipNumbers("· ${candidate.nutriments.kcal100} ккал на 100 г", colors.text3)
        }
    }
}

@Composable
private fun Note(text: String, color: Color) {
    Text(
        text,
        style = KcalTheme.type.body,
        color = color,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** Заполнение окошка: за глазом успевает, за кадром — тоже. */
private const val FILL_MS = 280
