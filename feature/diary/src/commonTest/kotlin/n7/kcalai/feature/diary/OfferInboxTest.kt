package n7.kcalai.feature.diary

import kotlinx.coroutines.test.runTest
import n7.kcalai.database.Choice
import n7.kcalai.model.Nutriments
import n7.kcalai.nearby.DatabaseOfferInbox
import n7.kcalai.nearby.OfferPacket
import n7.kcalai.nearby.toOffer
import kotlin.test.Test
import kotlin.test.assertEquals

/** Пришедшее от соседа — в ленту: по одному разу и только пока ждёт сегодня. */
class OfferInboxTest {

    private val dao = FakePeerOfferDao()
    private val inbox = DatabaseOfferInbox(dao, FakeSentOfferDao())

    private fun offer(food: String, day: Long = TODAY) =
        OfferPacket("Аня", food, 200, Nutriments(kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130))
            .toOffer(now = 1_000, day = day)

    /** Подтверждение потерялось в эфире — сосед жмёт ещё раз, а еда у него одна. */
    @Test
    fun `та же еда второй раз пока первая ждёт — в ленте одна`() = runTest {
        inbox.receive(offer("Гречка"))
        inbox.receive(offer("Гречка"))
        inbox.receive(offer("Творог"))

        assertEquals(listOf("Гречка", "Творог"), dao.offers.value.map { it.displayName })
    }

    /** Первая карточка у соседа так и осталась недошедшей: ответа он ждёт на ту, что отправил последней. */
    @Test
    fun `та же еда второй раз — ответ уйдёт на последнюю отправку`() = runTest {
        inbox.receive(offer("Гречка").copy(replyKey = "первая"))
        inbox.receive(offer("Гречка").copy(replyKey = "вторая"))

        assertEquals(listOf("вторая"), dao.offers.value.map { it.replyKey })
    }

    /** На первую уже ответили — вторая тарелка гречки это новая еда. */
    @Test
    fun `та же еда после ответа приходит снова`() = runTest {
        inbox.receive(offer("Гречка"))
        dao.answer(dao.offers.value.single().id, Choice.YES)
        inbox.receive(offer("Гречка"))

        assertEquals(2, dao.offers.value.size)
    }

    /** Вчерашнее без ответа в сегодняшней ленте не видно — и места в ней не занимает. */
    @Test
    fun `вчерашние без ответа в предел не считаются`() = runTest {
        inbox.receive(offer("Гречка", day = TODAY - 1))
        inbox.receive(offer("Творог"))

        assertEquals(1, inbox.waiting(TODAY))
    }

    private companion object {
        const val TODAY = 20_000L
    }
}
