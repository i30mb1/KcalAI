package n7.kcalai.ui

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Удалённое сообщение рассыпается на крошки: волной слева направо, крошки улетают и гаснут. */
class DustTest {

    private val opaque = 0xFF336699.toInt()

    /** Картинка 8 x 4: левая половина закрашена, правая прозрачна. */
    private val half = IntArray(8 * 4) { i -> if (i % 8 < 4) opaque else 0 }

    @Test
    fun `крошки — только из закрашенного по клетке на крошку`() {
        val crumbs = crumbsOf(half, width = 8, height = 4, cell = 2, random = Random(1))
        assertEquals(4, crumbs.size, "левая половина 4 x 4 при клетке 2 — четыре крошки")
        assertTrue(crumbs.all { it.x < 4f && it.color == opaque })
    }

    @Test
    fun `в начале крошки на своих местах и видны а в конце погасли`() {
        val crumb = crumbsOf(half, 8, 4, 2, Random(1)).first()
        val start = crumb.at(0f)
        assertEquals(crumb.x, start.x)
        assertEquals(crumb.y, start.y)
        assertEquals(1f, start.alpha)
        assertEquals(0f, crumb.at(1f).alpha)
    }

    @Test
    fun `волна идёт слева направо — правые крошки трогаются позже`() {
        val wide = IntArray(40 * 2) { opaque }
        val crumbs = crumbsOf(wide, width = 40, height = 2, cell = 2, random = Random(3))
        val left = crumbs.filter { it.x < 10f }.maxOf { it.delay }
        val right = crumbs.filter { it.x >= 30f }.minOf { it.delay }
        assertTrue(left < right, "левые до $left, правые от $right")
    }

    /** Край распада рваный, как у тлеющей бумаги: внутри строки крошки трогаются не строго по порядку. */
    @Test
    fun `край рваный — в строке крошки трогаются не по порядку`() {
        val crumbs = crumbsOf(IntArray(60 * 20) { opaque }, width = 60, height = 20, cell = 2, random = Random(7))
        val ragged = crumbs.groupBy { it.y }.values.any { row ->
            val delays = row.sortedBy { it.x }.map { it.delay }
            delays != delays.sorted()
        }
        assertTrue(ragged, "все строки трогаются ровно слева направо — край выйдет сеткой")
    }

    /**
     * Нетронутое волной рисуется снимком, а не крошками — иначе текст с первого кадра превращается в мозаику.
     * Край рваный, поэтому нетронутое в строке — не один хвост, а куски: каждый рисуется одним снимком.
     */
    @Test
    fun `нетронутое в строке — куски подряд из ещё не тронутых крошек`() {
        val crumbs = crumbsOf(IntArray(40 * 2) { opaque }, width = 40, height = 2, cell = 2, random = Random(9))
        val row = crumbs.filter { it.y == 0f }.sortedBy { it.x }
        for (t in listOf(0f, 0.1f, 0.2f, 0.3f, 0.45f, 1f)) {
            val covered = intactRuns(row, t, cell = 2, width = 40).flatMap { (it.first until it.last + 1).toList() }
            val expected = row.filter { it.delay > t }.flatMap { (it.x.toInt() until it.x.toInt() + 2).toList() }
            assertEquals(expected, covered, "t = $t")
        }
    }

    /** Оторвавшись, крошка миг висит облачком у своего места, и только потом её сдувает. */
    @Test
    fun `крошка сначала зависает рядом со своим местом`() {
        val crumbs = crumbsOf(IntArray(200 * 40) { opaque }, 200, 40, 2, Random(5))
        crumbs.forEach { c ->
            val hang = c.at(c.delay + 0.1f)
            val away = c.at(c.delay + 0.5f)
            val near = abs(hang.x - c.x) + abs(hang.y - c.y)
            val far = abs(away.x - c.x) + abs(away.y - c.y)
            assertTrue(near < far * 0.12f, "крошка $c: висит в $hang, улетает в $away")
        }
    }

    @Test
    fun `крошки летят вверх и вправо`() {
        val crumbs = crumbsOf(IntArray(20 * 20) { opaque }, 20, 20, 2, Random(5))
        crumbs.forEach { c ->
            val mid = c.at(c.delay + 0.3f)
            assertTrue(mid.x > c.x && mid.y < c.y, "крошка $c в $mid")
        }
    }
}
