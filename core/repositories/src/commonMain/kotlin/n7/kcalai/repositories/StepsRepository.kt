package n7.kcalai.repositories

import n7.kcalai.model.DAYS_IN_WEEK
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import n7.kcalai.model.Walk
import n7.kcalai.model.totals

/**
 * Шаги, которые насчитал сам телефон: Recording API на Android, Core Motion на iOS. Платформа — только
 * чтение за промежуток; что с этим делать, решает общий код.
 */
fun interface PhoneSteps {
    /** Шаги за промежуток [from, to), мс; `null` — телефон их не отдаёт (нет счётчика или доступа). */
    suspend fun between(from: Long, to: Long): Int?
}

/** Телефон без шагомера — или пока человек не разрешил его читать. */
object NoPhoneSteps : PhoneSteps {
    override suspend fun between(from: Long, to: Long): Int? = null
}

/**
 * Шаги дня: телефона — [phone] (`null` — он их не отдаёт), дорожки — [treadmill]; цель одна на сумму.
 */
data class DaySteps(val phone: Int?, val treadmill: Int) {
    val total: Int get() = (phone ?: 0) + treadmill
}

/**
 * Шаги дня вместе — телефона и дорожки. Телефон, лежащий в кармане на дорожке, шагает вместе с ней,
 * поэтому его шаги за время прогулок по дорожке не считаются: их уже посчитала дорожка, точнее.
 */
class StepsRepository(
    private val walks: WalkRepository,
    private val phone: PhoneSteps,
    private val zone: TimeZone,
    private val clock: Clock = Clock.System,
) {

    /**
     * Последние известные шаги телефона по дням. Шагомер может на время не ответить, а шаги дня не убывают,
     * поэтому остаются последние известные.
     */
    private val known = MutableStateFlow<Map<Long, Int>>(emptyMap())

    suspend fun day(date: Long): DaySteps {
        val walked = walks.day(date)
        return DaySteps(phone = phoneSteps(date, walked), treadmill = walked.totals().steps)
    }

    /**
     * Шаги дня: дорожки — на каждый её пакет, из базы; телефона — раз в минуту, и только пока день идёт.
     * Шагомер — вызов в Play services, а пакет дорожки приходит каждую секунду: спрашивать его на каждый
     * пакет — батарея впустую.
     */
    fun observeDay(date: Long): Flow<DaySteps> =
        combine(walks.observeDay(date), phoneOf(date)) { walked, phone -> DaySteps(phone, walked.totals().steps) }

    /** Шаги семи дней, кончая [date]: пары (день, шаги вместе). Прошедшие дни телефон отдаёт один раз. */
    fun observeWeek(date: Long): Flow<List<Pair<Long, Int>>> {
        val phones = combine((date - DAYS_IN_WEEK + 1..date).map(::phoneOf)) { it.toList() }
        return combine(walks.observeWeekSteps(date), phones) { treadmill, phone ->
            treadmill.mapIndexed { i, (day, steps) -> day to steps + (phone[i] ?: 0) }
        }
    }

    /** Шаги телефона за день: сегодня — раз в минуту, прошедший день — один раз: он уже не изменится. */
    private fun phoneOf(date: Long): Flow<Int?> = flow {
        while (true) {
            emit(phoneSteps(date, walks.day(date)))
            if (date < today()) break
            delay(TICK_MS)
        }
    }

    /**
     * Шаги телефона за день без тех, что он насчитал в кармане на дорожке: их уже посчитала дорожка.
     * Шагомер не ответил — последние известные.
     */
    private suspend fun phoneSteps(date: Long, walked: List<Walk>): Int? {
        val from = LocalDate.fromEpochDays(date).atStartOfDayIn(zone).toEpochMilliseconds()
        val to = min(LocalDate.fromEpochDays(date + 1).atStartOfDayIn(zone).toEpochMilliseconds(), clock.now().toEpochMilliseconds())
        if (to <= from) return 0
        val all = phone.between(from, to) ?: return known.value[date]
        val pocket = walked.sumOf { phone.between(max(it.startedAt, from), min(it.seenAt, to)) ?: 0 }
        val steps = max(0, all - pocket)
        known.update { it + (date to steps) }
        return steps
    }

    private fun today(): Long = clock.now().toLocalDateTime(zone).date.toEpochDays()

    private companion object {
        const val TICK_MS = 60_000L
    }
}
