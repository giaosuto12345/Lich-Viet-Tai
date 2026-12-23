package vn.lichviet.offline

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

class LichVietWidget4x3 : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdater.updateWidget4x3(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            WidgetUpdater.ACTION_MONTH_PREV -> WidgetUpdater.adjustMonthWidgetOffset(context, -1)
            WidgetUpdater.ACTION_MONTH_NEXT -> WidgetUpdater.adjustMonthWidgetOffset(context, 1)
            WidgetUpdater.ACTION_MONTH_TODAY -> WidgetUpdater.adjustMonthWidgetOffset(context, null)
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        ReminderScheduler.scheduleAll(context)
    }
}
