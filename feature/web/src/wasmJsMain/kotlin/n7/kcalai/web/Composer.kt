package n7.kcalai.web

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import n7.kcalai.model.MealType
import n7.kcalai.model.chipGrams
import n7.kcalai.model.gramsTypedAfter
import n7.kcalai.model.lineIsName
import n7.kcalai.model.title
import n7.kcalai.ui.KcalShapes
import n7.kcalai.ui.KcalTheme
import n7.kcalai.ui.colors
import n7.kcalai.webapi.PageState
import n7.kcalai.webapi.ToPhone
import n7.kcalai.webapi.WebSuggestion
import n7.kcalai.webapi.defaultMeal

/** Пауза в наборе перед поиском — как у строки ввода в приложении. */
private const val SEARCH_DEBOUNCE_MS = 200L

/**
 * Строка ввода: тот же поиск, что в приложении, подсказки — чипсами над ней.
 * ↑ и ↓ выбирают подсказку, Enter записывает выбранную, Esc очищает строку.
 * Клавиатурные действия — без анимации: их повторяют десятки раз подряд.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Composer(diary: PageState.Diary, link: PhoneLink) {
    val colors = KcalTheme.colors
    val field = rememberTextFieldState()
    val input = field.text.toString()
    var focused by remember { mutableStateOf(false) }
    val found = diary.suggestionsFor(input)
    // Перечень («гречка 200, курица 150»): записываются все; тапнутое по одному из ряда уходит.
    val several = diary.suggestions?.takeIf { it.several && it.query == input.trim() }
    var taken by remember(found) { mutableStateOf(emptySet<Int>()) }
    var selected by remember(found) { mutableStateOf(0) }
    // В прошлый день «сейчас» нет: приём выбирает человек, по умолчанию — первый незаписанный.
    val past = diary.day.date < diary.day.today
    var meal by remember(diary.day.date) { mutableStateOf(diary.day.defaultMeal()) }
    // Вписанное первым тапом: держится, пока в строке стоит его название, — к нему дописывают вес.
    var chosen by remember { mutableStateOf<Chosen?>(null) }
    val pick = chosen?.takeIf { input.startsWith(it.item.name) }

    LaunchedEffect(input) {
        if (chosen != null && pick == null) chosen = null
        if (input.isBlank() || pick != null) return@LaunchedEffect
        delay(SEARCH_DEBOUNCE_MS)
        link.send(ToPhone.Search(input.trim()))
    }

    fun send(index: Int) {
        val item = found.getOrNull(index) ?: return
        link.send(ToPhone.Add(query = input.trim(), index = index, grams = item.grams, meal = meal.takeIf { past }))
    }

    /** Строка после записи: из перечня в ней остаётся только ненайденное. */
    fun rest() = several?.unknown.orEmpty().joinToString(", ")

    /** Второй тап или Enter: записать вписанное — с дописанным весом, а нет его — с угаданным. */
    fun record(pick: Chosen) {
        val grams = gramsTypedAfter(pick.item.name, input) ?: pick.item.grams
        link.send(ToPhone.Add(query = pick.query, index = pick.index, grams = grams, meal = meal.takeIf { past }))
        chosen = null
        field.clearText()
    }

    fun add(index: Int) {
        val item = found.getOrNull(index) ?: return
        // Вес не назван — первый тап вписывает продукт в строку: можно дописать граммы. Угаданная порция —
        // вторым тапом. Перечень — несколько блюд одной строки, его не подменить одним названием. Название
        // уже стоит в строке целиком — вписывать нечего, тап записывает.
        if (item.guessed && several == null && !lineIsName(item.name, input)) {
            chosen = Chosen(input.trim(), index, item)
            field.setTextAndPlaceCursorAtEnd("${item.name} ")
            return
        }
        send(index)
        if (several != null && (taken + index).size < found.size) taken = taken + index else field.setTextAndPlaceCursorAtEnd(rest())
    }

    fun submit() {
        if (pick != null) return record(pick)
        // Enter — «принять выбранный чипс» как есть: человек нажал запись, а не выбирал.
        if (several == null) {
            if (found.getOrNull(selected) == null) return
            send(selected)
            field.setTextAndPlaceCursorAtEnd(rest())
            return
        }
        found.indices.filter { it !in taken }.forEach(::send)
        field.setTextAndPlaceCursorAtEnd(rest())
    }

    Column(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (past) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                MealType.entries.forEach { option ->
                    PageChip(option.title, primary = option == meal, onClick = { meal = option })
                }
            }
        }
        // Подсказки встают над полем, когда есть что подсказать, — и лента над ними уступает место.
        if (pick != null) {
            Row {
                val typed = gramsTypedAfter(pick.item.name, input)
                val grams = chipGrams(typed ?: pick.item.grams, guessed = typed == null && pick.item.guessed)
                SuggestionChip(pick.item, chosen = true, grams = grams, onClick = { record(pick) })
            }
        } else if (found.isNotEmpty() || diary.nothingFor(input)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                found.forEachIndexed { index, item ->
                    // У перечня выбраны все: Enter запишет каждое.
                    if (index !in taken) {
                        SuggestionChip(
                            item,
                            chosen = several != null || index == selected,
                            grams = chipGrams(item.grams, item.guessed).takeIf { lineIsName(item.name, input) },
                            onClick = { add(index) },
                        )
                    }
                }
                if (diary.nothingFor(input)) {
                    Text("Не нашлось", style = KcalTheme.type.chip, color = colors.text3, modifier = Modifier.padding(vertical = 9.dp))
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(KcalShapes.input))
                .background(colors.surface)
                .border(1.dp, if (focused) colors.text.copy(alpha = 0.25f) else colors.line, RoundedCornerShape(KcalShapes.input))
                .padding(horizontal = 22.dp, vertical = 17.dp),
        ) {
            if (input.isEmpty()) {
                Text("Что было на тарелке…", style = KcalTheme.type.input, color = colors.text3)
            }
            BasicTextField(
                state = field,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = KcalTheme.type.input.copy(color = colors.text),
                cursorBrush = SolidColor(colors.text),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Enter, Key.NumPadEnter -> {
                                submit()
                                true
                            }
                            Key.DirectionDown -> {
                                if (found.isNotEmpty()) selected = (selected + 1) % found.size
                                found.isNotEmpty()
                            }
                            Key.DirectionUp -> {
                                if (found.isNotEmpty()) selected = (selected - 1 + found.size) % found.size
                                found.isNotEmpty()
                            }
                            Key.Escape -> {
                                field.clearText()
                                true
                            }
                            else -> false
                        }
                    },
            )
        }
    }
}

/**
 * Вписанное в строку первым тапом.
 *
 * @param query строка, по которой нашлось, и [index] в той выдаче — по ним телефон знает, что записать
 */
private class Chosen(val query: String, val index: Int, val item: WebSuggestion)

/**
 * Подсказка — одно название: выбирают по нему. Граммы [grams] — у той, что тап или Enter запишет
 * в дневник: вписанной в строку или чьё название набрано целиком; угаданные — с «~». Калории видны у записи. Выбранная — тёмная, с ↵.
 */
@Composable
private fun SuggestionChip(item: WebSuggestion, chosen: Boolean, grams: String? = null, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    val ink = if (chosen) colors.onBubble else colors.text
    Row(
        modifier = Modifier
            .press(RoundedCornerShape(KcalShapes.chip), ink.copy(alpha = HOVER_ALPHA), onClick)
            .background(if (chosen) colors.bubble else colors.chip)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            item.name,
            style = KcalTheme.type.chip,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 280.dp),
        )
        if (grams != null) {
            Text(
                grams,
                style = KcalTheme.type.time,
                color = if (chosen) colors.onBubble2 else colors.text3,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        if (chosen) {
            Text("↵", style = KcalTheme.type.time, color = colors.onBubble2, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** Чипс-действие: главный — тёмный, как реплика человека, остальные — светлые. */
@Composable
fun PageChip(text: String, primary: Boolean, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    val ink = if (primary) colors.onBubble else colors.text
    Text(
        text,
        style = KcalTheme.type.chip,
        color = ink,
        modifier = Modifier
            .press(RoundedCornerShape(KcalShapes.chip), ink.copy(alpha = HOVER_ALPHA), onClick)
            .background(if (primary) colors.bubble else colors.chip)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
