package n7.kcalai.mascot.voice

import kotlin.test.assertFalse
import n7.kcalai.mascot.MascotQuestion
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import n7.kcalai.mascot.Chronotype
import n7.kcalai.mascot.Facts
import n7.kcalai.mascot.KNOWN_KEYS
import n7.kcalai.mascot.MissedMeal
import n7.kcalai.mascot.WalkFacts
import n7.kcalai.mascot.WeekFacts
import n7.kcalai.model.MealType
import n7.kcalai.model.Mascot
import n7.kcalai.model.Mascot.BUTTER
import n7.kcalai.model.Mascot.EGG
import n7.kcalai.model.Mascot.GRAIN
import n7.kcalai.model.Sex

/**
 * Что и как говорят трое.
 *
 * Тексты пишутся руками, и ошибки в них — не опечатки, а поломки иллюзии:
 * «ты ел» женщине, «{gap}» в шторке, выдуманная цифра, упрёк за ужин.
 * Всё это ловится здесь, а не человеком.
 */
class VoicesTest {

    private val expectedCast: Map<Topic, Set<Mascot>> = buildMap {
        Topic.entries.forEach { put(it, setOf(EGG, BUTTER, GRAIN)) }
        put(Topic.LONG_GAP, setOf(BUTTER, GRAIN))
        put(Topic.EMPTY_DAY, setOf(EGG, GRAIN))
        put(Topic.STREAK_KEEP, setOf(EGG))
        put(Topic.PROTEIN_LEFT, setOf(EGG))
        put(Topic.YESTERDAY_WIN, setOf(BUTTER))
        put(Topic.NAME_THANKS, setOf(EGG))
        put(Topic.WRITE_YES, setOf(GRAIN))
        put(Topic.WRITE_NO, setOf(GRAIN))
        put(Topic.WRITE_DENIED, setOf(GRAIN))
        put(Topic.GOAL_REACHED, setOf(EGG, BUTTER))
        put(Topic.SEARCH_LOADING, setOf(EGG))
        put(Topic.SEARCH_WAITING_WIFI, setOf(BUTTER))
        put(Topic.SEARCH_FAILED, setOf(BUTTER))
        put(Topic.SEARCH_READY, setOf(GRAIN))
        put(Topic.ASSISTANT_LOADING, setOf(EGG))
        put(Topic.ASSISTANT_FAILED, setOf(BUTTER))
        put(Topic.ASSISTANT_READY, setOf(GRAIN))
        put(Topic.APP_NEW, setOf(BUTTER))
        put(Topic.WEB_ADDRESS, setOf(GRAIN))
        put(Topic.WEB_NO_WIFI, setOf(GRAIN))
        put(Topic.LOCAL_NETWORK_DENIED, setOf(GRAIN))
        put(Topic.WALK_DONE, setOf(GRAIN))
        put(Topic.WALK_GOAL, setOf(GRAIN))
        put(Topic.TREADMILL_YES, setOf(GRAIN))
        put(Topic.TREADMILL_FAILED, setOf(GRAIN))
        put(Topic.TREADMILL_CHANGED, setOf(GRAIN))
        put(Topic.TREADMILL_FORGOT, setOf(GRAIN))
        put(Topic.TREADMILL_SEEN, setOf(GRAIN))
        put(Topic.STEPS_YES, setOf(GRAIN))
        put(Topic.STEPS_NO, setOf(GRAIN))
        put(Topic.STEPS_FAILED, setOf(GRAIN))
        put(Topic.STREAK_DAY, setOf(EGG))
        put(Topic.WEEK_SUMMARY, setOf(BUTTER))
        put(Topic.WEB_LATER, setOf(GRAIN))
        put(Topic.DISH_HOW, setOf(EGG))
        put(Topic.DISH_SAVED, setOf(EGG))
        put(Topic.NEARBY_DENIED, setOf(GRAIN))
        put(Topic.SHARE_HOW, setOf(GRAIN))
        put(Topic.ASK_DIARY, setOf(GRAIN))
        put(Topic.WEIGHT_HOW, setOf(EGG))
        put(Topic.TDEE_READY, setOf(EGG))
    }

    /** Факты, при которых у каждой темы есть о чём сказать. */
    private fun rich(
        hour: Int = 15,
        day: Int = 2,
        name: String? = "Женя",
        sex: Sex? = null,
        daysTogether: Int = 10,
        chronotype: Chronotype? = null,
        food: String = "Гречка отварная",
    ) = Facts(
        now = LocalDateTime(2026, 11, day, hour, 30),
        name = name,
        sex = sex,
        daysTogether = daysTogether,
        minutesSinceLastEntry = 200,
        lastFood = food,
        lastEntryAt = LocalTime(12, 40),
        todayEntries = 2,
        missed = MissedMeal(MealType.LUNCH, usualHour = 13, usualFood = food, usualGrams = 200),
        protLeftG = 40,
        protIdea = "Творог 5%",
        streakDays = 6,
        daysAway = 4,
        favorite = food,
        yesterdayOnGoal = true,
        chronotype = chronotype,
        absentMinutes = 300,
        food = food,
        foodDaysInRow = 3,
        address = "http://192.168.100.200:47800/",
        treadmill = "Umay-TM-F2AF",
        tdee = 2_350,
        walk = WalkFacts(steps = 13_480, distanceM = 10_350, elapsedS = 7_100, daySteps = 21_480, stepsLeft = 7_480),
        week = WeekFacts(days = 5, goalDays = 3, food = food, steps = 48_300, stepGoalDays = 3),
    )

    /** Самые длинные факты, какие бывают: имя в двадцать букв, название — в предел. */
    private val longest = rich(name = "Александра-Виктория", food = "Творог мягкий обезжиренный «Простоквашино»")

    /** День и ночь, будни и выходные, знакомые и новенькие, с именем и без, с полом и без. */
    private val grid: List<Facts> = buildList {
        for (hour in listOf(7, 13, 19, 23)) for (day in listOf(2, 7)) for (sex in listOf(null, Sex.MALE, Sex.FEMALE))
            for (name in listOf(null, "Женя")) for (together in listOf(1, 10, 60))
                for (chronotype in listOf(null, Chronotype.LARK, Chronotype.OWL))
                    add(rich(hour = hour, day = day, name = name, sex = sex, daysTogether = together, chronotype = chronotype))
    }

    private val allLines: List<Line> = Mascot.entries.flatMap { mascot ->
        Voices.of(mascot).topics.values.flatten().flatMap { it.slots }.flatMap { it.lines }
    }

    @Test
    fun `кто говорит на какую тему`() {
        assertEquals(expectedCast, Voices.cast)
    }

    @Test
    fun `каждый из состава говорит на свою тему при любых фактах дня`() {
        for ((topic, cast) in expectedCast) for (mascot in cast) for (day in grid) {
            // Спасибо за имя говорят, только когда имя назвали.
            val facts = if (topic == Topic.NAME_THANKS) day.copy(name = day.name ?: "Женя") else day
            assertNotNull(
                Voices.of(mascot).compose(topic, facts, emptyList(), Random(facts.hashCode())),
                "$mascot молчит на $topic при $facts",
            )
        }
    }

    @Test
    fun `ни одного незакрытого плейсхолдера`() {
        forEverySaying(rich()) { topic, mascot, text ->
            assertTrue('{' !in text && '}' !in text, "$mascot, $topic: $text")
        }
    }

    @Test
    fun `реплика укладывается в длину своей темы`() {
        forEverySaying(longest) { topic, mascot, text ->
            assertTrue(text.length <= topic.kind.maxLength, "$mascot, $topic, ${text.length}: $text")
        }
    }

    /** Итог недели читается на ходу: пара цифр, а не абзац с шагами и «новая начинается». */
    @Test
    fun `итог недели — коротко`() {
        repeat(200) { seed ->
            val said = Voices.of(BUTTER).compose(Topic.WEEK_SUMMARY, longest, emptyList(), Random(seed)) ?: fail("Масло молчит об итоге недели")
            assertTrue(said.text.length <= WEEK_SUMMARY_MAX, "${said.text.length}: ${said.text}")
        }
    }

    /** Дорожки у многих нет: о шагах телефона говорят, не упоминая её. */
    @Test
    fun `о шагах телефона — без дорожки`() {
        assertFalse("дорож" in MascotQuestion.STEPS.text.lowercase(), MascotQuestion.STEPS.text)
        val grain = Voices.of(Mascot.GRAIN).topics
        listOf(Topic.STEPS_YES, Topic.STEPS_NO, Topic.STEPS_FAILED).forEach { topic ->
            grain[topic].orEmpty().flatMap { it.slots }.flatMap { it.lines }.forEach { line ->
                assertFalse("дорож" in line.text.lowercase(), "«${line.text}» — о дорожке, а её может не быть")
            }
        }
    }

    /** Адрес — ответ на «рассказать, как?»: говорит, где его открыть, а не просто сообщает, что так можно. */
    @Test
    fun `адрес говорит где его открыть`() {
        Voices.of(Mascot.GRAIN).topics[Topic.WEB_ADDRESS].orEmpty().flatMap { it.slots }.flatMap { it.lines }.forEach { line ->
            assertTrue("браузер" in line.text && "компьютер" in line.text.substringBefore("«"), "«${line.text}» — не сказано, где открыть")
            assertFalse("тоже можно" in line.text, "«${line.text}» — спросили «как», а не «можно ли»")
        }
    }

    /** Что съедено последним, видно в ленте вместе со временем: «банан в 10:23» повторяет пузырёк над репликой. */
    @Test
    fun `последнюю еду называют без времени`() {
        allLines.filter { "{last}" in it.text }.forEach { line ->
            assertFalse("{lastTime}" in line.text, "«${line.text}» — время и так видно на пузырьке")
        }
    }

    @Test
    fun `в вариантах нет цифр`() {
        allLines.forEach { assertTrue(it.text.none(Char::isDigit), "цифра в «${it.text}»") }
    }

    /** Ни упрёка, ни диеты, ни запретов — персонажи не судят еду и тело. */
    @Test
    fun `в вариантах нет запретных корней`() {
        for (line in allLines) {
            val text = line.text.lowercase()
            BANNED.firstOrNull { it in text }?.let { fail("«$it» в «${line.text}»") }
        }
    }

    @Test
    fun `родовые формы только в альтернативах`() {
        for (line in allLines) {
            val plain = TOKEN.replace(line.text, " ").lowercase()
            val words = WORD.findAll(plain).map { it.value }.toSet()
            val gendered = words intersect GENDERED
            assertTrue(gendered.isEmpty(), "$gendered без {м|ж} в «${line.text}»")
        }
    }

    @Test
    fun `в альтернативе ровно две формы`() {
        for (line in allLines) for (match in TOKEN.findAll(line.text)) {
            val body = match.groupValues[1]
            if ('|' in body) assertEquals(2, body.split('|').size, "«${line.text}»")
        }
    }

    @Test
    fun `плейсхолдеры только известные`() {
        for (line in allLines) for (match in TOKEN.findAll(line.text)) {
            val body = match.groupValues[1]
            if ('|' !in body) assertTrue(body in KNOWN_KEYS, "{$body} в «${line.text}»")
        }
    }

    /** id — отпечаток текста; у двух разных текстов он совпасть не должен. */
    @Test
    fun `id вариантов не повторяются`() {
        allLines.groupBy { it.id }.forEach { (id, lines) ->
            assertEquals(1, lines.map { it.text }.toSet().size, "один id $id у разных текстов: $lines")
        }
    }

    /**
     * «Каждый раз уникальные фразы»: двести сообщений на одну тему с одинаковыми
     * фактами — и почти все разные, а в любых двадцати подряд повторов нет вовсе.
     */
    @Test
    fun `двести сообщений подряд — почти все разные`() {
        val notes = expectedCast.filterKeys { it.kind == TopicKind.NOTE }
        for ((topic, cast) in notes) for (mascot in cast) {
            val random = Random(7)
            val memory = ArrayDeque<List<String>>()
            val texts = mutableListOf<String>()
            repeat(200) {
                val said = Voices.of(mascot).compose(topic, rich(), memory.reversed(), random)
                    ?: fail("$mascot молчит на $topic")
                texts += said.text
                memory.addLast(said.lineIds)
                if (memory.size > MEMORY) memory.removeFirst()
            }
            val unique = texts.toSet().size
            assertTrue(unique >= 180, "$mascot, $topic: разных $unique из 200")
            texts.windowed(20).forEach { window ->
                assertEquals(window.size, window.toSet().size, "$mascot, $topic: повтор в двадцати подряд")
            }
        }
    }

    /** Облачко и ответ — короткие, но первые шесть подряд не повторяются. */
    @Test
    fun `первые шесть реплик на тему — все разные`() {
        val short = expectedCast.filterKeys { it.kind != TopicKind.NOTE }
        for ((topic, cast) in short) for (mascot in cast) {
            val random = Random(3)
            val recent = mutableListOf<List<String>>()
            val texts = List(6) {
                val said = Voices.of(mascot).compose(topic, rich(), recent, random) ?: fail("$mascot молчит на $topic")
                recent.add(0, said.lineIds)
                said.text
            }
            assertEquals(6, texts.toSet().size, "$mascot, $topic: $texts")
        }
    }

    private fun lines(mascot: Mascot, topic: Topic): List<String> =
        Voices.of(mascot).topics[topic].orEmpty().flatMap { it.slots }.flatMap { it.lines }.map { it.text }

    /** В цель — это плюс-минус десятая часть: при цели две тысячи и 2190 в цель, а «ровно» было бы неправдой. */
    @Test
    fun `о цели говорят без «ровно»`() {
        (lines(BUTTER, Topic.YESTERDAY_WIN) + lines(BUTTER, Topic.WEEK_SUMMARY)).forEach { line ->
            listOf("ровно", "точно", "идеально", "прямо в цель").forEach { assertFalse(it in line.lowercase(), "«$line»") }
        }
    }

    /** Самую длинную серию никто не считает: на третий день новой «рекорд» — неправда. */
    @Test
    fun `серию не зовут рекордом`() {
        (lines(EGG, Topic.STREAK_DAY) + lines(EGG, Topic.STREAK_KEEP)).forEach { assertFalse("рекорд" in it.lowercase(), "«$it»") }
    }

    /** Сами персонажи к человеку не вернутся: слово, по которому разговор продолжится, — в каждом варианте. */
    @Test
    fun `как вернуться к разговору сказано в каждом варианте`() {
        lines(GRAIN, Topic.WEB_NO_WIFI).forEach { assertTrue("«компьютер»" in it, "«$it»") }
        lines(GRAIN, Topic.TREADMILL_FORGOT).forEach { assertTrue("«дорожка»" in it, "«$it»") }
    }

    /** На калориях одного кофе нажатие ничего не делает: сказать, где нажимать, — в каждом варианте и без слов разработчика. */
    @Test
    fun `как завести блюдо — понятно с любого варианта`() {
        lines(EGG, Topic.DISH_HOW).forEach { line ->
            assertTrue("несколько продуктов" in line, "«$line»")
            listOf("пузыр", "тап").forEach { assertFalse(it in line.lowercase(), "«$line»") }
        }
    }

    /** То же сообщение лежит и в ленте, а кнопка — только в шторке. */
    @Test
    fun `о пропущенном приёме — без кнопки которой в ленте нет`() {
        Mascot.entries.flatMap { lines(it, Topic.MISSED_MEAL) }.forEach { line ->
            listOf("кнопк", "нажати", "касани", "жми").forEach { assertFalse(it in line.lowercase(), "«$line»") }
        }
    }

    /** Приветствие, суть и прощание складываются случайно — любимое слово не звучит дважды подряд. */
    @Test
    fun `в одном сообщении любимое слово — один раз`() {
        forEverySaying(rich()) { topic, mascot, text ->
            listOf("хохол", "докладыва", "тихонько", "солнце", "яйцо").forEach { word ->
                assertTrue(text.lowercase().split(word).size <= 2, "$mascot, $topic: $text")
            }
        }
    }

    @Test
    fun `цель шагов берут разы а не дни`() {
        val said = Line("до цели дошли {weekWalked}").render(rich())
        assertEquals("До цели дошли три раза", said)
    }

    /** Отказали в поиске тех, кто рядом, — ссылка-то работает, и сказать об этом нужно. */
    @Test
    fun `без поиска рядом зовут отправить ссылкой`() {
        lines(GRAIN, Topic.NEARBY_DENIED).forEach { line ->
            assertTrue("ссылк" in line && "«Устройства поблизости»" in line, "«$line»")
            listOf("страниц", "компьютер", "сосед").forEach { assertFalse(it in line, "«$line» — просили поделиться") }
        }
        lines(GRAIN, Topic.LOCAL_NETWORK_DENIED).forEach { line ->
            assertTrue("компьютер" in line.lowercase() && "«Устройства поблизости»" in line, "«$line»")
            assertFalse("сосед" in line, "«$line» — просили компьютер")
        }
    }

    /** «Рассказать, как?» — «Расскажи»: где кружок, кому можно и что себе еда не запишется. */
    @Test
    fun `как поделиться сказано целиком`() {
        lines(GRAIN, Topic.SHARE_HOW).forEach { line ->
            assertTrue("справа над строкой" in line && "ссылкой" in line && "ебе" in line, "«$line»")
        }
    }

    private fun forEverySaying(facts: Facts, check: (Topic, Mascot, String) -> Unit) {
        for ((topic, cast) in expectedCast) for (mascot in cast) repeat(60) { seed ->
            val said = Voices.of(mascot).compose(topic, facts, emptyList(), Random(seed)) ?: fail("$mascot молчит на $topic")
            check(topic, mascot, said.text)
        }
    }

    private companion object {
        const val MEMORY = 40
        const val WEEK_SUMMARY_MAX = 75

        val BANNED = listOf(
            "обжор", "толст", "жирдя", "позор", "стыд", "срыв", "сорвал", "диет", "похуд",
            "вредн", "нельзя", "запрет", "лишн", "виноват", "наказ",
        )

        /** Формы, у которых есть род человека. О себе персонажи говорят иначе. */
        val GENDERED = setOf(
            "ел", "ела", "съел", "съела", "поел", "поела", "забыл", "забыла", "пропал", "пропала",
            "устал", "устала", "вернулся", "вернулась", "обедал", "обедала", "ужинал", "ужинала",
            "завтракал", "завтракала", "перекусил", "перекусила", "голоден", "голодна", "сыт", "сыта",
            "занят", "занята", "готов", "готова", "уверен", "уверена", "должен", "должна", "рад", "рада",
            "проснулся", "проснулась", "заглянул", "заглянула", "пришёл", "пришла", "видал", "видала",
            "прочитал", "прочитала", "лучший", "лучшая",
        )

        val WORD = Regex("""[а-яё]+""")
    }
}
