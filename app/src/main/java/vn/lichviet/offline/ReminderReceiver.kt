package vn.lichviet.offline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderScheduler.ACTION_MIDNIGHT_REFRESH -> {
                WidgetUpdater.updateAllWidgets(context)
                ReminderScheduler.scheduleAll(context)
            }
            ReminderScheduler.ACTION_DAILY_REMINDER -> {
                ReminderScheduler.postDailyReminderNotification(context)
                WidgetUpdater.updateAllWidgets(context)
                ReminderScheduler.scheduleAll(context)
            }
        }
    }
}
