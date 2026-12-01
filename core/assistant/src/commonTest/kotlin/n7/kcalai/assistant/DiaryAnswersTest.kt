package n7.kcalai.assistant

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.model.EntrySource
import n7.kcalai.model.MealType

/**
 * Числа в ответе — от кода, слова — от модели.
 *
 * Маленькая модель путает, какое число куда: «осталось 600» вместо «съел 600».
 * Поэтому точный вопрос («сколько белка вчера?») считает код и модель не зовёт,
 * а из ответа модели уходит предложение с числом, которого ей не показывали.
 */
class DiaryAnswersTest {

    private val today = 20_000L
    private val entries = mutableMapOf<Long, List<DiaryEntryEntity>>()
    private var currentGoal: DailyGoalEntity? = null

    private val tools = DiaryTools(
        search = { _, _ -> emptyList() },
        day = { entries[it].orEmpty() },
        goal = { currentGoal },
        today = { today },
    )

    /** 100 ккал, 10 г белка, 5 г жиров, 20 г углеводов на 100 г. */
    private fun entry(day: Long, grams: Int) = DiaryEntryEntity(
        dateEpochDay = day,
        meal = MealType.LUNCH,
        displayName = "Гречка",
        grams = grams,
        kcal100 = 100,
        prot100 = 1_000,
        fat100 = 500,
        carb100 = 2_000,
        source = EntrySource.TEXT,
        foodRef = null,
        createdAt = 0,
    )

    private val silentModel: suspend () -> Flow<String> = { error("точный вопрос до модели не доходит") }

    // --- Точные вопросы ------------------------------------------------------------------

    @Test
    fun `калории за сегодня считает код — модель не зовут`() = runTest {
        entries[today] = listOf(entry(today, 300), entry(today, 200))

        val reply = tools.answer("Сколько калорий я съел сегодня?", silentModel).toList()

        assertEquals(listOf("Сегодня — 500 ккал."), reply)
    }

    @Test
    fun `белок за вчера`() = runTest {
        entries[today - 1] = listOf(entry(today - 1, 400))

        assertEquals("Вчера — 40 г белка.", tools.exactAnswer("сколько белка вчера?"))
    }

    @Test
    fun `за неделю — сумма семи дней`() = runTest {
        entries[today] = listOf(entry(today, 100))
        entries[today - 6] = listOf(entry(today - 6, 200))
        entries[today - 7] = listOf(entry(today - 7, 1_000))

        assertEquals("За неделю — 300 ккал.", tools.exactAnswer("сколько ккал за неделю?"))
    }

    @Test
    fun `остаток до цели на сегодня`() = runTest {
        entries[today] = listOf(entry(today, 500))
        currentGoal = DailyGoalEntity(fromDateEpochDay = 0, kcal = 2_000, prot = 120, fat = 70, carb = 220)

        assertEquals("До цели осталось 1500 ккал.", tools.exactAnswer("сколько ещё осталось?"))
    }

    @Test
    fun `цель перебрана — так и сказано, без минуса`() = runTest {
        entries[today] = listOf(entry(today, 2_300))
        currentGoal = DailyGoalEntity(fromDateEpochDay = 0, kcal = 2_000, prot = 120, fat = 70, carb = 220)

        assertEquals("Цель перебрана на 300 ккал.", tools.exactAnswer("сколько осталось калорий?"))
    }

    @Test
    fun `день без записей — так и сказано`() = runTest {
        assertEquals("Вчера записей нет.", tools.exactAnswer("сколько калорий вчера?"))
    }

    @Test
    fun `вопрос-суждение уходит модели`() = runTest {
        assertNull(tools.exactAnswer("можно мне ещё пиццу?"))
        assertNull(tools.exactAnswer("что я ел вчера?"))
        // Остаток без цели код не знает.
        assertNull(tools.exactAnswer("сколько осталось?"))
    }

    // --- Числа в ответе модели -----------------------------------------------------------

    @Test
    fun `предложение с выдуманным числом из ответа модели уходит`() = runTest {
        entries[today] = listOf(entry(today, 500))

        val reply = tools.answer("можно мне ещё пиццу?") {
            // Модель сама смотрит дневник и пишет ответ.
            tools.diaryDays(1)
            flowOf("Сегодня у тебя 500 ккал. Пицца добавит 900 ккал. Лучше возьми салат.")
        }.toList()

        assertEquals("Сегодня у тебя 500 ккал. Лучше возьми салат.", reply.last())
    }

    @Test
    fun `недописанное число не мелькает в ленте`() = runTest {
        entries[today] = listOf(entry(today, 500))

        val reply = tools.answer("можно мне ещё пиццу?") {
            tools.diaryDays(1)
            flowOf("Лучше ", "Лучше салат. Пицца — 9", "Лучше салат. Пицца — 900 ккал.")
        }.toList()

        assertTrue(reply.none { "9" in it }, reply.toString())
        assertEquals("Лучше салат.", reply.last())
    }

    @Test
    fun `число из вопроса — не выдумка`() = runTest {
        val reply = tools.answer("влезет ли 300 г пасты?") {
            flowOf("300 г пасты — многовато на вечер.")
        }.toList()

        assertEquals("300 г пасты — многовато на вечер.", reply.last())
    }

    @Test
    fun `сводка за несколько дней несёт итог — складывать модели не нужно`() = runTest {
        entries[today] = listOf(entry(today, 100))
        entries[today - 1] = listOf(entry(today - 1, 200))

        val summary = tools.diaryDays(2)

        assertTrue("итого за 2 дн.: 300 ккал" in summary, summary)
    }

    @Test
    fun `модели запрещено считать самой`() {
        assertFalse("adding" in AssistantPrompts.ANSWER_RULES, AssistantPrompts.ANSWER_RULES)
        assertTrue("Never add" in AssistantPrompts.ANSWER_RULES, AssistantPrompts.ANSWER_RULES)
    }
}
