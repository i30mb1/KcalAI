package n7.kcalai.remote

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** Свой сервер чаще выключен, чем включён, и скан у полки не должен его ждать. */
class KcalServerSourceTest {

    private var calls = 0

    private fun TestScope.server(answer: suspend () -> HttpResponse?) = KcalServerSource(
        baseUrl = "https://kcal.example",
        userAgent = "test",
        lookup = { calls++; answer() },
        now = { testScheduler.currentTime },
    )

    @Test
    fun `сервер молчит — скан ждёт его не дольше четырёх секунд`() = runTest {
        val source = server { awaitCancellation() }

        assertNull(source.fetch(GTIN))
        assertEquals(4_000, currentTime)
    }

    @Test
    fun `сервер молчал — шесть часов сканы его не спрашивают`() = runTest {
        val source = server { awaitCancellation() }
        source.fetch(GTIN)

        delay(SIX_HOURS - 4_000 - 1)
        val before = currentTime
        assertNull(source.fetch(GTIN))

        assertEquals(1, calls)
        assertEquals(before, currentTime)
    }

    @Test
    fun `шесть часов прошло — сервер спрашивается снова`() = runTest {
        val source = server { awaitCancellation() }
        source.fetch(GTIN)

        delay(SIX_HOURS)
        source.fetch(GTIN)

        assertEquals(2, calls)
    }

    @Test
    fun `мгновенный отказ не запоминается — ждать он не заставлял`() = runTest {
        val source = server { null }
        source.fetch(GTIN)
        source.fetch(GTIN)

        assertEquals(2, calls)
    }

    @Test
    fun `ответ «нет такого» не запоминается — сервер на месте`() = runTest {
        val source = server { HttpResponse(404, "") }
        source.fetch(GTIN)
        source.fetch(GTIN)

        assertEquals(2, calls)
    }

    private companion object {
        const val GTIN = "4600000000017"
        const val SIX_HOURS = 6 * 60 * 60 * 1_000L
    }
}
