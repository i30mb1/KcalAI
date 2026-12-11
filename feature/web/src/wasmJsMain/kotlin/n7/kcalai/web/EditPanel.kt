package n7.kcalai.web

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import n7.kcalai.model.formatCentigrams
import n7.kcalai.ui.KcalShapes
import n7.kcalai.ui.KcalTheme
import n7.kcalai.ui.Macro
import n7.kcalai.ui.MacroColors
import n7.kcalai.ui.SproutIcon
import n7.kcalai.ui.colors
import n7.kcalai.ui.tileLabel
import n7.kcalai.webapi.WEB_GRAMS_MAX
import n7.kcalai.webapi.WEB_NAME_MAX
import n7.kcalai.webapi.WebEntry
import n7.kcalai.webapi.stepGrams
import n7.kcalai.ui.filterInput
import n7.kcalai.webapi.fullName
import n7.kcalai.webapi.ToPhone
import n7.kcalai.webapi.ProductEdit
import n7.kcalai.webapi.WebProductForm
import n7.kcalai.webapi.WEB_PRODUCT_NAME_MAX
import n7.kcalai.model.fiberFor
import n7.kcalai.model.forGrams
import n7.kcalai.model.portionFiber
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

/**
 * Правка продукта — панелью справа от ленты, а не в пузырьке: лента под ней не сдвигается. Заголовок — короткое
 * имя продукта в ленте, его правят прямо здесь; полное название — под ним. Вес полем и шагами по десять, под ним —
 * сколько выйдет. Enter или «Готово» — записать, Esc или клик мимо — по фону, ленте, строке ввода — оставить как
 * было. Удаление — словом: крестик читался как «закрыть». Тап по «на 100 г» раскрывает сам продукт — полное
 * название и КБЖУ на 100 г, как правка продукта в приложении; у блюда строка не нажимается — оно из своих продуктов.
 *
 * @param onDone новые граммы, новое короткое имя и правка продукта; `null` — это не меняли (или передумали всё)
 */
@Composable
fun EditPanel(
    entry: WebEntry,
    width: Dp,
    onDone: (grams: Int?, name: String?, product: ToPhone.Correct?) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
    val typed = remember(entry.id) {
        val grams = entry.grams.toString()
        // Курсор в конце, без выделения: число видно спокойно, а не подсвеченным, будто его сейчас сотрут.
        TextFieldState(grams, initialSelection = TextRange(grams.length))
    }
    val grams = typed.text.toString().toIntOrNull()?.takeIf { it in 1..WEB_GRAMS_MAX }
    val nameField = remember(entry.id) { TextFieldState(entry.name) }
    val name = nameField.text.toString()
    val fullName = entry.fullName
    // Сам продукт — полями, как их набирают; раскрыт он или нет, переживает смену размера окна.
    val start = remember(entry.id) { WebProductForm.of(entry) }
    var productOpen by rememberSaveable(entry.id) { mutableStateOf(false) }
    val product = remember(entry.id) { start?.let { ProductFields(it) } }
    val productEdit = if (productOpen && product != null) product.form().edit(entry) else ProductEdit.Same
    val corrected = (productEdit as? ProductEdit.Changed)?.message
    // Поправили цифры — порция сразу по новым, а не в пропорции к старой.
    val totals = corrected?.per100?.forGrams(grams ?: 0) ?: entry.at(grams ?: 0)
    val fiber = corrected?.per100?.fiberFor(grams ?: 0) ?: entry.fiberAt(grams ?: 0)
    val canSave = grams != null && productEdit != ProductEdit.Wrong
    val done = { onDone(grams?.takeIf { it != entry.grams }, name.takeIf { it.trim() != entry.name }, corrected) }
    val keys = Modifier.onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.Enter, Key.NumPadEnter -> {
                if (canSave) done()
                true
            }
            Key.Escape -> {
                onDone(null, null, null)
                true
            }
            else -> false
        }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(entry.id) { focus.requestFocus() }
    fun step(by: Int) {
        typed.setTextAndPlaceCursorAtEnd(stepGrams(grams, by).toString())
    }

    Column(
        modifier = modifier
            .dismissOutside { onDone(null, null, null) }
            .width(width)
            .shadow(12.dp, RoundedCornerShape(PANEL_RADIUS.dp))
            .clip(RoundedCornerShape(PANEL_RADIUS.dp))
            .background(colors.surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // В низком окне прокручивается содержимое, а «Удалить» и «Готово» остаются на месте.
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                // Короткое имя — как в ленте; тонкая линия под ним говорит, что его можно поменять.
                BasicTextField(
                    state = nameField,
                    // Две строки, а не одна: длинное название видно целиком, а не уезжает вбок. Enter — «Готово», не перенос.
                    inputTransformation = filterInput { it.replace("\n", "").take(WEB_NAME_MAX) },
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 2),
                    textStyle = type.title.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.text),
                    modifier = keys
                        .fillMaxWidth()
                        .drawBehind {
                            val y = size.height - 1.dp.toPx() / 2
                            drawLine(colors.chip, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                        }
                        .padding(bottom = 5.dp),
                )
                // Полное название — под ним: товар видно целиком. Раскрыт продукт — название в его поле.
                if (!productOpen && name.trim() != fullName) Text(fullName, style = type.macro, color = colors.text2)
                // Тап по числу открывает его цель — сам продукт: поля встают под строкой, а она остаётся на месте.
                // У блюда своих цифр нет — строка просто подсказка.
                Row(
                    // Повторный тап сворачивает: правка продукта не уйдёт, вес и имя — как набраны.
                    modifier = if (product == null) Modifier else Modifier
                        .press(RoundedCornerShape(KcalShapes.chip), colors.text.copy(alpha = HOVER_ALPHA)) { productOpen = !productOpen }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("на 100 г: ${start?.kcal ?: entry.at(PER_100).kcal} ккал", style = type.macro, color = colors.text3)
                    start?.let {
                        // Клетчатка — за ростком, как в телефоне; неизвестная — прочерком: видно, что её можно вписать.
                        Text("  ·  ", style = type.macro, color = colors.text3)
                        SproutIcon(colors.text3, size = 10.dp)
                        Text(" ${it.fiber.ifEmpty { "–" }}", style = type.macro, color = colors.text3)
                    }
                }
                if (productOpen && product != null) ProductEditor(product, keys, Modifier.padding(top = 6.dp))
            }
            // Вес — посередине, шаги по бокам; поле одной ширины при любом числе — кнопки не съезжают.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                StepButton("−$GRAMS_STEP") { step(-GRAMS_STEP) }
                Row(verticalAlignment = Alignment.Bottom) {
                    BasicTextField(
                        state = typed,
                        inputTransformation = filterInput { it.filter(Char::isDigit).take(5) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = type.hero.copy(fontSize = GRAMS_SP.sp, lineHeight = GRAMS_SP.sp, color = colors.text, textAlign = TextAlign.End),
                        cursorBrush = SolidColor(colors.text),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = keys
                            .width(GRAMS_FIELD_DP.dp)
                            .focusRequester(focus),
                    )
                    Text("г", style = type.title, color = colors.text3, modifier = Modifier.padding(start = 3.dp, bottom = 2.dp))
                }
                StepButton("+$GRAMS_STEP") { step(GRAMS_STEP) }
            }
            Text("${totals.kcal} ккал", style = type.number, color = colors.text2, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            // Макросы порции и её клетчатка — плитками их цветов, как в шапке.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(Macro.PROTEIN to totals.protCg, Macro.FAT to totals.fatCg, Macro.CARB to totals.carbCg).forEach { (macro, centigrams) ->
                    val palette = macro.colors()
                    PortionTile(formatCentigrams(centigrams), palette, Modifier.weight(1f)) {
                        Text(macro.tileLabel, style = type.capsTile, color = palette.text, maxLines = 1)
                    }
                }
                // Слово «клетчатка» в четверть панели не влезает — её знак, росток, как в шапке.
                PortionTile(portionFiber(fiber), colors.fiber, Modifier.weight(1f)) { SproutIcon(colors.fiber.text, size = 12.dp) }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Удалить",
                style = type.chip,
                color = colors.error,
                modifier = Modifier
                    .press(RoundedCornerShape(KcalShapes.chip), colors.error.copy(alpha = HOVER_ALPHA), onDelete)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
            )
            Spacer(Modifier.weight(1f))
            PageChip("Готово", primary = canSave, onClick = { if (canSave) done() })
        }
    }
}

/** Поля продукта: полное название, КБЖУ и клетчатка на 100 г. */
private class ProductFields(start: WebProductForm) {
    val name = field(start.name)
    val kcal = field(start.kcal)
    val prot = field(start.prot)
    val fat = field(start.fat)
    val carb = field(start.carb)
    val fiber = field(start.fiber)

    fun form() = WebProductForm(
        name.text.toString(), kcal.text.toString(), prot.text.toString(), fat.text.toString(), carb.text.toString(), fiber.text.toString(),
    )

    private fun field(text: String) = TextFieldState(text, initialSelection = TextRange(text.length))
}

/** Полное название и плитки «на 100 г» в цветах макросов; курсор — только по клику в поле, Enter — записать. */
@Composable
private fun ProductEditor(fields: ProductFields, keys: Modifier, modifier: Modifier) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicTextField(
            state = fields.name,
            inputTransformation = ProductNameInput,
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 3),
            textStyle = type.macro.copy(color = colors.text2),
            cursorBrush = SolidColor(colors.text),
            modifier = keys
                .fillMaxWidth()
                .clip(RoundedCornerShape(KcalShapes.tile))
                .background(colors.chip)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
        // Калории и клетчатка, под ними макросы — как в правке продукта в приложении.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Per100Tile(fields.kcal, "ККАЛ", colors.chip, colors.text3, digitsOnly = true, keys, Modifier.weight(1f))
            Per100Tile(
                fields.fiber, "КЛЕТЧАТКА", colors.fiber.tile, colors.fiber.text, digitsOnly = false, keys, Modifier.weight(1f),
                placeholder = "–",
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Macro.entries.forEach { macro ->
                val field = when (macro) {
                    Macro.PROTEIN -> fields.prot
                    Macro.FAT -> fields.fat
                    Macro.CARB -> fields.carb
                }
                val palette = macro.colors()
                Per100Tile(field, macro.tileLabel, palette.tile, palette.text, digitsOnly = false, keys, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Per100Tile(
    field: TextFieldState,
    label: String,
    background: Color,
    labelColor: Color,
    digitsOnly: Boolean,
    keys: Modifier,
    modifier: Modifier,
    /** Что видно в пустом поле. */
    placeholder: String = "",
) {
    val colors = KcalTheme.colors
    // Вся плитка — поле: курсор ставится кликом в любом месте, а не только по цифрам.
    BasicTextField(
        state = field,
        inputTransformation = if (digitsOnly) KcalInput else GramsInput,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = KcalTheme.type.number.copy(color = colors.text),
        cursorBrush = SolidColor(colors.text),
        keyboardOptions = KeyboardOptions(keyboardType = if (digitsOnly) KeyboardType.Number else KeyboardType.Decimal),
        modifier = keys
            .then(modifier)
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(background),
        decorator = { input ->
            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Box {
                    if (field.text.isEmpty()) Text(placeholder, style = KcalTheme.type.number, color = colors.text3)
                    input()
                }
                Text(label, style = KcalTheme.type.capsTile, color = labelColor, maxLines = 1)
            }
        },
    )
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    Text(
        text,
        style = KcalTheme.type.number,
        color = colors.text,
        modifier = Modifier
            .press(RoundedCornerShape(KcalShapes.chip), colors.text.copy(alpha = HOVER_ALPHA), onClick)
            .background(colors.chip)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    )
}

@Composable
private fun PortionTile(value: String, palette: MacroColors, modifier: Modifier, sign: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(palette.tile)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(value, style = KcalTheme.type.number, color = KcalTheme.colors.text, maxLines = 1)
        sign()
    }
}

// Фильтры полей продукта.
private val ProductNameInput = filterInput { it.replace("\n", "").take(WEB_PRODUCT_NAME_MAX) }
private val KcalInput = filterInput { text -> text.filter(Char::isDigit).take(3) }
private val GramsInput = filterInput { text -> text.filter { it.isDigit() || it == ',' || it == '.' }.take(6) }

private const val PANEL_RADIUS = 18
private const val PER_100 = 100
private const val GRAMS_STEP = 10
private const val GRAMS_SP = 30
/** Пять моноширинных цифр крупного шрифта. */
private const val GRAMS_FIELD_DP = 96
