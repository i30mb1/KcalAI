package n7.kcalai.ui.mascot

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import n7.kcalai.model.Mascot

/** Форма лица: любое выражение — те же штрихи, поэтому одно перетекает в другое. */
class FaceShapeTest {

    @Test
    fun `любое выражение перетекает в любое и доходит до конца`() {
        for (mascot in Mascot.entries) {
            val shapes = MascotFace.entries.map { faceShape(mascot.art.face, it) }
            for (from in shapes) for (to in shapes) {
                assertEquals(0f, from.distanceTo(from.mix(to, 0f)), 0.001f)
                assertEquals(0f, to.distanceTo(from.mix(to, 1f)), 0.001f)
            }
        }
    }

    @Test
    fun `на полпути лицо между двумя выражениями`() {
        val calm = faceShape(Mascot.EGG.art.face, MascotFace.CALM)
        val happy = faceShape(Mascot.EGG.art.face, MascotFace.HAPPY)
        val half = calm.mix(happy, 0.5f)

        assertTrue(half.distanceTo(calm) < happy.distanceTo(calm))
        assertTrue(half.distanceTo(happy) < happy.distanceTo(calm))
    }

    /** Глаз-точка закрывается в чёрточку той же ширины, а дуга от моргания не меняется. */
    @Test
    fun `моргание сплющивает точку и не трогает дугу`() {
        val dot = faceShape(Mascot.EGG.art.face, MascotFace.CALM).eye
        val arc = faceShape(Mascot.EGG.art.face, MascotFace.HAPPY)

        val shut = faceShape(Mascot.EGG.art.face, MascotFace.CALM).blinked(1f)
        assertTrue(shut.width < dot.width * 0.2f)
        assertEquals(dot.width, shut.x(PenStroke.POINTS - 1) - shut.x(0) + shut.width, 0.2f)

        assertEquals(0f, arc.eye.distanceTo(arc.blinked(1f)), 0.001f)
    }
}
