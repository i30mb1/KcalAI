package n7.kcalai.feature.diary

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/**
 * Есть ли клавиатура — по её высоте от кадра к кадру.
 *
 * «Высота больше нуля» отвечает поздно: уезжающая клавиатура выше нуля до последнего кадра, и всё, что
 * уходит вместе с ней, складывалось бы вторым движением, после паузы. Здесь она считается ушедшей, как
 * только заметно просела. Немного ниже стать она может и оставаясь на месте: панель смайликов, строка подсказок.
 */
internal class KeyboardShown {
    private var last = 0
    private var peak = 0
    private var shown = false

    fun step(height: Int): Boolean {
        when {
            height == 0 -> { shown = false; peak = 0 }
            height > last -> { shown = true; peak = maxOf(peak, height) }
            height < peak * LEAVING -> shown = false
        }
        last = height
        return shown
    }

    private companion object {
        /** Ниже этой доли полной высоты клавиатура уже не меняет вид, а уезжает. */
        const val LEAVING = 0.7f
    }
}

/**
 * Следит за клавиатурой по её высоте.
 *
 * @param physical подключена физическая: экранная прячется сама, а печатать продолжают. Спрашиваем и заранее — iOS ищет её не сразу
 * @param onDismissed клавиатуру убрали, и печатать больше некуда
 */
internal suspend fun watchKeyboard(
    heights: Flow<Int>,
    physical: () -> Boolean,
    onShown: (Boolean) -> Unit,
    onDismissed: () -> Unit,
) {
    physical()
    val keyboard = KeyboardShown()
    heights.map(keyboard::step)
        .distinctUntilChanged()
        .onEach(onShown)
        .drop(1)
        .collect { shown -> if (!shown && !physical()) onDismissed() }
}

/** Прятать ли клавиатуру после ✓: записанное ждёт следующего блюда, а физическую не спрячешь. */
internal fun submitHidesKeyboard(recorded: Boolean, physical: Boolean): Boolean = !recorded && !physical
