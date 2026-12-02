package n7.kcalai.web

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.KeyboardOptions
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
import n7.kcalai.ui.colors
import n7.kcalai.ui.tileLabel
import n7.kcalai.webapi.WEB_GRAMS_MAX
import n7.kcalai.webapi.WEB_NAME_MAX
import n7.kcalai.webapi.WebEntry
import n7.kcalai.webapi.stepGrams
import n7.kcalai.ui.filterInput

/**
 * Правка продукта — панелью справа от ленты, а не в пузырьке: лента под ней не сдвигается. Заголовок — короткое
 * имя продукта в ленте, его правят прямо здесь; полное название — под ним. Вес полем и шагами по десять, под ним —
 * сколько выйдет. Enter или «Готово» — записать, Esc или клик мимо — по фону, ленте, строке ввода — оставить как
 * было. Удаление — словом: крестик читался как «закрыть».
 *
 * @param onDone новые граммы и новое короткое имя; `null` — это не меняли (или передумали всё)
 */
@Composable
fun EditPanel(entry: WebEntry, width: Dp, onDone: (grams: Int?, name: String?) -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
    val typed = remember(entry.id) {
        val grams = entry.grams.toString()
        // Курсор в конце, без выделения: число видно спокойно, а не подсвеченным, будто его сейчас сотрут.
        TextFieldState(grams, initialSelection = TextRange(grams.length))
    }
    val grams = typed.text.toString().toIntOrNull()?.takeIf { it in 1..WEB_GRAMS_MAX }
    val totals = entry.at(grams ?: 0)
    val nameField = remember(entry.id) { TextFieldState(entry.name) }
    val name = nameField.text.toString()
    val fullName = entry.full ?: entry.name
    val done = { onDone(grams?.takeIf { it != entry.grams }, name.takeIf { it.trim() != entry.name }) }
    val keys = Modifier.onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.Enter, Key.NumPadEnter -> {
                if (grams != null) done()
                true
            }
            Key.Escape -> {
                onDone(null, null)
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
            .dismissOutside { onDone(null, null) }
            .width(width)
            .shadow(12.dp, RoundedCornerShape(PANEL_RADIUS.dp))
            .clip(RoundedCornerShape(PANEL_RADIUS.dp))
            .background(colors.surface)
            .padding(18.dp),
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
            // Полное название — под ним: товар видно целиком.
            if (name.trim() != fullName) Text(fullName, style = type.macro, color = colors.text2)
            Text("на 100 г: ${entry.at(PER_100).kcal} ккал", style = type.macro, color = colors.text3)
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
        // Макросы порции — плитками их цветов, как в шапке.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MacroTile(Macro.PROTEIN, totals.protCg, Modifier.weight(1f))
            MacroTile(Macro.FAT, totals.fatCg, Modifier.weight(1f))
            MacroTile(Macro.CARB, totals.carbCg, Modifier.weight(1f))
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
            PageChip("Готово", primary = grams != null, onClick = { if (grams != null) done() })
        }
    }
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
private fun MacroTile(macro: Macro, centigrams: Int, modifier: Modifier) {
    val palette = macro.colors()
    Column(
        modifier
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(palette.tile)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(formatCentigrams(centigrams), style = KcalTheme.type.number, color = KcalTheme.colors.text)
        Text(macro.tileLabel, style = KcalTheme.type.capsTile, color = palette.text, maxLines = 1)
    }
}

private const val PANEL_RADIUS = 18
private const val PER_100 = 100
private const val GRAMS_STEP = 10
private const val GRAMS_SP = 30
/** Пять моноширинных цифр крупного шрифта. */
private const val GRAMS_FIELD_DP = 96
