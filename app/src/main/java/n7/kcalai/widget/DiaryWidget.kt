package n7.kcalai.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import n7.kcalai.KcalApp

/** Виджет на рабочем столе. Здесь только события системы: что написано и когда менять — [WidgetHost] и общий код. */
class DiaryWidget : AppWidgetProvider() {

    /** Поставили, телефон перезагрузился или приложение обновилось. */
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    /** До Android 12 раскладку под новый размер выбираем сами. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh(context)

    companion object {
        /** Куда ведёт тап: [n7.kcalai.feature.diary.Entrance] строкой. */
        const val EXTRA_ENTRANCE = "entrance"
    }
}

/** Граница приёма, полночь, перевод часов и смена пояса. */
class WidgetClock : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = refresh(context)
}

/** Своя область: приёмник живёт миг, а чтение дневника — дольше. */
private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun BroadcastReceiver.refresh(context: Context) {
    val widget = (context.applicationContext as KcalApp).container.widget
    val pending = goAsync()
    scope.launch {
        try {
            widget.refresh()
        } finally {
            pending.finish()
        }
    }
}
