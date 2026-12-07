package n7.kcalai.feature.diary

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Шапку, которую человек раскрыл сам — потянул ленту вниз, — сворачивает тоже только он: пальцем, листая
 * ленту дальше, или клавиатурой. На iPhone лента после такого жеста сама уходит с начала — пружина отскакивает
 * с разгоном, — и шапка закрывалась, едва открывшись.
 */
class HeaderFoldTest {

    @Test
    fun `лента ушла с начала — шапка свернулась`() {
        val fold = HeaderFold()

        fold.leftStart()

        assertTrue(fold.collapsed)
    }

    @Test
    fun `потянул вниз — шапка раскрылась`() {
        val fold = HeaderFold().apply { leftStart() }

        assertTrue(fold.pulled(), "раскрылась — пора убрать клавиатуру")

        assertFalse(fold.collapsed)
        assertFalse(fold.pulled(), "второй кадр того же жеста ничего не делает")
    }

    @Test
    fun `раскрыл сам — лента сама ушла с начала а шапка открыта`() {
        val fold = HeaderFold().apply { leftStart() }
        fold.pulled()

        fold.leftStart()

        assertFalse(fold.collapsed)
    }

    @Test
    fun `раскрыл сам — пальцем листает дальше и шапка свернулась`() {
        val fold = HeaderFold().apply { leftStart() }
        fold.pulled()

        fold.scrolledOn()

        assertTrue(fold.collapsed)
    }

    @Test
    fun `раскрыл сам — клавиатура свернула шапку и дальше всё как обычно`() {
        val fold = HeaderFold().apply { leftStart() }
        fold.pulled()

        fold.keyboard(shown = true)
        assertTrue(fold.collapsed)

        fold.keyboard(shown = false, fits = true)
        assertFalse(fold.collapsed, "ушла клавиатура и места хватает — шапка вернулась")
        fold.leftStart()
        assertTrue(fold.collapsed, "раскрыл не человек — лента сворачивает, как прежде")
    }

    @Test
    fun `ушла клавиатура а места мало — шапка свёрнута`() {
        val fold = HeaderFold()
        fold.keyboard(shown = true)

        fold.keyboard(shown = false, fits = false)

        assertTrue(fold.collapsed)
    }
}
