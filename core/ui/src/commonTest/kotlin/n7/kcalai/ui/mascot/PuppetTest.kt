package n7.kcalai.ui.mascot

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import n7.kcalai.model.Mascot

/**
 * Кукла персонажа.
 *
 * Бесконечная анимация однажды уже держала экран в перерисовке на частоте дисплея,
 * пока открыт дневник, — батарея и тесты интерфейса, не дожидавшиеся покоя.
 * Поэтому каждое действие обязано кончиться и вернуть персонажа в покой.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PuppetTest {

    /** Кадр раз в 16 мс виртуального времени: анимации идут без экрана и все по одним часам. */
    private class TestFrameClock(private val scheduler: TestCoroutineScheduler) : MonotonicFrameClock {
        /** Сколько раз кто-то просил кадр: неподвижный персонаж не должен просить ни одного. */
        var frames = 0
            private set

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(FRAME_MS - scheduler.currentTime % FRAME_MS)
            frames++
            return onFrame(scheduler.currentTime * 1_000_000)
        }
    }

    @Test
    fun `каждое действие конечно короче трёх секунд и возвращает в покой`() = runTest {
        withContext(TestFrameClock(testScheduler)) {
            for (mascot in Mascot.entries) for (act in MascotAct.entries) {
                val puppet = MascotPuppet(mascot)
                val start = testScheduler.currentTime

                puppet.play(act)

                val took = testScheduler.currentTime - start
                assertTrue(took in 1..MAX_ACT_MS, "$mascot $act длится $took мс")
                assertTrue(puppet.isStill(), "$mascot после $act не в покое")
                assertEquals(MascotFace.CALM, puppet.face, "$mascot после $act")
                assertNull(puppet.emote, "$mascot после $act")
            }
        }
    }

    @Test
    fun `новое действие прерывает прошлое и покой всё равно наступает`() = runTest {
        withContext(TestFrameClock(testScheduler)) {
            val puppet = MascotPuppet(Mascot.GRAIN)

            val dizzy = launch { puppet.play(MascotAct.DIZZY) }
            delay(300)
            puppet.play(MascotAct.HOP)
            dizzy.join()

            assertTrue(puppet.isStill())
            assertEquals(MascotFace.CALM, puppet.face)
        }
    }

    @Test
    fun `уснувший просыпается по-настоящему`() = runTest {
        withContext(TestFrameClock(testScheduler)) {
            val puppet = MascotPuppet(Mascot.BUTTER)

            puppet.sleep()
            assertEquals(MascotFace.ASLEEP, puppet.face)
            assertEquals(Emote.ZZZ, puppet.emote)

            puppet.play(MascotAct.SHAKE)
            assertEquals(MascotFace.ASLEEP, puppet.face, "тряска не будит: будит касание сцены")

            puppet.wake(startled = true)
            assertEquals(MascotFace.CALM, puppet.face)
            assertNull(puppet.emote)
            assertTrue(puppet.isStill())
        }
    }

    /** Держат сколько угодно долго — но кадров это не стоит: лицо просто держится. */
    @Test
    fun `пока держат — лицо держится отпустили — покой`() = runTest {
        withContext(TestFrameClock(testScheduler)) {
            val puppet = MascotPuppet(Mascot.EGG)

            val holding = launch { puppet.hold(MascotFace.WORRIED) }
            delay(5_000)
            assertEquals(MascotFace.WORRIED, puppet.face)
            assertEquals(Emote.DROP, puppet.emote)

            holding.cancel()
            holding.join()
            assertEquals(MascotFace.CALM, puppet.face)
            assertNull(puppet.emote)
            assertTrue(puppet.isStill())
        }
    }

    // --- Плавность ------------------------------------------------------------------------

    /** Лицо, сменившееся за один кадр, — щелчок, а не выражение. */
    @Test
    fun `лицо перетекает из выражения в выражение а не щёлкает`() = runTest {
        for (act in listOf(MascotAct.SHAKE, MascotAct.DIZZY, MascotAct.YAWN, MascotAct.STARTLE, MascotAct.SULK)) {
            val clock = TestFrameClock(testScheduler)
            withContext(clock) {
                val puppet = MascotPuppet(Mascot.EGG)
                backgroundScope.launch(clock) { puppet.live() }
                val calm = puppet.faceShape()

                val acting = launch { puppet.play(act) }
                var last = calm
                var widest = 0f
                repeat(20) {
                    delay(FRAME_MS)
                    val now = puppet.faceShape()
                    widest = maxOf(widest, last.distanceTo(now))
                    last = now
                }
                val whole = calm.distanceTo(last)

                assertTrue(whole > 1f, "$act: лицо так и не сменилось")
                assertTrue(widest < whole * 0.5f, "$act: за кадр $widest из $whole")
                acting.join()
                delay(1_000)
                assertEquals(0f, calm.distanceTo(puppet.faceShape()), 0.001f, "$act: лицо не вернулось")
            }
        }
    }

    /** Ткнули посреди сальто: доворачивается, а не оказывается на ногах в тот же кадр. */
    @Test
    fun `прерванное действие доигрывает в покой а не обрывается рывком`() = runTest {
        val clock = TestFrameClock(testScheduler)
        withContext(clock) {
            val puppet = MascotPuppet(Mascot.EGG)
            backgroundScope.launch(clock) { puppet.live() }

            val trick = launch { puppet.play(MascotAct.TRICK) }
            delay(300)
            val spin = puppet.spun
            val hop = puppet.hopped
            assertTrue(spin in 60f..300f && hop > 0.3f, "сальто в разгаре: $spin, $hop")

            val nod = launch { puppet.play(MascotAct.NOD) }
            delay(FRAME_MS)

            val turned = abs((puppet.spun - spin).mod(360f).let { if (it > 180f) it - 360f else it })
            assertTrue(turned < 25f, "за кадр повернулся на $turned")
            assertTrue(abs(puppet.hopped - hop) < 0.2f, "за кадр упал с $hop до ${puppet.hopped}")

            trick.join()
            nod.join()
            delay(1_000)
            assertEquals(0f, puppet.spun, 0.01f)
            assertEquals(0f, puppet.hopped, 0.01f)
        }
    }

    // --- Поглаживание ---------------------------------------------------------------------

    @Test
    fun `пока гладят — жмурится и тянется за рукой`() = runTest {
        for (mascot in Mascot.entries) {
            val clock = TestFrameClock(testScheduler)
            withContext(clock) {
                val puppet = MascotPuppet(mascot)
                backgroundScope.launch(clock) { puppet.live() }

                puppet.stroke(1f)
                val petting = launch { puppet.pet() }
                delay(1_000)
                assertTrue(puppet.petted)
                assertEquals(MascotFace.BLISS, puppet.face)
                assertTrue(puppet.tilted > 2f, "$mascot: рука справа, наклон ${puppet.tilted}")

                puppet.stroke(-1f)
                delay(1_000)
                assertTrue(puppet.tilted < -2f, "$mascot: рука слева, наклон ${puppet.tilted}")

                puppet.letGo()
                delay(200)
                assertEquals(MascotFace.BLISS, puppet.face, "$mascot: довольный ещё миг и без руки")
                petting.join()
                delay(1_000)
                assertFalse(puppet.petted)
                assertEquals(MascotFace.CALM, puppet.face)
                assertNull(puppet.emote)
                assertTrue(puppet.isStill())
                assertEquals(0f, puppet.tilted, 0.01f)
            }
        }
    }

    /** Палец подняли и тут же погладили снова: сцена спрашивает [MascotPuppet.petted], начинать ли заново. */
    @Test
    fun `пока он доволен после ласки — его можно погладить снова`() = runTest {
        withContext(TestFrameClock(testScheduler)) {
            val puppet = MascotPuppet(Mascot.EGG)
            puppet.stroke(0f)
            val first = launch { puppet.pet() }
            delay(500)
            puppet.letGo()
            delay(100)
            assertEquals(MascotFace.BLISS, puppet.face)
            assertFalse(puppet.petted, "руки на нём нет")

            puppet.stroke(1f)
            val second = launch { puppet.pet() }
            delay(1_500)
            assertTrue(puppet.petted)
            assertTrue(puppet.tilted > 2f)
            puppet.letGo()
            first.join()
            second.join()
            assertEquals(MascotFace.CALM, puppet.face)
        }
    }

    /** Руку положили и не двигают: он жмурится сколько угодно, но экран не перерисовывает. */
    @Test
    fun `неподвижная рука кадров не стоит`() = runTest {
        val clock = TestFrameClock(testScheduler)
        withContext(clock) {
            val puppet = MascotPuppet(Mascot.BUTTER)
            puppet.stroke(0.5f)
            val petting = launch { puppet.pet() }
            delay(4_000)
            val frames = clock.frames

            delay(4_000)

            assertEquals(MascotFace.BLISS, puppet.face)
            assertEquals(frames, clock.frames)
            puppet.letGo()
            petting.join()
        }
    }

    @Test
    fun `руку убрали раньше чем он проснулся — поглаживание всё равно кончается`() = runTest {
        withContext(TestFrameClock(testScheduler)) {
            val puppet = MascotPuppet(Mascot.GRAIN)
            puppet.stroke(0f)
            puppet.letGo()

            puppet.pet()

            assertEquals(MascotFace.CALM, puppet.face)
            assertTrue(puppet.isStill())
        }
    }

    @Test
    fun `взгляд не уводит зрачки за край глаза`() {
        val looks = listOf(Offset(1f, 0f), Offset(-1f, -1f), Offset(5f, 5f), Offset(0f, -30f), Offset.Zero)

        for (look in looks) {
            val shift = eyeShift(look)
            assertTrue(hypot(shift.x, shift.y) <= MAX_EYE_SHIFT + 0.001f, "$look → $shift")
        }
        assertEquals(Offset.Zero, eyeShift(Offset.Zero))
    }

    private companion object {
        const val FRAME_MS = 16L
        const val MAX_ACT_MS = 3_000L
    }
}
