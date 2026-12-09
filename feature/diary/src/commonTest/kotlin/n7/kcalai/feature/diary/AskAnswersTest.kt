package n7.kcalai.feature.diary

import n7.kcalai.mascot.MascotQuestion
import kotlin.test.Test
import kotlin.test.assertEquals

/** Кнопки под вопросом — ответ человека именно на этот вопрос, его словами. */
class AskAnswersTest {

    @Test
    fun `на «считать шаги телефона» отвечают «считай» — просьбой Зёрнышку а не безличным действием`() {
        assertEquals("Считай" to "Не надо", askAnswers(MascotQuestion.STEPS))
    }
}
