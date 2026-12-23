package n7.kcalai.nearby

import n7.kcalai.database.Choice
import n7.kcalai.database.PeerOfferDao
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.database.SentOfferDao

/**
 * Пришедшее от соседа — в базу, откуда его возьмёт лента.
 *
 * Через базу, а не прямым вызовом экрана: сосед присылает, когда присылает,
 * и пережить закрытие экрана предложение должно так же, как сообщения
 * персонажей. Лента подхватит его сама — она и так строится из базы.
 */
class DatabaseOfferInbox(private val dao: PeerOfferDao, private val sent: SentOfferDao) : OfferInbox {

    override suspend fun waiting(day: Long): Int = dao.waitingCount(day)

    override suspend fun receive(offer: PeerOfferEntity) {
        // Подтверждение потерялось — сосед отправил ещё раз: еда та же, и второй вопрос о ней не нужен.
        if (dao.repeat(offer.dateEpochDay, offer.fromName, offer.displayName, offer.grams, offer.replyKey) > 0) return
        dao.insert(offer)
    }

    override suspend fun has(key: String): Boolean = dao.countKey(key) > 0

    override suspend fun answered(answer: OfferAnswer): Boolean {
        if (sent.countKey(answer.key) == 0) return false
        sent.answer(answer.key, if (answer.yes) Choice.YES else Choice.NO)
        return true
    }
}
