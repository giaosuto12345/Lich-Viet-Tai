package vn.lichviet.offline

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import org.json.JSONArray
import java.util.Calendar

object WidgetUpdater {

    const val ACTION_MONTH_PREV = "vn.lichviet.offline.WIDGET_MONTH_PREV"
    const val ACTION_MONTH_NEXT = "vn.lichviet.offline.WIDGET_MONTH_NEXT"
    const val ACTION_MONTH_TODAY = "vn.lichviet.offline.WIDGET_MONTH_TODAY"

    private const val PREF_WIDGET_STATE = "lich_viet_widget_month_state"
    private const val KEY_OFFSET_MONTHS = "month_offset"

    private data class WidgetPalette(
        val bgRes: Int,
        val pillRes: Int,
        val primaryText: Int,
        val secondaryText: Int,
        val accentText: Int,
        val medBg1: String,
        val medBg2: String,
        val medFg1: String,
        val medFg2: String,
        val isLight: Boolean
    )

    private val ZODIAC_BG_RES = intArrayOf(
        R.drawable.widget_bg_z0, R.drawable.widget_bg_z1, R.drawable.widget_bg_z2, R.drawable.widget_bg_z3,
        R.drawable.widget_bg_z4, R.drawable.widget_bg_z5, R.drawable.widget_bg_z6, R.drawable.widget_bg_z7,
        R.drawable.widget_bg_z8, R.drawable.widget_bg_z9, R.drawable.widget_bg_z10, R.drawable.widget_bg_z11
    )
    private val ZODIAC_ACCENTS = arrayOf(
        "#8EC5FF", "#E5B97E", "#7BE4B8", "#7BE5DD", "#FAD57D", "#F4A498",
        "#F9B28B", "#F2D492", "#D0DCF0", "#F3DEA4", "#E6B28F", "#A9BCFF"
    )
    private val ZODIAC_MED_BG1 = arrayOf(
        "#152A4A", "#35261A", "#153628", "#12383A", "#3B2E16", "#401E22",
        "#42241A", "#382F21", "#252E3E", "#382F1F", "#33241E", "#1C2342"
    )
    private val ZODIAC_MED_BG2 = arrayOf(
        "#0C182B", "#1F160F", "#0D2118", "#0B2224", "#21190C", "#241114",
        "#26140E", "#211B13", "#151B26", "#211C12", "#1D1411", "#101429"
    )
    private val ZODIAC_MED_FG1 = arrayOf(
        "#D4EAFF", "#FAE0B8", "#C4FAE2", "#C4FAF6", "#FFF0BE", "#FFD9D2",
        "#FFE0CC", "#FCECC4", "#EEF4FF", "#FDF2CC", "#F9DFCA", "#DCE4FF"
    )

    private val MC_IDS = intArrayOf(R.id.mc0, R.id.mc1, R.id.mc2, R.id.mc3, R.id.mc4, R.id.mc5, R.id.mc6, R.id.mc7, R.id.mc8, R.id.mc9, R.id.mc10, R.id.mc11, R.id.mc12, R.id.mc13, R.id.mc14, R.id.mc15, R.id.mc16, R.id.mc17, R.id.mc18, R.id.mc19, R.id.mc20, R.id.mc21, R.id.mc22, R.id.mc23, R.id.mc24, R.id.mc25, R.id.mc26, R.id.mc27, R.id.mc28, R.id.mc29, R.id.mc30, R.id.mc31, R.id.mc32, R.id.mc33, R.id.mc34, R.id.mc35, R.id.mc36, R.id.mc37, R.id.mc38, R.id.mc39, R.id.mc40, R.id.mc41)
    private val MS_IDS = intArrayOf(R.id.ms0, R.id.ms1, R.id.ms2, R.id.ms3, R.id.ms4, R.id.ms5, R.id.ms6, R.id.ms7, R.id.ms8, R.id.ms9, R.id.ms10, R.id.ms11, R.id.ms12, R.id.ms13, R.id.ms14, R.id.ms15, R.id.ms16, R.id.ms17, R.id.ms18, R.id.ms19, R.id.ms20, R.id.ms21, R.id.ms22, R.id.ms23, R.id.ms24, R.id.ms25, R.id.ms26, R.id.ms27, R.id.ms28, R.id.ms29, R.id.ms30, R.id.ms31, R.id.ms32, R.id.ms33, R.id.ms34, R.id.ms35, R.id.ms36, R.id.ms37, R.id.ms38, R.id.ms39, R.id.ms40, R.id.ms41)
    private val ML_IDS = intArrayOf(R.id.ml0, R.id.ml1, R.id.ml2, R.id.ml3, R.id.ml4, R.id.ml5, R.id.ml6, R.id.ml7, R.id.ml8, R.id.ml9, R.id.ml10, R.id.ml11, R.id.ml12, R.id.ml13, R.id.ml14, R.id.ml15, R.id.ml16, R.id.ml17, R.id.ml18, R.id.ml19, R.id.ml20, R.id.ml21, R.id.ml22, R.id.ml23, R.id.ml24, R.id.ml25, R.id.ml26, R.id.ml27, R.id.ml28, R.id.ml29, R.id.ml30, R.id.ml31, R.id.ml32, R.id.ml33, R.id.ml34, R.id.ml35, R.id.ml36, R.id.ml37, R.id.ml38, R.id.ml39, R.id.ml40, R.id.ml41)
    private val DOW_IDS = intArrayOf(R.id.wmDow0, R.id.wmDow1, R.id.wmDow2, R.id.wmDow3, R.id.wmDow4, R.id.wmDow5, R.id.wmDow6)

    private fun resolvePalette(context: Context, info: DayInfo, preferGlassIfDefault: Boolean = false): WidgetPalette {
        val cfg = ReminderScheduler.loadSyncPayload(context)
        val rawStyle = cfg.optString("widgetStyle", if (preferGlassIfDefault) "glass" else "zodiac")
        val isDark = cfg.optBoolean("isDark", true)

        if (rawStyle == "glass") {
            val zIdx = info.dayChiIndex.coerceIn(0, 11)
            return WidgetPalette(
                R.drawable.widget_bg_glass,
                R.drawable.widget_pill_bg,
                Color.parseColor("#FFFFFF"),
                Color.parseColor("#DFE6F2"),
                Color.parseColor(ZODIAC_ACCENTS[zIdx]),
                ZODIAC_MED_BG1[zIdx], ZODIAC_MED_BG2[zIdx],
                ZODIAC_MED_FG1[zIdx], ZODIAC_ACCENTS[zIdx],
                false
            )
        }

        if (rawStyle == "minimal") {
            return if (isDark) {
                WidgetPalette(
                    R.drawable.widget_bg_minimal_dark,
                    R.drawable.widget_pill_bg,
                    Color.parseColor("#FFFFFF"),
                    Color.parseColor("#C2CBD9"),
                    Color.parseColor("#E8ECF4"),
                    "#232833", "#14171E", "#F4F7FC", "#A6B0C2",
                    false
                )
            } else {
                WidgetPalette(
                    R.drawable.widget_bg_minimal_light,
                    R.drawable.widget_pill_light_bg,
                    Color.parseColor("#181A1F"),
                    Color.parseColor("#525866"),
                    Color.parseColor("#9F5A2B"),
                    "#262B36", "#15181F", "#F5F7FC", "#B8C0D0",
                    true
                )
            }
        }

        if (rawStyle == "element") {
            return when (info.elementKey) {
                "kim" -> WidgetPalette(R.drawable.widget_bg_kim, R.drawable.widget_pill_bg, Color.WHITE, Color.parseColor("#D5DCE8"), Color.parseColor("#E6C97A"), "#252C38", "#141821", "#FAF0CB", "#CFA954", false)
                "moc" -> WidgetPalette(R.drawable.widget_bg_moc, R.drawable.widget_pill_bg, Color.WHITE, Color.parseColor("#CDE5DA"), Color.parseColor("#7CE0B7"), "#163328", "#0C1E17", "#C9F7E2", "#42C291", false)
                "thuy" -> WidgetPalette(R.drawable.widget_bg_thuy, R.drawable.widget_pill_bg, Color.WHITE, Color.parseColor("#CBE0F6"), Color.parseColor("#8AC2FF"), "#142A47", "#0C192C", "#D4EBFF", "#5CA2F5", false)
                "hoa" -> WidgetPalette(R.drawable.widget_bg_hoa, R.drawable.widget_pill_bg, Color.WHITE, Color.parseColor("#EED5CC"), Color.parseColor("#F5A684"), "#3A201B", "#22120F", "#FFE0CC", "#E2815D", false)
                else -> WidgetPalette(R.drawable.widget_bg_tho, R.drawable.widget_pill_bg, Color.WHITE, Color.parseColor("#E9DEC9"), Color.parseColor("#F5CB7C"), "#33271B", "#1D160F", "#FCE8BD", "#D89A45", false)
            }
        }

        val zIdx = info.dayChiIndex.coerceIn(0, 11)
        return WidgetPalette(
            ZODIAC_BG_RES[zIdx],
            R.drawable.widget_pill_bg,
            Color.WHITE,
            Color.parseColor("#DCE3F0"),
            Color.parseColor(ZODIAC_ACCENTS[zIdx]),
            ZODIAC_MED_BG1[zIdx], ZODIAC_MED_BG2[zIdx],
            ZODIAC_MED_FG1[zIdx], ZODIAC_ACCENTS[zIdx],
            false
        )
    }

    private fun openAppPendingIntent(context: Context, reqCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context, reqCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun monthActionIntent(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, LichVietWidget4x3::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context, reqCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getTodayInfo(): DayInfo {
        val now = LunarCalculator.vnCalendarNow()
        return LunarCalculator.getDayInfo(
            now.get(Calendar.DAY_OF_MONTH),
            now.get(Calendar.MONTH) + 1,
            now.get(Calendar.YEAR)
        )
    }

    fun adjustMonthWidgetOffset(context: Context, delta: Int?) {
        val prefs = context.getSharedPreferences(PREF_WIDGET_STATE, Context.MODE_PRIVATE)
        val next = if (delta == null) 0 else (prefs.getInt(KEY_OFFSET_MONTHS, 0) + delta).coerceIn(-60, 60)
        prefs.edit().putInt(KEY_OFFSET_MONTHS, next).apply()
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, LichVietWidget4x3::class.java))
        updateWidget4x3(context, manager, ids)
    }

    fun updateWidget4x1(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        if (widgetIds.isEmpty()) return
        val info = getTodayInfo()
        val pal = resolvePalette(context, info, preferGlassIfDefault = true)
        val solarStr = info.solarDay.toString().padStart(2, '0')
        val leapTag = if (info.lunar.leap) " (N)" else ""
        val summary = ReminderScheduler.getNextEventSummaryForWidget(context, info)

        for (id in widgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_4x1).apply {
                setInt(R.id.widget4x1Root, "setBackgroundResource", pal.bgRes)
                setTextViewText(R.id.w1SolarDay, solarStr)
                setTextColor(R.id.w1SolarDay, pal.accentText)
                setTextViewText(R.id.w1TopLine, "${info.weekdayName} · Th${info.solarMonth}/${info.solarYear} · ${info.lunar.day}/${info.lunar.month}$leapTag ÂL")
                setTextColor(R.id.w1TopLine, pal.primaryText)
                setTextViewText(R.id.w1SubLine, "${info.dayCanChi} · $summary")
                setTextColor(R.id.w1SubLine, pal.secondaryText)
                setTextViewText(R.id.w1Badge, if (info.isHoangDao) "Hoàng Đạo" else "Hắc Đạo")
                setTextColor(R.id.w1Badge, pal.accentText)
                setInt(R.id.w1Badge, "setBackgroundResource", pal.pillRes)
                setOnClickPendingIntent(R.id.widget4x1Root, openAppPendingIntent(context, 4010 + id))
            }
            manager.updateAppWidget(id, views)
        }
    }

    fun updateWidget2x1(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        if (widgetIds.isEmpty()) return
        val info = getTodayInfo()
        val pal = resolvePalette(context, info)
        val solarStr = info.solarDay.toString().padStart(2, '0')
        val leapTag = if (info.lunar.leap) " (N)" else ""

        for (id in widgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_2x1).apply {
                setInt(R.id.widget2x1Root, "setBackgroundResource", pal.bgRes)
                setTextViewText(R.id.w2SolarDay, solarStr)
                setTextColor(R.id.w2SolarDay, pal.accentText)
                setTextViewText(R.id.w2SolarMeta, "${info.weekdayName} · Th${info.solarMonth}/${info.solarYear}")
                setTextColor(R.id.w2SolarMeta, pal.primaryText)
                setTextViewText(R.id.w2LunarLine, "${info.lunar.day}/${info.lunar.month}$leapTag ÂL · ${info.dayCanChi}")
                setTextColor(R.id.w2LunarLine, pal.secondaryText)
                setOnClickPendingIntent(R.id.widget2x1Root, openAppPendingIntent(context, 4100 + id))
            }
            manager.updateAppWidget(id, views)
        }
    }

    fun updateWidget2x2(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        if (widgetIds.isEmpty()) return
        val info = getTodayInfo()
        val pal = resolvePalette(context, info)
        val cfg = ReminderScheduler.loadSyncPayload(context)
        val maoStyle = cfg.optString("maoStyle", "cat")
        val solarStr = info.solarDay.toString().padStart(2, '0')
        val leapTag = if (info.lunar.leap) " (N)" else ""
        val badge = LunarCalculator.getAnimalLabel(info.dayChiIndex, maoStyle)
        val bmp = ZodiacBitmapRenderer.renderMedallion(
            info.dayChiIndex, maoStyle,
            pal.medBg1, pal.medBg2, pal.medFg1, pal.medFg2, 192
        )

        for (id in widgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_2x2).apply {
                setInt(R.id.widget2x2Root, "setBackgroundResource", pal.bgRes)
                setTextViewText(R.id.w22Month, "Th${info.solarMonth}/${info.solarYear}")
                setTextColor(R.id.w22Month, pal.secondaryText)
                setTextViewText(R.id.w22ChiBadge, badge)
                setTextColor(R.id.w22ChiBadge, pal.accentText)
                setInt(R.id.w22ChiBadge, "setBackgroundResource", pal.pillRes)
                setTextViewText(R.id.w22SolarDay, solarStr)
                setTextColor(R.id.w22SolarDay, pal.accentText)
                setTextViewText(R.id.w22Weekday, info.weekdayName)
                setTextColor(R.id.w22Weekday, pal.primaryText)
                setTextViewText(R.id.w22LunarLine, "${info.lunar.day}/${info.lunar.month}$leapTag ÂL · ${info.dayCanChi}")
                setTextColor(R.id.w22LunarLine, pal.secondaryText)
                setImageViewBitmap(R.id.w22ZodiacImg, bmp)
                setOnClickPendingIntent(R.id.widget2x2Root, openAppPendingIntent(context, 4220 + id))
            }
            manager.updateAppWidget(id, views)
        }
    }

    fun updateWidget4x2(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        if (widgetIds.isEmpty()) return
        val info = getTodayInfo()
        val pal = resolvePalette(context, info)
        val cfg = ReminderScheduler.loadSyncPayload(context)
        val maoStyle = cfg.optString("maoStyle", "cat")
        val solarStr = info.solarDay.toString().padStart(2, '0')
        val leapTag = if (info.lunar.leap) " nhuận" else ""
        val hdTag = if (info.isHoangDao) "Hoàng Đạo" else "Hắc Đạo"
        val eventSummary = ReminderScheduler.getNextEventSummaryForWidget(context, info)
        val bmp = ZodiacBitmapRenderer.renderMedallion(
            info.dayChiIndex, maoStyle,
            pal.medBg1, pal.medBg2, pal.medFg1, pal.medFg2, 168
        )

        for (id in widgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_4x2).apply {
                setInt(R.id.widget4x2Root, "setBackgroundResource", pal.bgRes)
                setTextViewText(R.id.w4SolarDay, solarStr)
                setTextColor(R.id.w4SolarDay, pal.accentText)
                setTextViewText(R.id.w4Weekday, "${info.weekdayName} · Th${info.solarMonth}")
                setTextColor(R.id.w4Weekday, pal.secondaryText)
                setTextViewText(R.id.w4LunarDate, "${info.lunar.day}/${info.lunar.month}$leapTag ÂL · $hdTag")
                setTextColor(R.id.w4LunarDate, pal.primaryText)
                setTextViewText(R.id.w4CanChi, "Ngày ${info.dayCanChi} · Năm ${info.yearCanChi}")
                setTextColor(R.id.w4CanChi, pal.secondaryText)
                setTextViewText(R.id.w4Element, "${info.elementName} · ${info.napAm}")
                setTextColor(R.id.w4Element, pal.secondaryText)
                setImageViewBitmap(R.id.w4ZodiacImg, bmp)
                setInt(R.id.w4BottomPill, "setBackgroundResource", pal.pillRes)
                setTextViewText(R.id.w4GoodHours, "Giờ tốt: ${info.goodHoursShort}")
                setTextColor(R.id.w4GoodHours, pal.primaryText)
                setTextViewText(R.id.w4EventLine, eventSummary)
                setTextColor(R.id.w4EventLine, pal.accentText)
                setOnClickPendingIntent(R.id.widget4x2Root, openAppPendingIntent(context, 4200 + id))
            }
            manager.updateAppWidget(id, views)
        }
    }

    fun updateWidget4x3(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        if (widgetIds.isEmpty()) return
        val todayInfo = getTodayInfo()
        val pal = resolvePalette(context, todayInfo)
        val cfg = ReminderScheduler.loadSyncPayload(context)
        val events = cfg.optJSONArray("events") ?: JSONArray()

        val offset = context.getSharedPreferences(PREF_WIDGET_STATE, Context.MODE_PRIVATE)
            .getInt(KEY_OFFSET_MONTHS, 0)
        val cal = LunarCalculator.vnCalendarNow().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, offset)
        }
        val viewMonth = cal.get(Calendar.MONTH) + 1
        val viewYear = cal.get(Calendar.YEAR)

        val firstJd = LunarCalculator.jdFromDate(1, viewMonth, viewYear)
        val firstDow = (firstJd + 1) % 7
        val lead = if (firstDow == 0) 6 else firstDow - 1
        val startJd = firstJd - lead
        val todayJd = todayInfo.lunar.jd

        val mutedText = if (pal.isLight) Color.parseColor("#9BA3B4") else Color.parseColor("#66738A")
        val sunColor = if (pal.isLight) Color.parseColor("#C93B2B") else Color.parseColor("#F28B74")
        val keyLunColor = if (pal.isLight) Color.parseColor("#B66E10") else Color.parseColor("#F5CB7C")
        val todayFg = Color.parseColor("#181209")

        for (id in widgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_4x3).apply {
                setInt(R.id.widget4x3Root, "setBackgroundResource", pal.bgRes)
                setTextViewText(R.id.wmTitle, "Tháng $viewMonth/$viewYear")
                setTextColor(R.id.wmTitle, pal.primaryText)

                setInt(R.id.wmBtnToday, "setBackgroundResource", pal.pillRes)
                setTextColor(R.id.wmBtnToday, pal.accentText)
                setInt(R.id.wmBtnPrev, "setBackgroundResource", pal.pillRes)
                setTextColor(R.id.wmBtnPrev, pal.primaryText)
                setInt(R.id.wmBtnNext, "setBackgroundResource", pal.pillRes)
                setTextColor(R.id.wmBtnNext, pal.primaryText)

                setOnClickPendingIntent(R.id.wmTitle, openAppPendingIntent(context, 4300 + id))
                setOnClickPendingIntent(R.id.wmBtnPrev, monthActionIntent(context, ACTION_MONTH_PREV, 4310))
                setOnClickPendingIntent(R.id.wmBtnNext, monthActionIntent(context, ACTION_MONTH_NEXT, 4311))
                setOnClickPendingIntent(R.id.wmBtnToday, monthActionIntent(context, ACTION_MONTH_TODAY, 4312))

                for (dIdx in 0 until 7) {
                    setTextColor(DOW_IDS[dIdx], if (dIdx == 6) sunColor else pal.secondaryText)
                }

                for (i in 0 until 42) {
                    val cJd = startJd + i
                    val (dd, mm, yy) = LunarCalculator.jdToDate(cJd)
                    val inMonth = (mm == viewMonth)
                    val isToday = (cJd == todayJd)
                    val lun = LunarCalculator.solarToLunar(dd, mm, yy)
                    val isKeyLun = !lun.leap && (lun.day == 1 || lun.day == 15)
                    val hasPersonalEv = hasEventOnDate(events, dd, mm, yy, lun)

                    val lunLabel = if (lun.day == 1) "1/${lun.month}" else lun.day.toString()
                    setTextViewText(MS_IDS[i], dd.toString())
                    setTextViewText(ML_IDS[i], lunLabel)

                    when {
                        isToday -> {
                            setInt(MC_IDS[i], "setBackgroundResource", R.drawable.widget_cell_today)
                            setTextColor(MS_IDS[i], todayFg)
                            setTextColor(ML_IDS[i], todayFg)
                        }
                        hasPersonalEv && inMonth -> {
                            setInt(MC_IDS[i], "setBackgroundResource", R.drawable.widget_cell_event)
                            setTextColor(MS_IDS[i], if (i % 7 == 6) sunColor else pal.primaryText)
                            setTextColor(ML_IDS[i], keyLunColor)
                        }
                        else -> {
                            setInt(MC_IDS[i], "setBackgroundResource", 0)
                            val solCol = when {
                                !inMonth -> mutedText
                                i % 7 == 6 -> sunColor
                                else -> pal.primaryText
                            }
                            val lunCol = when {
                                !inMonth -> mutedText
                                isKeyLun -> keyLunColor
                                else -> pal.secondaryText
                            }
                            setTextColor(MS_IDS[i], solCol)
                            setTextColor(ML_IDS[i], lunCol)
                        }
                    }
                    setOnClickPendingIntent(MC_IDS[i], openAppPendingIntent(context, 4350 + i))
                }
            }
            manager.updateAppWidget(id, views)
        }
    }

    private fun hasEventOnDate(events: JSONArray, dd: Int, mm: Int, yy: Int, lun: LunarDate): Boolean {
        for (i in 0 until events.length()) {
            val ev = events.optJSONObject(i) ?: continue
            val isLunar = ev.optBoolean("isLunar", true)
            val evD = ev.optInt("day", 1)
            val evM = ev.optInt("month", 1)
            if (isLunar) {
                val incLeap = ev.optBoolean("includeLeap", false)
                if ((!lun.leap || incLeap) && lun.month == evM && (lun.day == evD || (evD == 30 && lun.day == 29))) {
                    return true
                }
            } else {
                val rep = ev.optBoolean("repeat", true)
                if (dd == evD && mm == evM && (rep || yy == ev.optInt("year", yy))) return true
            }
        }
        return false
    }

    fun updateAllWidgets(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        updateWidget4x1(context, manager, manager.getAppWidgetIds(ComponentName(context, LichVietWidget4x1::class.java)))
        updateWidget2x1(context, manager, manager.getAppWidgetIds(ComponentName(context, LichVietWidget2x1::class.java)))
        updateWidget2x2(context, manager, manager.getAppWidgetIds(ComponentName(context, LichVietWidget2x2::class.java)))
        updateWidget4x2(context, manager, manager.getAppWidgetIds(ComponentName(context, LichVietWidget4x2::class.java)))
        updateWidget4x3(context, manager, manager.getAppWidgetIds(ComponentName(context, LichVietWidget4x3::class.java)))
    }
}
