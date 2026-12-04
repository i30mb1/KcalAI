package n7.kcalai.repositories

import kotlin.test.assertTrue
import kotlinx.datetime.atStartOfDayIn
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import n7.kcalai.model.TreadmillSample
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant

/** Шаги дня — телефона и дорожки вместе, без двойного счёта: телефон в кармане на дорожке тоже шагает. */
class StepsRepositoryTest {

    private val zone = TimeZone.UTC
    private val walkDao = MemoryWalkDao()
    private val walks = WalkRepository(walkDao, zone)
    private val today = LocalDate(2026, 11, 25).toEpochDays()
    private fun at(hour: Int, minute: Int = 0) = LocalDateTime(2026, 11, 25, hour, minute).toInstant(zone).toEpochMilliseconds()

    private val clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(at(20))
    }

    /** Телефон: 100 шагов в час весь день, а пока шли по дорожке (18:00–18:30) — ещё 1500 «шагов в кармане». */
    private val pocket = object : PhoneSteps {
        override suspend fun between(from: Long, to: Long): Int {
            val hours = (to - from) / 3_600_000.0
            val walk = (minOf(to, at(18, 30)) - maxOf(from, at(18))).coerceAtLeast(0) / 1_800_000.0
            return (hours * 100 + walk * 1_500).toInt()
        }
    }

    private suspend fun walk() = walks.record(TreadmillSample(speedKmh = 4.0, distanceM = 2_000, kcal = 80, elapsedS = 1_800), at(18, 30))

    @Test
    fun `шаги телефона и дорожки складываются, а телефон на дорожке не считается дважды`() = runBlocking {
        walk()
        val day = StepsRepository(walks, pocket, zone, clock).day(today)

        val treadmill = walks.day(today).single().steps.toInt()
        assertEquals(treadmill, day.treadmill)
        assertEquals(1_950, day.phone, "20 часов по 100, без получаса прогулки — без её 50 и 1500 в кармане")
        assertEquals(day.phone!! + treadmill, day.total)
    }

    @Test
    fun `телефон шаги не отдаёт — только дорожка`() = runBlocking {
        walk()
        val silent = object : PhoneSteps {
            override suspend fun between(from: Long, to: Long): Int? = null
        }
        val day = StepsRepository(walks, silent, zone, clock).day(today)

        assertNull(day.phone)
        assertEquals(day.treadmill, day.total)
    }

    /**
     * Шагомер на время замолчал — шаги дня не убывают: остаются последние известные, и счётчик на странице
     * не прыгает вниз.
     */
    @Test
    fun `телефон замолчал — остаются последние известные шаги дня`() = runBlocking {
        var awake = true
        val sleepy = object : PhoneSteps {
            override suspend fun between(from: Long, to: Long): Int? = if (awake) pocket.between(from, to) else null
        }
        val steps = StepsRepository(walks, sleepy, zone, clock)
        val known = steps.day(today).phone

        awake = false
        assertEquals(known, steps.day(today).phone)
    }

    @Test
    fun `неделя шагов — по дням, вместе с телефоном`() = runBlocking {
        walk()
        val week = StepsRepository(walks, pocket, zone, clock).observeWeek(today).first()

        assertEquals((today - 6..today).toList(), week.map { it.first })
        assertEquals(StepsRepository(walks, pocket, zone, clock).day(today).total, week.last().second)
        assertEquals(2_400, week.first().second, "прошлый день — целиком: 24 часа по 100")
    }

    /** Считает, сколько раз спросили шагомер: каждый вопрос — вызов в Play services. */
    private class Counting(private val inner: PhoneSteps) : PhoneSteps {
        val asked = mutableListOf<LongRange>()
        override suspend fun between(from: Long, to: Long): Int? {
            asked += from..to
            return inner.between(from, to)
        }
    }

    /** Пакет дорожки — раз в секунду, пока идут: шаги дорожки растут, а шагомер телефона на это не спрашивают. */
    private suspend fun stride(second: Int) =
        walks.record(TreadmillSample(speedKmh = 4.0, distanceM = 2_000 + second * 1, kcal = 80, elapsedS = 1_800 + second), at(18, 30) + second * 1_000L)

    @Test
    fun `пакеты дорожки не дёргают шагомер телефона — день`() = runTest {
        walk()
        val phone = Counting(pocket)
        val shown = mutableListOf<DaySteps>()
        backgroundScope.launch { StepsRepository(walks, phone, zone, clock).observeDay(today).collect { shown += it } }
        runCurrent()
        val asked = phone.asked.size

        repeat(5) { stride(it + 1); runCurrent() }

        assertEquals(asked, phone.asked.size, "шагомер спрашивают раз в минуту, а не на каждый пакет")
        assertTrue(shown.last().treadmill > shown.first().treadmill, "шаги дорожки растут с каждым пакетом")
        assertEquals(1_950, shown.last().phone)
    }

    @Test
    fun `пакеты дорожки не дёргают шагомер телефона — неделя`() = runTest {
        walk()
        val phone = Counting(pocket)
        val shown = mutableListOf<List<Pair<Long, Int>>>()
        backgroundScope.launch { StepsRepository(walks, phone, zone, clock).observeWeek(today).collect { shown += it } }
        runCurrent()
        val asked = phone.asked.size

        repeat(5) { stride(it + 1); runCurrent() }

        assertEquals(asked, phone.asked.size, "шагомер спрашивают раз в минуту, а не на каждый пакет")
        assertTrue(shown.last().last().second > shown.first().last().second, "сегодня растёт с каждым пакетом")
    }

    /** Прошлые дни уже не меняются: раз в минуту перечитывается только сегодня. */
    @Test
    fun `раз в минуту неделя перечитывает только сегодня`() = runTest {
        val phone = Counting(pocket)
        backgroundScope.launch { StepsRepository(walks, phone, zone, clock).observeWeek(today).collect {} }
        runCurrent()
        phone.asked.clear()

        advanceTimeBy(60_001)
        runCurrent()

        val todayFrom = LocalDate.fromEpochDays(today).atStartOfDayIn(zone).toEpochMilliseconds()
        assertTrue(phone.asked.isNotEmpty(), "сегодня перечитали")
        assertTrue(phone.asked.all { it.first >= todayFrom }, "прошлые дни не спрашивали: ${phone.asked}")
    }

    /** Прошлый день не перечитывают по минутам: он кончился. */
    @Test
    fun `прошлый день не перечитывается раз в минуту`() = runTest {
        val phone = Counting(pocket)
        backgroundScope.launch { StepsRepository(walks, phone, zone, clock).observeDay(today - 1).collect {} }
        runCurrent()
        val asked = phone.asked.size

        advanceTimeBy(5 * 60_001)
        runCurrent()

        assertEquals(asked, phone.asked.size)
    }
}

