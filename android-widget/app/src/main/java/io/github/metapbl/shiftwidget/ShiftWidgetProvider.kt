package io.github.metapbl.shiftwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

class ShiftWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            try {
                appWidgetManager.updateAppWidget(id, WidgetUpdater.build(context))
            } catch (e: Exception) {
                // 한 장이 실패해도 나머지 위젯은 갱신한다.
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_PROVIDER_CHANGED -> WidgetUpdater.updateAll(context)
            else -> Unit
        }
    }

    companion object {
        const val ACTION_REFRESH = "io.github.metapbl.shiftwidget.ACTION_REFRESH"
    }
}
