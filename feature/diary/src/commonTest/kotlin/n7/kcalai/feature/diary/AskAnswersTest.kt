package n7.kcalai.feature.diary

import n7.kcalai.mascot.MascotQuestion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Кнопки под вопросом — ответ человека именно на этот вопрос, его словами. */
class AskAnswersTest {

    @Test
    fun `на «считать шаги телефона» отвечают «считай» — просьбой Зёрнышку а не безличным действием`() {
        assertEquals("Считай" to "Не надо", askAnswers(MascotQuestion.STEPS))
    }

    @Test
    fun `на «включить» про соседей отвечают «включай»`() {
        assertEquals("Расскажи" to "Не сейчас", askAnswers(MascotQuestion.SHARE))
    }

    @Test
    fun `на «пустишь» про рабочий стол отвечают «заходи»`() {
        assertEquals("Заходи" to "Не надо", askAnswers(MascotQuestion.WIDGET))
        assertEquals("Заходите" to "Не надо", askAnswers(MascotQuestion.WIDGET_TRIO), "просятся втроём")
    }

    /** «Записать?» — «Запиши»; про браузер — «Пусти»: после ответа слово остаётся в переписке репликой человека. */
    @Test
    fun `соседу и браузеру отвечают просьбой`() {
        assertEquals("Запиши" to "Не надо", OFFER_ANSWERS)
        assertEquals("Пусти" to "Не пускай", BROWSER_ANSWERS)
    }

    /**
     * Инфинитив — «Записать», «Отправить», «Вернуть» — это подпись действия, а не слова человека.
     * Кнопка остаётся в ленте как его ответ, и говорить он должен сам: «Запиши», «Отправляй», «Верни».
     */
    @Test
    fun `ни одна кнопка-ответ в ленте не безличный инфинитив`() {
        val answers = MascotQuestion.entries.flatMap { askAnswers(it).toList() } +
            OFFER_ANSWERS.toList() + BROWSER_ANSWERS.toList() +
            listOf(SET_GOAL_ANSWER, ADD_FOOD_ANSWER, ASK_AI_ANSWER, UNDO_ANSWER, SEND_ANSWER)

        val impersonal = answers.filter { answer -> answer.split(' ').any { it.endsWith("ть") || it.endsWith("ться") } }
        assertTrue(impersonal.isEmpty(), impersonal.toString())
    }
}
