package n7.kcalai.feature.diary

import n7.kcalai.mascot.MascotQuestion
import kotlin.test.Test
import kotlin.test.assertEquals

/** Кнопки под вопросом — ответ человека именно на этот вопрос, его словами. */
class AskAnswersTest {

    @Test
    fun `на «ходишь по дорожке» отвечают «хожу» или «нет дорожки» — а не отказом от подключения`() {
        assertEquals("Хожу — подключи" to "Нет дорожки", askAnswers(MascotQuestion.TREADMILL))
    }
}
