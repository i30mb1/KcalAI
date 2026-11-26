package n7.kcalai.feature.diary

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Жест «назад» начинается у края экрана — дни он листать не должен. */
class EdgeSwipeTest {

    @Test
    fun `палец у края — это системный жест, а не листание`() {
        assertTrue(startsAtEdge(x = 5f, width = 1080, left = 80, right = 80))
        assertTrue(startsAtEdge(x = 1075f, width = 1080, left = 80, right = 80))
        assertFalse(startsAtEdge(x = 540f, width = 1080, left = 80, right = 80))
    }

    @Test
    fun `жестов у краёв нет — листается отовсюду`() {
        assertFalse(startsAtEdge(x = 0f, width = 1080, left = 0, right = 0))
        assertFalse(startsAtEdge(x = 1080f, width = 1080, left = 0, right = 0))
    }
}
