package n7.kcalai.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import n7.kcalai.KcalApp
import n7.kcalai.model.Mascot

/** Виджет на рабочем столе. Здесь только события системы: что написано и когда менять — [WidgetHost] и общий код. */
class DiaryWidget : AppWidgetProvider() {

    /** Поставили, телефон перезагрузился или приложение обновилось. */
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    /** До Android 12 раскладку под новый размер выбираем сами. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh(context)

    override fun onReceive(context: Context, intent: Intent) {
        val mascot = Mascot.entries.firstOrNull { intent.action == SPEAK + it.name } ?: return super.onReceive(context, intent)
        launch(context) { speak(mascot) }
    }

    companion object {
        /** Куда ведёт тап: [n7.kcalai.feature.diary.Entrance] строкой. */
        const val EXTRA_ENTRANCE = "entrance"

        private const val SPEAK = "n7.kcalai.widget.speak."

        /** Тап по персонажу. Изменяемый: рабочий стол дописывает в него, где был палец. */
        fun speak(context: Context, mascot: Mascot): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, DiaryWidget::class.java).setAction(SPEAK + mascot.name),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
        )
    }
}

/** Граница приёма, полночь, перевод часов и смена пояса. */
class WidgetClock : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = refresh(context)
}

/** Своя область: приёмник живёт миг, а чтение дневника — дольше. */
private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun BroadcastReceiver.refresh(context: Context) = launch(context) { refresh() }

private fun BroadcastReceiver.launch(context: Context, work: suspend WidgetHost.() -> Unit) {
    val widget = (context.applicationContext as KcalApp).container.widget
    val pending = goAsync()
    scope.launch {
        try {
            widget.work()
        } finally {
            pending.finish()
        }
    }
}
