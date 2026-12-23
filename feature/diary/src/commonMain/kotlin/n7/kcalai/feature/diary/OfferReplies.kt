package n7.kcalai.feature.diary

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import n7.kcalai.database.Choice
import n7.kcalai.database.PeerOfferDao
import n7.kcalai.nearby.OfferAnswer
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * Ответы на присланную еду — её отправителям: записали или нет.
 *
 * Отправителя ищут по имени, как соседа в ряду «кому»: адреса у телефонов меняются, а имя — то, чем он
 * назвался. Не нашёлся (закрыл приложение, ушёл) — ответ остаётся в базе до следующего раза.
 */
class OfferReplies(
    private val offers: PeerOfferDao,
    private val peers: NearbyPeers,
    private val clock: Clock,
) {

    /** Разослать всё, о чём отправители ещё не знают. Никому не должны — никого и не ищем: поиск держит радио. */
    suspend fun deliver() {
        var waiting = offers.unreplied(since = (clock.now() - REPLY_FOR).toEpochMilliseconds())
        if (waiting.isEmpty()) return
        withTimeoutOrNull(SHARE_LOOK) {
            peers.look().first { around ->
                waiting = waiting.filterNot { offer ->
                    val sender = around.find { it.name == offer.fromName } ?: return@filterNot false
                    val key = offer.replyKey ?: return@filterNot true
                    val told = peers.answer(sender.id, OfferAnswer(key, yes = offer.choice == Choice.YES))
                    if (told) offers.markReplied(offer.id, clock.now().toEpochMilliseconds())
                    told
                }
                waiting.isEmpty()
            }
        }
    }

    private companion object {
        /** Позже ответ уже никому не нужен — и искать отправителя при каждом открытии незачем. */
        val REPLY_FOR = 2.days
    }
}
