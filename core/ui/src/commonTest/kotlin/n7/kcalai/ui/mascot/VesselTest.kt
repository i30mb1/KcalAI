package n7.kcalai.ui.mascot

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import n7.kcalai.model.Mascot

/** Персонаж-сосуд: где стоит уровень на рисунке. */
class VesselTest {

    @Test
    fun `пустой сосуд пуст и волна из него не торчит`() {
        Mascot.entries.map(::MascotVessel).forEach { assertTrue(it.surface(0f) - WAVE >= it.bottom, "${it.mascot}") }
    }

    @Test
    fun `полный залит доверху вместе с гребнем волны`() {
        Mascot.entries.map(::MascotVessel).forEach { assertTrue(it.surface(1f) + WAVE <= it.top, "${it.mascot}") }
    }

    @Test
    fun `половина — посередине`() {
        Mascot.entries.map(::MascotVessel).forEach { assertEquals((it.top + it.bottom) / 2, it.surface(0.5f), 0.01f) }
    }

    /** Шапка у Яйца розовая сама по себе: налитое должно быть видно под ней. */
    @Test
    fun `лицо внутри сосуда`() {
        Mascot.entries.map(::MascotVessel).forEach { assertTrue(it.leftEye.y in it.top..it.bottom, "${it.mascot}") }
    }
}
