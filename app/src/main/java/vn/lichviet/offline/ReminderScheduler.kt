package vn.lichviet.offline

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.content.pm.PackageManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

object ReminderScheduler {

    const val PREFS_NAME = "lich_viet_native_prefs"
    const val KEY_SYNC_JSON = "sync_payload_json"

    const val CHANNEL_REMINDER = "lich_viet_reminders"
    const val CHANNEL_LIVE = "lich_viet_live_day"

    const val ACTION_MIDNIGHT_REFRESH = "vn.lichviet.offline.ACTION_MIDNIGHT_REFRESH"
    const val ACTION_DAILY_REMINDER = "vn.lichviet.offline.ACTION_DAILY_REMINDER"

    private const val REQ_MIDNIGHT = 1001
    private const val REQ_DAILY = 1002
    private const val NOTIF_ID_DAILY = 2001
    private const val NOTIF_ID_LIVE = 2002

    fun saveSyncPayload(context: Context, jsonStr: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SYNC_JSON, jsonStr)
            .apply()
    }

    fun loadSyncPayload(context: Context): JSONObject {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SYNC_JSON, null)
        return try {
            if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
    }

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDER,
            context.getString(R.string.notif_channel_reminder_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_reminder_desc)
            enableVibration(true)
        }

        val liveChannel = NotificationChannel(
            CHANNEL_LIVE,
            context.getString(R.string.notif_channel_live_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_live_desc)
            setShowBadge(false)
        }

        nm.createNotificationChannel(reminderChannel)
        nm.createNotificationChannel(liveChannel)
    }

    fun scheduleAll(context: Context) {
        ensureChannels(context)
        scheduleMidnightWidgetRefresh(context)
        scheduleDailyReminderAlarm(context)
    }

    private fun scheduleMidnightWidgetRefresh(context: Context) {
        val cal = LunarCalculator.vnCalendarNow().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 1)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val pi = buildPendingIntent(context, ACTION_MIDNIGHT_REFRESH, REQ_MIDNIGHT)
        scheduleExactOrInexact(context, cal.timeInMillis, pi)
    }

    private fun scheduleDailyReminderAlarm(context: Context) {
        val cfg = loadSyncPayload(context)
        val reminderCfg = cfg.optJSONObject("reminders")
        val enabled = reminderCfg?.optBoolean("enabled", true) ?: true

        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = buildPendingIntent(context, ACTION_DAILY_REMINDER, REQ_DAILY)
        if (!enabled) {
            am.cancel(pi)
            return
        }

        val hour = (reminderCfg?.optInt("hour", 7) ?: 7).coerceIn(0, 23)
        val minute = (reminderCfg?.optInt("minute", 0) ?: 0).coerceIn(0, 59)

        val now = LunarCalculator.vnCalendarNow()
        val target = LunarCalculator.vnCalendarNow().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis + 15_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        scheduleExactOrInexact(context, target.timeInMillis, pi)
    }

    private fun scheduleExactOrInexact(context: Context, triggerAtMillis: Long, pi: PendingIntent) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (am.canScheduleExactAlarms()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                }
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    private fun buildPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun collectTodayAndUpcomingAlerts(context: Context): List<String> {
        val cfg = loadSyncPayload(context)
        val rem = cfg.optJSONObject("reminders")
        val notifyMung1Ram = rem?.optBoolean("mung1Ram", true) ?: true
        val notifyMajorHolidays = rem?.optBoolean("majorHolidays", true) ?: true
        val leadDays = (rem?.optInt("leadDays", 1) ?: 1).coerceIn(0, 7)

        val alerts = mutableListOf<String>()
        val baseCal = LunarCalculator.vnCalendarNow()

        for (offset in 0..leadDays) {
            val c = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            val d = c.get(Calendar.DAY_OF_MONTH)
            val m = c.get(Calendar.MONTH) + 1
            val y = c.get(Calendar.YEAR)
            val lunar = LunarCalculator.solarToLunar(d, m, y)
            val prefix = when (offset) {
                0 -> "Hôm nay"
                1 -> "Ngày mai"
                else -> "Còn $offset ngày"
            }

            if (notifyMung1Ram && !lunar.leap) {
                if (lunar.day == 1) {
                    alerts.add("$prefix: Mùng 1 tháng ${lunar.month} Âm lịch")
                } else if (lunar.day == 15) {
                    alerts.add("$prefix: Rằm tháng ${lunar.month} Âm lịch")
                }
            }

            if (notifyMajorHolidays && !lunar.leap) {
                when (lunar.month to lunar.day) {
                    1 to 1 -> alerts.add("$prefix: Mùng 1 Tết Nguyên Đán")
                    3 to 10 -> alerts.add("$prefix: Giỗ Tổ Hùng Vương (10/3 ÂL)")
                    7 to 15 -> alerts.add("$prefix: Lễ Vu Lan (Rằm tháng 7)")
                    8 to 15 -> alerts.add("$prefix: Tết Trung Thu (15/8 ÂL)")
                    12 to 23 -> alerts.add("$prefix: Cúng Ông Công Ông Táo (23/12 ÂL)")
                }
            }

            val events = cfg.optJSONArray("events") ?: JSONArray()
            for (i in 0 until events.length()) {
                val ev = events.optJSONObject(i) ?: continue
                val title = ev.optString("title", "").trim()
                if (title.isEmpty()) continue
                val isLunar = ev.optBoolean("isLunar", true)
                val evDay = ev.optInt("day", 1)
                val evMonth = ev.optInt("month", 1)
                val repeat = ev.optBoolean("repeat", true)
                val includeLeap = ev.optBoolean("includeLeap", false)

                val matched = if (isLunar) {
                    val leapOk = !lunar.leap || includeLeap
                    if (!leapOk || lunar.month != evMonth) {
                        false
                    } else if (lunar.day == evDay) {
                        true
                    } else if (evDay == 30 && lunar.day == 29) {
                        val tomorrow = (c.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
                        val nextLunar = LunarCalculator.solarToLunar(
                            tomorrow.get(Calendar.DAY_OF_MONTH),
                            tomorrow.get(Calendar.MONTH) + 1,
                            tomorrow.get(Calendar.YEAR)
                        )
                        nextLunar.day == 1
                    } else {
                        false
                    }
                } else {
                    val evYear = ev.optInt("year", y)
                    d == evDay && m == evMonth && (repeat || y == evYear)
                }

                if (matched) {
                    val tag = if (isLunar) " ($evDay/$evMonth ÂL)" else " ($evDay/$evMonth)"
                    alerts.add("$prefix: $title$tag")
                }
            }
        }
        return alerts.distinct()
    }

    fun getNextEventSummaryForWidget(context: Context, todayInfo: DayInfo): String {
        val cfg = loadSyncPayload(context)
        val events = cfg.optJSONArray("events") ?: JSONArray()
        val baseCal = LunarCalculator.vnCalendarNow()

        for (offset in 0..30) {
            val c = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            val d = c.get(Calendar.DAY_OF_MONTH)
            val m = c.get(Calendar.MONTH) + 1
            val y = c.get(Calendar.YEAR)
            val lunar = LunarCalculator.solarToLunar(d, m, y)
            for (i in 0 until events.length()) {
                val ev = events.optJSONObject(i) ?: continue
                val title = ev.optString("title", "").trim()
                if (title.isEmpty()) continue
                val isLunar = ev.optBoolean("isLunar", true)
                val evDay = ev.optInt("day", 1)
                val evMonth = ev.optInt("month", 1)
                val repeat = ev.optBoolean("repeat", true)
                val includeLeap = ev.optBoolean("includeLeap", false)
                val hit = if (isLunar) {
                    (!lunar.leap || includeLeap) && lunar.month == evMonth &&
                        (lunar.day == evDay || (evDay == 30 && lunar.day == 29))
                } else {
                    d == evDay && m == evMonth && (repeat || y == ev.optInt("year", y))
                }
                if (hit) {
                    val whenLabel = when (offset) {
                        0 -> "Hôm nay"
                        1 -> "Ngày mai"
                        else -> "Còn $offset ngày"
                    }
                    return "$whenLabel: $title"
                }
            }
        }

        if (!todayInfo.majorHoliday.isNullOrBlank()) {
            return "Hôm nay: ${todayInfo.majorHoliday}"
        }
        return if (todayInfo.daysToTet == 0) {
            "Chúc Mừng Năm Mới · Tết Nguyên Đán!"
        } else {
            "Còn ${todayInfo.daysToTet} ngày tới Tết Nguyên Đán"
        }
    }

    fun postDailyReminderNotification(context: Context) {
        ensureChannels(context)
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val alerts = collectTodayAndUpcomingAlerts(context)
        val cfg = loadSyncPayload(context)
        val liveEnabled = cfg.optJSONObject("reminders")?.optBoolean("liveUpdates", true) ?: true

        if (alerts.isNotEmpty()) {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPi = PendingIntent.getActivity(
                context,
                3001,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = if (alerts.size == 1) "Nhắc Lịch Việt" else "Lịch Việt: ${alerts.size} nhắc nhở hôm nay"
            val summary = alerts.first()
            val inboxStyle = NotificationCompat.InboxStyle().setBigContentTitle(title)
            alerts.take(5).forEach { inboxStyle.addLine(it) }

            val notif = NotificationCompat.Builder(context, CHANNEL_REMINDER)
                .setSmallIcon(R.drawable.ic_notif_calendar)
                .setContentTitle(title)
                .setContentText(summary)
                .setStyle(inboxStyle)
                .setContentIntent(contentPi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()

            try {
                nm.notify(NOTIF_ID_DAILY, notif)
            } catch (_: SecurityException) {
            }
        }

        if (liveEnabled) {
            val todayAlerts = alerts.filter { it.startsWith("Hôm nay:") }
            if (todayAlerts.isNotEmpty()) {
                val now = LunarCalculator.vnCalendarNow()
                val info = LunarCalculator.getDayInfo(
                    now.get(Calendar.DAY_OF_MONTH),
                    now.get(Calendar.MONTH) + 1,
                    now.get(Calendar.YEAR)
                )
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val contentPi = PendingIntent.getActivity(
                    context,
                    3002,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val liveNotif = NotificationCompat.Builder(context, CHANNEL_LIVE)
                    .setSmallIcon(R.drawable.ic_notif_calendar)
                    .setContentTitle("${info.lunar.day}/${info.lunar.month} ÂL · ${info.dayCanChi}")
                    .setContentText(todayAlerts.joinToString(" · "))
                    .setContentIntent(contentPi)
                    .setOngoing(false)
                    .setOnlyAlertOnce(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .build()
                try {
                    nm.notify(NOTIF_ID_LIVE, liveNotif)
                } catch (_: SecurityException) {
                }
            } else {
                nm.cancel(NOTIF_ID_LIVE)
            }
        } else {
            nm.cancel(NOTIF_ID_LIVE)
        }
    }
}
