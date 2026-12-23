package n7.kcalai.feature.diary

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import java.time.Duration
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer

/**
 * Окно, в котором экран раскладывается по-настоящему, а время идёт по кадру: так видно, что делает
 * переход на полпути, а не только чем он кончился.
 */
class TestScreen {

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

    init {
        // Часы идут только отсюда: иначе анимация доигрывает за один оборот очереди.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(FRAME)
    }

    fun show(content: @Composable () -> Unit) {
        activity.setContentView(ComposeView(activity).apply { setContent(content) })
    }

    fun frames(count: Int) = repeat(count) {
        // Состояние поменял тест, а не композиция: сообщить о нём некому, кроме нас.
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(FRAME)
        // Compose раскладывает изменившееся при отрисовке, а сам Robolectric окно не рисует.
        val window = activity.window.decorView
        window.draw(Canvas(Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888)))
    }

    /** Тап по надписи — тем же действием, которым её нажимает экранный диктор. */
    fun tap(text: String) {
        val nodes = root(activity.window.decorView).semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)
        val node = nodes.first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
        checkNotNull(node.config.getOrNull(SemanticsActions.OnClick)?.action) { "«$text» не нажимается" }()
    }

    private fun root(view: View): ViewRootForTest = checkNotNull(rootOrNull(view)) { "Compose на экране нет" }

    private fun rootOrNull(view: View): ViewRootForTest? = when (view) {
        is ViewRootForTest -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { rootOrNull(view.getChildAt(it)) }
        else -> null
    }

    /** Что сейчас на экране. */
    fun picture(): Bitmap {
        val window = activity.window.decorView
        return Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888).also { window.draw(Canvas(it)) }
    }

    private companion object {
        val FRAME: Duration = Duration.ofMillis(16)
    }
}
