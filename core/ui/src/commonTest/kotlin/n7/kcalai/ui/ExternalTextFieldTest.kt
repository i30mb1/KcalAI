package n7.kcalai.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Поле, чьё значение живёт снаружи.
 *
 * Набранное уходит наружу и возвращается на кадр-другой позже. Запоздалое эхо не должно
 * откатывать уже набранные буквы, а подстановка извне (скан, камера, очистка после записи)
 * должна встать в поле с курсором в конце — иначе вес дописывается перед названием.
 */
class ExternalTextFieldTest {

    @Test
    fun startsWithValueAndCursorAtEnd() {
        val field = ExternalTextField("борщ")

        assertEquals("борщ", field.state.text.toString())
        assertEquals(TextRange(4), field.state.selection)
    }

    @Test
    fun typedTextIsSentOnce() {
        val field = ExternalTextField("")

        field.state.setTextAndPlaceCursorAtEnd("б")

        assertEquals("б", field.edited())
        assertNull(field.edited())
    }

    @Test
    fun unchangedTextIsNotSent() {
        assertNull(ExternalTextField("борщ").edited())
    }

    @Test
    fun lateEchoDoesNotRollBackTyping() {
        val field = ExternalTextField("")
        field.type("б")
        field.type("бо")
        field.type("бор")

        field.receive("б")
        field.receive("бо")

        assertEquals("бор", field.state.text.toString())
    }

    @Test
    fun substitutionFromOutsideReplacesTextWithCursorAtEnd() {
        val field = ExternalTextField("")
        field.type("кеф")

        field.receive("Кефир 2,5%")

        assertEquals("Кефир 2,5%", field.state.text.toString())
        assertEquals(TextRange(10), field.state.selection)
    }

    @Test
    fun substitutionIsNotSentBack() {
        val field = ExternalTextField("")

        field.receive("Кефир")

        assertNull(field.edited())
    }

    @Test
    fun clearingAfterSubmitEmptiesTheField() {
        val field = ExternalTextField("")
        field.type("борщ")
        field.receive("борщ")

        field.receive("")

        assertEquals("", field.state.text.toString())
    }

    @Test
    fun repeatedEchoOfSameValueIsIgnored() {
        val field = ExternalTextField("")
        field.type("б")
        field.type("бо")

        field.receive("б")
        field.receive("б")

        assertEquals("бо", field.state.text.toString())
    }

    @Test
    fun typingAfterSubstitutionIsSent() {
        val field = ExternalTextField("")
        field.receive("Кефир")

        field.state.setTextAndPlaceCursorAtEnd("Кефир 200")

        assertEquals("Кефир 200", field.edited())
    }

    private fun ExternalTextField.type(text: String) {
        state.setTextAndPlaceCursorAtEnd(text)
        edited()
    }
}
