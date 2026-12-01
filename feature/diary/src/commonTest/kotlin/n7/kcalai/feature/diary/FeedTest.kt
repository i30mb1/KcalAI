package n7.kcalai.feature.diary

import kotlinx.datetime.TimeZone
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FiberTotal
import n7.kcalai.model.MealType
import n7.kcalai.personal.MealGap
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test
import n7.kcalai.model.Mascot
import n7.kcalai.mascot.MascotQuestion
import n7.kcalai.database.Choice

/**
 * Лента дня: какой приём пищи у записи и как записи собираются в пузырьки.
 *
 * Оба правила общие для добавления и для отрисовки, и разойтись им нельзя:
 * подпись «новое добавится сюда» обязана стоять под тем пузырьком, куда запись
 * действительно попадёт.
 */
class FeedTest {

    private val zone = TimeZone.UTC

    private fun at(hour: Int, minute: Int = 0): Long = (hour * 60L + minute) * 60_000L

    private fun entry(id: Long, hour: Int, minute: Int = 0, meal: MealType) = DiaryEntryEntity(
        id = id,
        dateEpochDay = 0,
        meal = meal,
        displayName = "Еда $id",
        grams = 100,
        kcal100 = 100,
        prot100 = 0,
        fat100 = 0,
        carb100 = 0,
        source = EntrySource.TEXT,
        foodRef = "generic:$id",
        createdAt = at(hour, minute),
    )

    // --- Сегодня: по паузе, а не по приёмам -------------------------------------------------

    /** Записанное подряд — один пузырёк; пауза больше четверти часа — следующий, ниже. */
    @Test
    fun `сегодня пузырьки делит пауза в пятнадцать минут`() {
        val bubbles = groupIntoBubbles(
            listOf(
                entry(1, hour = 13, meal = MealType.LUNCH),
                entry(2, hour = 13, minute = 14, meal = MealType.LUNCH),
                entry(3, hour = 13, minute = 28, meal = MealType.SNACK),
                entry(4, hour = 13, minute = 45, meal = MealType.LUNCH),
            ),
            zone,
        )

        assertEquals(listOf(listOf(1L, 2L, 3L), listOf(4L)), bubbles.map { bubble -> bubble.entries.map { it.id } })
        assertEquals(listOf(true, true), bubbles.map { it.timed })
        assertEquals(listOf("13:00", "13:45"), bubbles.map { it.time })
        assertEquals(listOf(false, false), bubbles.map { it.active }, "куда добавится, не гадают: вниз")
    }

    /** Сегодняшнее стоит там, когда записано: поздний «обед» не уезжает наверх, в обеденные часы. */
    @Test
    fun `сегодняшний пузырёк стоит по своему времени`() {
        val bubbles = groupIntoBubbles(
            listOf(entry(1, hour = 18, meal = MealType.LUNCH), entry(2, hour = 19, meal = MealType.BREAKFAST)),
            zone,
        )

        assertEquals(listOf("18:00", "19:00"), bubbles.map { it.time })
    }

    // --- Пузырьки ------------------------------------------------------------------------

    @Test
    fun `завтрак — один пузырёк даже если к нему возвращались`() {
        val bubbles = groupIntoBubbles(
            listOf(
                entry(1, hour = 8, meal = MealType.BREAKFAST),
                entry(2, hour = 10, minute = 30, meal = MealType.BREAKFAST),
            ),
            zone,
            activeMeal = MealType.LUNCH,
        )

        assertEquals(1, bubbles.size)
        assertEquals(2, bubbles.single().entries.size)
        assertEquals("08:00", bubbles.single().time)
        assertEquals(200, bubbles.single().totals.kcal)
    }

    /** Клетчатка пузырька — сумма его записей; неизвестная у котлеты не превращается в ноль. */
    @Test
    fun `клетчатка приёма — сумма записей неизвестная остаётся пробелом`() {
        val buckwheat = entry(1, hour = 13, meal = MealType.LUNCH).copy(grams = 200, fiber100 = 270)
        val salad = entry(2, hour = 13, minute = 5, meal = MealType.LUNCH).copy(grams = 150, fiber100 = 150)
        val cutlet = entry(3, hour = 13, minute = 6, meal = MealType.LUNCH)

        val lunch = groupIntoBubbles(listOf(buckwheat, salad, cutlet), zone).single()

        assertEquals(FiberTotal(cg = 540 + 225, unknown = 1), lunch.fiber)
    }

    /** Персонаж что-то сказал после обеда — дописанное не прячется в пузырёк над его репликой. */
    @Test
    fun `после реплики персонажа новое блюдо — новым пузырьком ниже`() {
        val first = entry(1, hour = 13, meal = MealType.LUNCH)
        val later = entry(2, hour = 16, minute = 30, meal = MealType.LUNCH)

        val bubbles = groupIntoBubbles(listOf(first, later), zone, activeMeal = MealType.LUNCH, breaks = listOf(at(16)))

        assertEquals(listOf(listOf(1L), listOf(2L)), bubbles.map { bubble -> bubble.entries.map { it.id } })
        assertEquals(listOf(false, true), bubbles.map { it.active })
        assertEquals(listOf(false, true), bubbles.map { it.continued })
    }

    @Test
    fun `реплика после последней записи — «новое добавится сюда» над ней не пишут`() {
        val lunch = listOf(entry(1, hour = 13, meal = MealType.LUNCH))

        assertEquals(true, groupIntoBubbles(lunch, zone, activeMeal = MealType.LUNCH).single().active)
        assertEquals(false, groupIntoBubbles(lunch, zone, activeMeal = MealType.LUNCH, breaks = listOf(at(13, 10))).single().active)
    }

    @Test
    fun `новейшая запись ленты — где бы ни стоял её пузырёк`() {
        val bubbles = groupIntoBubbles(
            listOf(entry(1, hour = 8, meal = MealType.BREAKFAST), entry(2, hour = 13, meal = MealType.LUNCH), entry(3, hour = 14, meal = MealType.BREAKFAST)),
            zone,
            activeMeal = MealType.LUNCH,
        )

        assertEquals(NewestEntry(id = 3, index = 0), newestEntry(bubbles))
        assertEquals(null, newestEntry(emptyList()))
    }

    @Test
    fun `перекусы с разрывом больше часа — разные пузырьки`() {
        val bubbles = groupIntoBubbles(
            listOf(
                entry(1, hour = 11, meal = MealType.SNACK),
                entry(2, hour = 11, minute = 40, meal = MealType.SNACK),
                entry(3, hour = 16, meal = MealType.SNACK),
            ),
            zone,
            activeMeal = MealType.LUNCH,
        )

        assertEquals(listOf(2, 1), bubbles.map { it.entries.size })
    }

    @Test
    fun `пузырьки идут по времени суток`() {
        val bubbles = groupIntoBubbles(
            listOf(
                entry(1, hour = 8, meal = MealType.BREAKFAST),
                entry(2, hour = 11, meal = MealType.SNACK),
                entry(3, hour = 13, meal = MealType.LUNCH),
                entry(4, hour = 15, minute = 30, meal = MealType.BREAKFAST),
            ),
            zone,
            activeMeal = MealType.LUNCH,
        )

        assertEquals(listOf(MealType.BREAKFAST, MealType.SNACK, MealType.LUNCH), bubbles.map { it.meal })
    }

    @Test
    fun `перенесённая в завтрак запись встаёт перед обедом`() {
        // Человек в 13:00 записал обед, потом поправил: это был завтрак.
        // Время у записи осталось обеденное, место в ленте — уже нет.
        val bubbles = groupIntoBubbles(
            listOf(
                entry(1, hour = 12, minute = 30, meal = MealType.LUNCH),
                entry(2, hour = 13, meal = MealType.BREAKFAST),
            ),
            zone,
            activeMeal = MealType.LUNCH,
        )

        assertEquals(listOf(MealType.BREAKFAST, MealType.LUNCH), bubbles.map { it.meal })
    }

    @Test
    fun `поздний ужин и перекус между приёмами остаются на своих местах`() {
        val bubbles = groupIntoBubbles(
            listOf(
                entry(1, hour = 8, meal = MealType.BREAKFAST),
                entry(2, hour = 11, meal = MealType.SNACK),
                entry(3, hour = 13, meal = MealType.LUNCH),
                entry(4, hour = 23, minute = 30, meal = MealType.DINNER),
            ),
            zone,
            activeMeal = MealType.LUNCH,
        )

        assertEquals(
            listOf(MealType.BREAKFAST, MealType.SNACK, MealType.LUNCH, MealType.DINNER),
            bubbles.map { it.meal },
        )
    }

    @Test
    fun `активен пузырёк куда упадёт следующая запись`() {
        val bubbles = groupIntoBubbles(
            listOf(
                entry(1, hour = 8, meal = MealType.BREAKFAST),
                entry(2, hour = 13, meal = MealType.LUNCH),
            ),
            zone,
            activeMeal = MealType.LUNCH,
        )

        assertFalse(bubbles[0].active)
        assertTrue(bubbles[1].active, "выбран обед — новое добавится в него")
    }

    // --- Вопрос про пропуск ---------------------------------------------------------------

    @Test
    fun `вопрос про обед встаёт между завтраком и ужином`() {
        val bubbles = groupIntoBubbles(
            listOf(
                entry(1, hour = 8, meal = MealType.BREAKFAST),
                entry(2, hour = 19, meal = MealType.DINNER),
            ),
            zone,
        )
        val gap = MealGap(MealType.LUNCH, typicalHour = 13, suggestions = emptyList())

        assertEquals(1, gapPosition(bubbles, gap, zone))
    }

    /**
     * Вопрос встаёт после ПОСЛЕДНЕГО пузырька, начавшегося раньше типичного часа.
     *
     * Утром человек ест дважды — завтрак и перекус, — и пропущенный обед должен
     * стоять после обоих. Встав после первого, он читался бы как вопрос про то,
     * что было до перекуса, то есть про уже записанное.
     */
    @Test
    fun `вопрос встаёт после всех пузырьков что были раньше`() {
        val bubbles = groupIntoBubbles(
            listOf(
                entry(1, hour = 8, meal = MealType.BREAKFAST),
                entry(2, hour = 11, meal = MealType.SNACK),
                entry(3, hour = 19, meal = MealType.DINNER),
            ),
            zone,
        )
        val gap = MealGap(MealType.LUNCH, typicalHour = 13, suggestions = emptyList())

        assertEquals(2, gapPosition(bubbles, gap, zone), "после завтрака и перекуса, перед ужином")
    }

    @Test
    fun `без записей до типичного часа вопрос стоит первым`() {
        val bubbles = groupIntoBubbles(
            listOf(entry(1, hour = 19, meal = MealType.DINNER)),
            zone,
        )
        val gap = MealGap(MealType.BREAKFAST, typicalHour = 8, suggestions = emptyList())

        assertEquals(0, gapPosition(bubbles, gap, zone))
    }

    // --- Сообщения персонажей -------------------------------------------------------------

    /** Сообщение из шторки — часть переписки дня, и стоит оно там, когда было написано. */
    @Test
    fun `сообщение персонажа встаёт между пузырьками по времени`() {
        val bubbles = groupIntoBubbles(
            listOf(entry(1, hour = 8, meal = MealType.BREAKFAST), entry(2, hour = 13, meal = MealType.LUNCH)),
            zone,
        )
        val said = FeedItem.Said(id = 7, mascot = Mascot.GRAIN, text = "Эй!", time = "10:30", minute = 10 * 60 + 30)

        assertEquals(listOf(bubbles[0], said, bubbles[1]), interleave(bubbles, listOf(said), zone))
    }

    @Test
    fun `сообщение в ту же минуту что запись — после неё`() {
        val bubbles = groupIntoBubbles(listOf(entry(1, hour = 8, meal = MealType.BREAKFAST)), zone)
        val said = FeedItem.Said(id = 7, mascot = Mascot.EGG, text = "Принято.", time = "08:00", minute = 8 * 60)

        assertEquals(listOf(bubbles[0], said), interleave(bubbles, listOf(said), zone))
    }

    /**
     * «Время завтрака!» из шторки — и через несколько секунд кнопка «Записать».
     * Минута одна, но вопрос был раньше ответа, и в переписке он стоит выше.
     */
    @Test
    fun `сообщение написанное до записи в ту же минуту — перед ней`() {
        val bubbles = groupIntoBubbles(listOf(entry(1, hour = 8, meal = MealType.BREAKFAST)), zone)
        val asked = FeedItem.Said(id = 7, mascot = Mascot.GRAIN, text = "Время завтрака!", time = "08:00", minute = 8 * 60, at = at(8) - 5_000)
        val answered = FeedItem.Said(id = 8, mascot = Mascot.GRAIN, text = "Записал!", time = "08:00", minute = 8 * 60, at = at(8) + 2_000)

        assertEquals(listOf(asked, bubbles[0], answered), interleave(bubbles, listOf(asked, answered), zone))
    }

    /** Вопрос персонажа — такое же сообщение переписки: стоит там, когда задан, и с ответом там же. */
    @Test
    fun `вопрос встаёт между пузырьками по времени как сообщение`() {
        val bubbles = groupIntoBubbles(
            listOf(entry(1, hour = 8, meal = MealType.BREAKFAST), entry(2, hour = 13, meal = MealType.LUNCH)),
            zone,
        )
        val asked = FeedItem.Ask(
            id = 7,
            question = MascotQuestion.NAME,
            text = MascotQuestion.NAME.text,
            time = "08:00",
            minute = 8 * 60,
            at = at(8) + 1_000,
            choice = Choice.NO,
        )

        assertEquals(listOf(bubbles[0], asked, bubbles[1]), interleave(bubbles, listOf(asked), zone))
    }

    @Test
    fun `вопрос про обед считает только пузырьки`() {
        val bubbles = groupIntoBubbles(
            listOf(entry(1, hour = 8, meal = MealType.BREAKFAST), entry(2, hour = 19, meal = MealType.DINNER)),
            zone,
        )
        val said = FeedItem.Said(id = 7, mascot = Mascot.GRAIN, text = "Обед где-то бегает?", time = "14:00", minute = 14 * 60)
        val body = interleave(bubbles, listOf(said), zone)
        val gap = MealGap(MealType.LUNCH, typicalHour = 13, suggestions = emptyList())

        assertEquals(1, gapPosition(body, gap, zone), "после завтрака, перед сообщением в 14:00")
    }
}
