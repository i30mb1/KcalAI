package n7.kcalai.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Нажатия по всей странице — для правки, которая закрывается кликом мимо. Фон и лента фокус у поля
 * не забирают, поэтому одной потери фокуса мало: клик по пустому месту правку не закрывал.
 */
class PageTaps {
    private val watchers = mutableListOf<(Offset) -> Unit>()

    fun watch(watcher: (Offset) -> Unit) = watchers.add(watcher)

    fun forget(watcher: (Offset) -> Unit) = watchers.remove(watcher)

    fun press(at: Offset) = watchers.toList().forEach { it(at) }
}

val LocalPageTaps = staticCompositionLocalOf { PageTaps() }

/**
 * Слушает отпускания кнопки раньше всех и ничего не забирает: кнопка под мышью нажимается как обычно. Не нажатие:
 * правка схлопнулась бы до отпускания, и соседний продукт уехал бы из-под мыши — клик по нему не дошёл бы.
 * Ставится на корень, который занимает всё окно, — его координаты и есть координаты корня.
 */
fun Modifier.watchTaps(taps: PageTaps): Modifier = pointerInput(taps) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Release) event.changes.firstOrNull()?.let { taps.press(it.position) }
        }
    }
}

/** Нажали мимо этого места — по фону, ленте, шапке или строке ввода — [onOutside]. */
@Composable
fun Modifier.dismissOutside(onOutside: () -> Unit): Modifier {
    val taps = LocalPageTaps.current
    val latest by rememberUpdatedState(onOutside)
    val bounds = remember { arrayOfNulls<Rect>(1) }
    DisposableEffect(taps) {
        val watcher: (Offset) -> Unit = { at -> if (bounds[0]?.contains(at) == false) latest() }
        taps.watch(watcher)
        onDispose { taps.forget(watcher) }
    }
    return onGloballyPositioned { bounds[0] = it.boundsInRoot() }
}
