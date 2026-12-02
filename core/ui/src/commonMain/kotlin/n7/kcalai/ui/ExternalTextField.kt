package n7.kcalai.ui

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange

/**
 * Поле ввода, чьё значение живёт снаружи: в состоянии экрана, а не в самом поле.
 *
 * Текст меняет не только клавиатура: подставляет скан, пишет камера, строку чистит запись.
 * А набранное уходит наружу и возвращается на кадр-другой позже. Поэтому поле сверяется не
 * с тем, что пришло, а с тем, что само отправило: запоздалое эхо набранного пропускается
 * (иначе оно откатывало бы последние буквы), а подстановка извне встаёт с курсором в конце
 * (иначе вес дописывался бы перед названием).
 */
@Stable
class ExternalTextField(initial: String) {
    val state = TextFieldState(initial, TextRange(initial.length))

    /** Отправлено наружу и ещё не вернулось — по порядку. */
    private val pending = ArrayDeque<String>()

    /** Последнее, о чём поле и экран договорились: отправленное или подставленное. */
    private var current = initial

    /** Последнее пришедшее снаружи: одно и то же значение разбирается один раз. */
    private var received = initial

    /** Значение снаружи. Эхо набранного пропускает, подстановку ставит в поле. */
    fun receive(value: String) {
        if (value == received) return
        received = value
        val echo = pending.indexOf(value)
        if (echo >= 0) {
            repeat(echo + 1) { pending.removeFirst() }
            return
        }
        pending.clear()
        current = value
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }

    /** Что отправить наружу после правки в поле; `null` — отправлять нечего. */
    fun edited(): String? {
        val text = state.text.toString()
        if (text == current) return null
        current = text
        pending.addLast(text)
        return text
    }
}

/**
 * [TextFieldState] для поля со значением снаружи: правки уходят в [onValueChange], а новое
 * [value] встаёт в поле, если это не эхо набранного. Фильтр набора — `inputTransformation`
 * поля (см. [filterInput]): отброшенный знак не доходит ни до поля, ни до экрана.
 *
 * @param key новое поле с нуля — например, когда та же строка правит другой объект
 */
@Composable
fun rememberExternalTextField(value: String, onValueChange: (String) -> Unit, key: Any? = null): TextFieldState {
    val field = remember(key) { ExternalTextField(value) }
    SideEffect { field.receive(value) }
    val send by rememberUpdatedState(onValueChange)
    LaunchedEffect(field) {
        snapshotFlow { field.state.text.toString() }.collect { field.edited()?.let(send) }
    }
    return field.state
}

/** Фильтр набора: в поле остаётся то, что вернул [clean], — например, только цифры. */
fun filterInput(clean: (String) -> String): InputTransformation = InputTransformation {
    val text = asCharSequence().toString()
    val cleaned = clean(text)
    if (cleaned != text) replace(0, length, cleaned)
}
