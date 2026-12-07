package n7.kcalai.feature.diary

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Свёрнута ли шапка дневника.
 *
 * Сворачивается, когда лента ушла с начала ([leftStart]) или открылась клавиатура. Раскрывается жестом —
 * потянуть ленту вниз, когда выше ничего нет ([pulled]), — или когда клавиатура ушла и место есть.
 *
 * Раскрытую жестом шапку сворачивает только человек: листает ленту пальцем ([scrolledOn]) или садится писать.
 * Сама лента после такого жеста может уйти с начала — на iPhone пружина отскакивает с разгоном, — и шапка
 * закрывалась, едва открывшись.
 */
internal class HeaderFold {

    var collapsed by mutableStateOf(false)
        private set

    /** Раскрыл человек: лента сама её не свернёт. */
    private var heldOpen = false

    /** Лента ушла с начала — прокруткой, записью или пружиной. */
    fun leftStart() {
        if (!heldOpen) collapsed = true
    }

    /** Человек пальцем листает ленту дальше. */
    fun scrolledOn() {
        heldOpen = false
        collapsed = true
    }

    /**
     * Потянул вниз, когда выше ничего нет.
     *
     * @return раскрылась ли шапка сейчас — один раз на жест: непотраченного хватает на каждый кадр
     */
    fun pulled(): Boolean {
        if (!collapsed) return false
        collapsed = false
        heldOpen = true
        return true
    }

    /** Клавиатура пришла — шапка уходит сразу; ушла — возвращается, если лента под ней поместится ([fits]). */
    fun keyboard(shown: Boolean, fits: Boolean = false) {
        heldOpen = false
        if (shown) collapsed = true else if (collapsed && fits) collapsed = false
    }
}
