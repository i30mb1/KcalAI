package n7.kcalai.feature.diary

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Android растит шрифт не линейно: мелкий — почти во весь масштаб, крупный — едва. Место под «101/140»,
 * посчитанное как одна крупная величина, выходило меньше самого числа, и последние цифры обрезались.
 */
class TileNumberTest {

    @Test
    fun `крупный шрифт Android — число плитки помещается целиком`() {
        val room = 328.dp
        val inside = (room - 12.dp) / 3 - 16.dp

        for (fontScale in listOf(1.15f, 1.3f, 1.5f, 1.8f, 2f)) {
            with(Density(density = 3f, fontScale = fontScale)) {
                val size = tileNumberSize(15.sp, tileNumberScale(room, tileNumberWidth(15.sp)))

                assertTrue(size.toDp() * 0.6f * 7 <= inside + 0.1.dp, "масштаб $fontScale: ${size.toDp() * 0.6f * 7} из $inside")
            }
        }
    }
}
