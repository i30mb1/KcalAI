package n7.kcalai.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Реплики, которые звучат и в приложении, и на странице в браузере: текст один на все платформы,
 * каждая только рисует его по-своему.
 */
class MascotLineTest {

    /** Без пояснения непонятно, что продукты пузырька станут одним блюдом. Говорит Яйцо — хозяин блюд. */
    @Test
    fun `в «сохранить блюдом» Яйцо объясняет, что продукты станут одним блюдом`() {
        assertEquals(Mascot.EGG, NAME_DISH_LINE.mascot)
        assertTrue("блюд" in NAME_DISH_LINE.text)
    }
}
