package n7.kcalai.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import n7.kcalai.database.KcalDatabase
import n7.kcalai.feature.diary.DayWidget
import n7.kcalai.feature.diary.HomeWidget
import n7.kcalai.feature.diary.WidgetState
import n7.kcalai.model.Mascot

/** Виджет со стороны Android: поставить, перерисовать и разбудить, когда содержимое сменится само. */
class WidgetHost(
    private val context: Context,
    private val content: DayWidget,
    private val database: KcalDatabase,
) : HomeWidget {

    /** `null` — телефон без виджетов вовсе. */
    private val manager: AppWidgetManager? = AppWidgetManager.getInstance(context)
    private val provider = ComponentName(context, DiaryWidget::class.java)
    private val painter = WidgetPainter(context)

    /** По одному: иначе старое состояние могло бы лечь поверх нового. */
    private val drawing = Mutex()

    /** Что сейчас на виджете; `null` — процесс новый и ещё не рисовал. */
    private var shown: WidgetState? = null

    override val available: Boolean get() = manager?.isRequestPinAppWidgetSupported == true

    override val trio: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && TrioScene.supported

    override fun placed(): Boolean = ids().isNotEmpty()

    override fun pin() {
        manager?.requestPinAppWidget(provider, null, null)
    }

    private fun ids(): IntArray = manager?.getAppWidgetIds(provider) ?: IntArray(0)

    /** Перерисовать виджеты. Нет ни одного — дневник не читается и будильник не ставится. */
    suspend fun refresh() = drawing.withLock {
        val ids = ids()
        if (manager == null || ids.isEmpty()) return@withLock
        val state = try {
            content.state()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // База не открылась: без числа, но входы в дневник живы. Старое число было бы неправдой.
            Log.w("Widget", "дневник не прочитан", e)
            WidgetState()
        }
        shown = state
        ids.forEach { id -> manager.updateAppWidget(id, painter.paint(state, manager.getAppWidgetOptions(id))) }
        wakeAtNextChange()
    }

    /** Тронули персонажа: слово за ним. */
    suspend fun speak(mascot: Mascot) = drawing.withLock {
        val state = shown ?: content.state().also { shown = it }
        manager?.partiallyUpdateAppWidget(ids(), painter.speaking(state.trio.first { it.mascot == mascot }))
    }

    /** Слушать дневник и цель, пока жив процесс. Несколько записей подряд — одна перерисовка. */
    @OptIn(FlowPreview::class)
    suspend fun follow() {
        database.invalidationTracker.createFlow("diary_entry", "daily_goal").debounce(SETTLE).collect { refresh() }
    }

    /** Спящий телефон не будим: на экран всё равно никто не смотрит. */
    private fun wakeAtNextChange() {
        val wake = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, WidgetClock::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        context.getSystemService(AlarmManager::class.java)
            ?.setWindow(AlarmManager.RTC, content.nextChange().toEpochMilliseconds(), WINDOW.inWholeMilliseconds, wake)
    }

    private companion object {
        val SETTLE = 150.milliseconds

        /** Короче система всё равно растянет до десяти минут. */
        val WINDOW = 10.minutes
    }
}
