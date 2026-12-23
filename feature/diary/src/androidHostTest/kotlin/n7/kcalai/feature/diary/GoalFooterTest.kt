package n7.kcalai.feature.diary

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import n7.kcalai.ui.KcalTheme
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Откуда цифры цели и что приложение знает о человеке: магазины требуют, чтобы это открывалось из приложения. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class GoalFooterTest {

    private val screen = TestScreen()
    private val opened = mutableListOf<String>()
    private val handler = object : UriHandler {
        override fun openUri(uri: String) {
            opened += uri
        }
    }

    @Test
    fun `под целью — источники каждой цифры и политика`() {
        screen.show { CompositionLocalProvider(LocalUriHandler provides handler) { KcalTheme { GoalFooter() } } }
        screen.frames(3)

        (GOAL_SOURCES.map { it.title } + "Политика конфиденциальности").forEach(screen::tap)

        assertEquals(GOAL_SOURCES.map { it.url } + PRIVACY_POLICY_URL, opened)
    }
}
