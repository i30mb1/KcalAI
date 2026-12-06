package n7.kcalai.feature.diary

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Взгляд, который не дёргается от дрожи пальца.
 *
 * Направление округляется до восьмых: пока палец едет по ленте, взгляд меняется
 * десяток раз вместо шестидесяти в секунду, и пружина не перезапускается на каждом
 * кадре. Перезапуск на Kotlin/Native стоит исключение отмены, а каждое исключение
 * раскручивает стек через dyld — это видно в профиле на главном потоке.
 */
class GazeTest {

    @Test
    fun `мелкая дрожь пальца взгляд не меняет`() {
        assertEquals(Offset.Zero, steadyGaze(Offset(0.01f, -0.02f)))
    }

    @Test
    fun `направление округляется до восьмых`() {
        assertEquals(Offset(0.25f, -0.5f), steadyGaze(Offset(0.2f, -0.45f)))
    }

    @Test
    fun `после округления взгляд смотрит туда же — не дальше шестнадцатой`() {
        val values = listOf(-1f, -0.7f, -0.33f, -0.1f, 0.08f, 0.12f, 0.48f, 0.9f, 1f)
        values.forEach { value ->
            val steady = steadyGaze(Offset(value, value))
            assertTrue(abs(steady.x - value) <= 1f / 16f, "x=$value → ${steady.x}")
            assertTrue(abs(steady.y - value) <= 1f / 16f, "y=$value → ${steady.y}")
        }
    }
}
