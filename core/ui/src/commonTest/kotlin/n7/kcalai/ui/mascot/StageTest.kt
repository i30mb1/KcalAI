package n7.kcalai.ui.mascot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Правила сцены: как персонажи считают тычки, куда смотрят, когда засыпают
 * и где над ними встаёт облачко.
 */
class StageTest {

    // --- Тычки ----------------------------------------------------------------------------

    @Test
    fun `тычки считаются пока идут подряд`() {
        val meter = PokeMeter()

        assertEquals(1, meter.poke(0).count)
        assertEquals(2, meter.poke(1_000).count)
        assertEquals(3, meter.poke(2_000).count)
    }

    @Test
    fun `пауза сбрасывает счёт`() {
        val meter = PokeMeter()
        meter.poke(0)
        meter.poke(1_000)

        assertEquals(1, meter.poke(6_000).count)
    }

    @Test
    fun `двойной тап — трюк медленный второй тык — нет`() {
        val quick = PokeMeter()
        assertFalse(quick.poke(0).trick)
        assertTrue(quick.poke(200).trick)

        val slow = PokeMeter()
        slow.poke(0)
        assertFalse(slow.poke(800).trick)
    }

    /** Спам пальцем — не повод для трюка на каждом тапе: трюк только второй в серии. */
    @Test
    fun `сто тапов подряд не ломают счёт`() {
        val meter = PokeMeter()

        val pokes = (0 until 100).map { meter.poke(it * 100L) }

        assertEquals((1..100).toList(), pokes.map { it.count })
        assertEquals(listOf(2), pokes.filter { it.trick }.map { it.count })
    }

    // --- Поглаживание ---------------------------------------------------------------------

    @Test
    fun `случайно задели — ещё не погладили`() {
        val meter = PetMeter()

        assertFalse(meter.stroke(0.4f))
        assertFalse(meter.petting)
    }

    @Test
    fun `гладят дальше — мурлычет снова но не на каждый сдвиг пальца`() {
        val meter = PetMeter()

        val purrs = (0 until 100).count { meter.stroke(0.1f) }

        assertTrue(meter.petting)
        assertTrue(purrs in 5..8, "за десять ширин — $purrs")
    }

    @Test
    fun `убрали руку — счёт заново`() {
        val meter = PetMeter()
        meter.stroke(2f)

        meter.reset()

        assertFalse(meter.petting)
        assertFalse(meter.stroke(0.4f))
    }

    @Test
    fun `рука на персонаже — от края до края а в стороне её нет`() {
        val size = IntSize(120, 100)

        assertEquals(0f, handOn(Offset(60f, 50f), size))
        assertEquals(-1f, handOn(Offset(0f, 50f), size))
        assertEquals(1f, handOn(Offset(130f, 50f), size), "чуть за краем — ещё на нём")
        assertNull(handOn(Offset(400f, 50f), size))
        assertNull(handOn(Offset(60f, -200f), size))
    }

    // --- Взгляд ---------------------------------------------------------------------------

    @Test
    fun `далёкий палец — взгляд до упора в его сторону`() {
        val look = gaze(from = Offset(100f, 100f), to = Offset(900f, 100f), reachPx = 300f)

        assertEquals(1f, look.x, 0.001f)
        assertEquals(0f, look.y, 0.001f)
    }

    @Test
    fun `близкий палец — взгляд вполсилы палец на персонаже — прямо`() {
        val near = gaze(from = Offset(100f, 100f), to = Offset(100f, 250f), reachPx = 300f)
        assertEquals(0.5f, near.y, 0.001f)

        assertEquals(Offset.Zero, gaze(from = Offset(100f, 100f), to = Offset(100.4f, 100f), reachPx = 300f))
    }

    @Test
    fun `взгляд никогда не длиннее единицы`() {
        val targets = listOf(Offset(-5_000f, 3_000f), Offset(0f, 0f), Offset(220f, 99f), Offset(101f, 101f))

        targets.forEach { target ->
            val look = gaze(from = Offset(100f, 100f), to = target, reachPx = 300f)
            assertTrue(hypot(look.x, look.y) <= 1.0001f, "$target → $look")
        }
    }

    // --- Облачко --------------------------------------------------------------------------

    private val screen = IntSize(1_080, 2_000)
    private val bubble = IntSize(400, 120)

    @Test
    fun `облачко — над персонажем хвостиком к нему`() {
        val mascot = Rect(left = 400f, top = 800f, right = 520f, bottom = 900f)

        val placed = speechPlacement(mascot, bubble, screen, marginPx = 32)

        assertEquals(IntOffset(260, 800 - 120 - SPEECH_GAP_PX), placed.offset)
        assertFalse(placed.tailUp)
        assertEquals(200, placed.tailX)
    }

    @Test
    fun `у верхнего края — под персонажем`() {
        val mascot = Rect(left = 400f, top = 60f, right = 520f, bottom = 160f)

        val placed = speechPlacement(mascot, bubble, screen, marginPx = 32)

        assertTrue(placed.tailUp)
        assertEquals(160 + SPEECH_GAP_PX, placed.offset.y)
    }

    @Test
    fun `у бокового края — прижато к краю а хвостик всё равно у персонажа`() {
        val mascot = Rect(left = 0f, top = 800f, right = 60f, bottom = 900f)

        val placed = speechPlacement(mascot, bubble, screen, marginPx = 32)

        assertEquals(32, placed.offset.x)
        assertEquals(TAIL_INSET_PX, placed.tailX, "хвостик сдвинут к персонажу до упора")
    }

    /**
     * Персонаж стоит в углу своей реплики, и над ним — её текст. Облачко сверху
     * легло бы на реплику того же цвета, и обе слились бы в кашу.
     */
    @Test
    fun `над персонажем его реплика — облачко встаёт под ним`() {
        val mascot = Rect(left = 40f, top = 800f, right = 140f, bottom = 900f)
        val reply = Rect(left = 150f, top = 600f, right = 900f, bottom = 900f)

        val placed = speechPlacement(mascot, bubble, screen, marginPx = 32, taken = listOf(reply))

        assertTrue(placed.tailUp)
        assertEquals(900 + SPEECH_GAP_PX, placed.offset.y)
    }

    @Test
    fun `занято и сверху и снизу — облачко встаёт там где закроет меньше`() {
        val mascot = Rect(left = 400f, top = 800f, right = 520f, bottom = 900f)
        val above = Rect(left = 0f, top = 600f, right = 1_080f, bottom = 790f)
        val below = Rect(left = 0f, top = 905f, right = 300f, bottom = 950f)

        val placed = speechPlacement(mascot, bubble, screen, marginPx = 32, taken = listOf(above, below))

        assertTrue(placed.tailUp)
    }

    @Test
    fun `сверху занято а снизу край экрана — облачко всё равно над персонажем`() {
        val mascot = Rect(left = 400f, top = 1_820f, right = 520f, bottom = 1_920f)
        val reply = Rect(left = 0f, top = 1_600f, right = 1_080f, bottom = 1_810f)

        val placed = speechPlacement(mascot, bubble, screen, marginPx = 32, taken = listOf(reply))

        assertFalse(placed.tailUp)
    }

    /** Двое заговорили разом: второе облачко не ложится на первое. */
    @Test
    fun `облачки соседей не ложатся друг на друга`() {
        val egg = Rect(left = 300f, top = 800f, right = 420f, bottom = 900f)
        val butter = Rect(left = 480f, top = 800f, right = 600f, bottom = 900f)

        val placed = speechPlacements(
            listOf(SpeechRequest(egg, bubble), SpeechRequest(butter, bubble)),
            screen,
            marginPx = 32,
        )

        assertFalse(placed[0].tailUp)
        assertTrue(placed[1].tailUp)
    }
}
