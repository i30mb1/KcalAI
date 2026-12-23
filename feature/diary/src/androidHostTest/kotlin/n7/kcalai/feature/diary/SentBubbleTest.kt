package n7.kcalai.feature.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import n7.kcalai.ui.KcalTheme
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Карточка отправленной еды: пометка меняется на месте, а сама карточка не двигается и не меняет размер. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class SentBubbleTest {

    private val screen = TestScreen()

    @Test
    fun `друг ответил — карточка осталась на месте`() {
        var state by mutableStateOf(SentState.SENDING)
        var surface = 0
        screen.show {
            KcalTheme {
                surface = KcalTheme.colors.surface.toArgb()
                // Верх окна занят его заголовком.
                Column(Modifier.fillMaxSize().background(Color.Red).padding(top = 120.dp)) { SentBubble(card(state), onAgain = {}, onHide = {}) }
            }
        }
        screen.frames(FRAMES)
        val before = bounds(surface)

        for (next in SentState.entries.filter { it.mark != null }) {
            state = next
            screen.frames(FRAMES)
            assertEquals(before, bounds(surface), next.name)
        }
    }

    /** Края карточки: слева, сверху, справа и снизу. */
    private fun bounds(surface: Int): List<Int> {
        val picture = screen.picture()
        val points = (0 until picture.height).flatMap { y -> (0 until picture.width).filter { picture.getPixel(it, y) == surface }.map { it to y } }
        return listOf(points.minOf { it.first }, points.minOf { it.second }, points.maxOf { it.first }, points.maxOf { it.second })
    }

    private fun card(state: SentState) = FeedItem.Sent(id = 1, text = "Кола, 100 г → Аня", state = state, time = "16:52", minute = 0)

    private companion object {
        const val FRAMES = 20
    }
}
