package vn.lichviet.offline

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

data class LunarDate(
    val day: Int,
    val month: Int,
    val year: Int,
    val leap: Boolean,
    val jd: Int
)

data class DayInfo(
    val solarDay: Int,
    val solarMonth: Int,
    val solarYear: Int,
    val weekdayName: String,
    val lunar: LunarDate,
    val dayChiIndex: Int,
    val dayCanChi: String,
    val monthCanChi: String,
    val yearCanChi: String,
    val elementKey: String,
    val elementName: String,
    val napAm: String,
    val isHoangDao: Boolean,
    val hoangDaoLabel: String,
    val goodHoursShort: String,
    val majorHoliday: String?,
    val daysToTet: Int
)

/**
 * Thuật toán thiên văn Âm lịch Việt Nam theo Hồ Ngọc Đức (kinh tuyến 105° Đông, UTC+7).
 * Dùng chung cho cả Widget Native (2×1, 4×2) và bộ nhắc lịch nền AlarmManager.
 */
object LunarCalculator {

    private const val TZ_VN = 7.0

    val CAN = arrayOf("Giáp", "Ất", "Bính", "Đinh", "Mậu", "Kỷ", "Canh", "Tân", "Nhâm", "Quý")
    val CHI = arrayOf("Tý", "Sửu", "Dần", "Mão", "Thìn", "Tỵ", "Ngọ", "Mùi", "Thân", "Dậu", "Tuất", "Hợi")
    val ANIMALS_VN = arrayOf("Chuột", "Trâu", "Hổ", "Mèo", "Rồng", "Rắn", "Ngựa", "Dê", "Khỉ", "Gà", "Chó", "Lợn")
    val HOUR_RANGES = arrayOf(
        "23–1h", "1–3h", "3–5h", "5–7h", "7–9h", "9–11h",
        "11–13h", "13–15h", "15–17h", "17–19h", "19–21h", "21–23h"
    )
    private val WEEKDAYS = arrayOf(
        "Chủ Nhật", "Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy"
    )

    private val NAP_AM_NAMES = arrayOf(
        "Hải Trung Kim", "Lư Trung Hỏa", "Đại Lâm Mộc", "Lộ Bàng Thổ", "Kiếm Phong Kim",
        "Sơn Đầu Hỏa", "Giản Hạ Thủy", "Thành Đầu Thổ", "Bạch Lạp Kim", "Dương Liễu Mộc",
        "Tuyền Trung Thủy", "Ốc Thượng Thổ", "Tích Lịch Hỏa", "Tùng Bách Mộc", "Trường Lưu Thủy",
        "Sa Trung Kim", "Sơn Hạ Hỏa", "Bình Địa Mộc", "Bích Thượng Thổ", "Kim Bạch Kim",
        "Phúc Đăng Hỏa", "Thiên Hà Thủy", "Đại Trạch Thổ", "Thoa Xuyến Kim", "Tang Đố Mộc",
        "Đại Khê Thủy", "Sa Trung Thổ", "Thiên Thượng Hỏa", "Thạch Lựu Mộc", "Đại Hải Thủy"
    )
    private val NAP_AM_ELEMENTS = arrayOf(
        "kim", "hoa", "moc", "tho", "kim",
        "hoa", "thuy", "tho", "kim", "moc",
        "thuy", "tho", "hoa", "moc", "thuy",
        "kim", "hoa", "moc", "tho", "kim",
        "hoa", "thuy", "tho", "kim", "moc",
        "thuy", "tho", "hoa", "moc", "thuy"
    )
    private val ELEMENT_LABELS = mapOf(
        "kim" to "Hành Kim",
        "moc" to "Hành Mộc",
        "thuy" to "Hành Thủy",
        "hoa" to "Hành Hỏa",
        "tho" to "Hành Thổ"
    )

    private val HOANG_DAO_STARS = arrayOf(
        "Thanh Long", "Minh Đường", "Thiên Hình", "Chu Tước", "Kim Quỹ", "Bảo Quang",
        "Bạch Hổ", "Ngọc Đường", "Thiên Lao", "Huyền Vũ", "Tư Mệnh", "Câu Trận"
    )
    private val HOANG_DAO_GOOD_IDX = setOf(0, 1, 4, 5, 7, 10)
    private val MONTH_START_CHI = intArrayOf(0, 2, 4, 6, 8, 10, 0, 2, 4, 6, 8, 10)

    private val GOOD_HOURS_BY_CHI = arrayOf(
        intArrayOf(0, 1, 3, 6, 8, 9),
        intArrayOf(2, 3, 5, 8, 10, 11),
        intArrayOf(0, 1, 4, 5, 7, 10),
        intArrayOf(0, 2, 3, 6, 7, 9),
        intArrayOf(2, 4, 5, 8, 9, 11),
        intArrayOf(1, 4, 6, 7, 10, 11)
    )

    fun vnCalendarNow(): Calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"))

    fun jdFromDate(dd: Int, mm: Int, yy: Int): Int {
        val a = (14 - mm) / 12
        val y = yy + 4800 - a
        val m = mm + 12 * a - 3
        var jd = dd + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045
        if (jd < 2299161) {
            jd = dd + (153 * m + 2) / 5 + 365 * y + y / 4 - 32083
        }
        return jd
    }

    fun jdToDate(jd: Int): Triple<Int, Int, Int> {
        val a: Int
        val b: Int
        val c: Int
        if (jd > 2299160) {
            a = jd + 32044
            b = (4 * a + 3) / 146097
            c = a - (b * 146097) / 4
        } else {
            b = 0
            c = jd + 32082
        }
        val d = (4 * c + 3) / 1461
        val e = c - (1461 * d) / 4
        val m = (5 * e + 2) / 153
        val day = e - (153 * m + 2) / 5 + 1
        val month = m + 3 - 12 * (m / 10)
        val year = b * 100 + d - 4800 + m / 10
        return Triple(day, month, year)
    }

    private fun newMoon(k: Int): Double {
        val t = k / 1236.85
        val t2 = t * t
        val t3 = t2 * t
        val dr = PI / 180.0
        var jd1 = 2415020.75933 + 29.53058868 * k + 0.0001178 * t2 - 0.000000155 * t3
        jd1 += 0.00033 * sin((166.56 + 132.87 * t - 0.009173 * t2) * dr)
        val m = 359.2242 + 29.10535608 * k - 0.0000333 * t2 - 0.00000347 * t3
        val mpr = 306.0253 + 385.81691806 * k + 0.0107306 * t2 + 0.00001236 * t3
        val f = 21.2964 + 390.67050646 * k - 0.0016528 * t2 - 0.00000239 * t3
        var c1 = (0.1734 - 0.000393 * t) * sin(m * dr) + 0.0021 * sin(2 * dr * m)
        c1 = c1 - 0.4068 * sin(mpr * dr) + 0.0161 * sin(dr * 2 * mpr)
        c1 -= 0.0004 * sin(dr * 3 * mpr)
        c1 = c1 + 0.0104 * sin(dr * 2 * f) - 0.0051 * sin(dr * (m + mpr))
        c1 = c1 - 0.0074 * sin(dr * (m - mpr)) + 0.0004 * sin(dr * (2 * f + m))
        c1 = c1 - 0.0004 * sin(dr * (2 * f - m)) - 0.0006 * sin(dr * (2 * f + mpr))
        c1 = c1 + 0.0010 * sin(dr * (2 * f - mpr)) + 0.0005 * sin(dr * (2 * mpr + m))
        val deltaT = when {
            t < -11 -> 0.001 + 0.000839 * t + 0.0002261 * t2 - 0.00000845 * t3 - 0.000000081 * t * t3
            else -> -0.000278 + 0.000265 * t + 0.000262 * t2
        }
        return jd1 + c1 - deltaT
    }

    private fun getNewMoonDay(k: Int, tz: Double = TZ_VN): Int {
        return floor(newMoon(k) + 0.5 + tz / 24.0).toInt()
    }

    private fun sunLongitude(jdn: Double): Double {
        val t = (jdn - 2451545.0) / 36525.0
        val t2 = t * t
        val dr = PI / 180.0
        val m = 357.52910 + 35999.05030 * t - 0.0001559 * t2 - 0.00000048 * t * t2
        val l0 = 280.46645 + 36000.76983 * t + 0.0003032 * t2
        var dl = (1.914600 - 0.004817 * t - 0.000014 * t2) * sin(dr * m)
        dl += (0.019993 - 0.000101 * t) * sin(dr * 2 * m) + 0.000290 * sin(dr * 3 * m)
        var l = (l0 + dl) * dr
        l -= PI * 2 * floor(l / (PI * 2))
        return l
    }

    private fun getSunLongitudeSector(dayNumber: Int, tz: Double = TZ_VN): Int {
        return floor(sunLongitude(dayNumber - 0.5 - tz / 24.0) / PI * 6.0).toInt()
    }

    private fun getLunarMonth11(yy: Int, tz: Double = TZ_VN): Int {
        val off = jdFromDate(31, 12, yy) - 2415021
        val k = floor(off / 29.530588853).toInt()
        var nm = getNewMoonDay(k, tz)
        val sunLong = getSunLongitudeSector(nm, tz)
        if (sunLong >= 9) {
            nm = getNewMoonDay(k - 1, tz)
        }
        return nm
    }

    private fun getLeapMonthOffset(a11: Int, tz: Double = TZ_VN): Int {
        val k = floor((a11 - 2415021.076998695) / 29.530588853 + 0.5).toInt()
        var last: Int
        var i = 1
        var arc = getSunLongitudeSector(getNewMoonDay(k + i, tz), tz)
        do {
            last = arc
            i++
            arc = getSunLongitudeSector(getNewMoonDay(k + i, tz), tz)
        } while (arc != last && i < 14)
        return i - 1
    }

    fun solarToLunar(dd: Int, mm: Int, yy: Int, tz: Double = TZ_VN): LunarDate {
        val dayNumber = jdFromDate(dd, mm, yy)
        val k = floor((dayNumber - 2415021.076998695) / 29.530588853).toInt()
        var monthStart = getNewMoonDay(k + 1, tz)
        if (monthStart > dayNumber) {
            monthStart = getNewMoonDay(k, tz)
        }
        var a11 = getLunarMonth11(yy, tz)
        var b11 = a11
        val lunarYear: Int
        if (a11 >= monthStart) {
            lunarYear = yy
            a11 = getLunarMonth11(yy - 1, tz)
        } else {
            lunarYear = yy + 1
            b11 = getLunarMonth11(yy + 1, tz)
        }
        val lunarDay = dayNumber - monthStart + 1
        val diff = floor((monthStart - a11) / 29.0).toInt()
        var lunarLeap = false
        var lunarMonth = diff + 11
        if (b11 - a11 > 365) {
            val leapMonthDiff = getLeapMonthOffset(a11, tz)
            if (diff >= leapMonthDiff) {
                lunarMonth = diff + 10
                if (diff == leapMonthDiff) {
                    lunarLeap = true
                }
            }
        }
        if (lunarMonth > 12) lunarMonth -= 12
        var finalYear = lunarYear
        if (lunarMonth >= 11 && diff < 4) finalYear -= 1
        return LunarDate(lunarDay, lunarMonth, finalYear, lunarLeap, dayNumber)
    }

    fun lunarToSolar(lunarDay: Int, lunarMonth: Int, lunarYear: Int, lunarLeap: Boolean = false, tz: Double = TZ_VN): Triple<Int, Int, Int>? {
        val a11: Int
        val b11: Int
        if (lunarMonth < 11) {
            a11 = getLunarMonth11(lunarYear - 1, tz)
            b11 = getLunarMonth11(lunarYear, tz)
        } else {
            a11 = getLunarMonth11(lunarYear, tz)
            b11 = getLunarMonth11(lunarYear + 1, tz)
        }
        val k = floor(0.5 + (a11 - 2415021.076998695) / 29.530588853).toInt()
        var off = lunarMonth - 11
        if (off < 0) off += 12
        if (b11 - a11 > 365) {
            val leapOff = getLeapMonthOffset(a11, tz)
            var leapMonth = leapOff - 2
            if (leapMonth < 0) leapMonth += 12
            if (lunarLeap && lunarMonth != leapMonth) return null
            if (lunarLeap || off >= leapOff) off += 1
        }
        val monthStart = getNewMoonDay(k + off, tz)
        val nextMonthStart = getNewMoonDay(k + off + 1, tz)
        val monthLen = nextMonthStart - monthStart
        val safeDay = lunarDay.coerceIn(1, monthLen)
        return jdToDate(monthStart + safeDay - 1)
    }

    fun getDayCanIndex(jd: Int): Int = (jd + 9) % 10
    fun getDayChiIndex(jd: Int): Int = (jd + 1) % 12

    fun getAnimalLabel(chiIdx: Int, maoStyle: String): String {
        val idx = chiIdx.coerceIn(0, 11)
        val animal = if (idx == 3 && maoStyle == "rabbit") "Thỏ" else ANIMALS_VN[idx]
        return "${CHI[idx].uppercase()} · ${animal.uppercase()}"
    }

    fun getDayInfo(dd: Int, mm: Int, yy: Int): DayInfo {
        val lunar = solarToLunar(dd, mm, yy)
        val jd = lunar.jd
        val dayCan = getDayCanIndex(jd)
        val dayChi = getDayChiIndex(jd)
        val yearCan = (lunar.year + 6) % 10
        val yearChi = (lunar.year + 8) % 12
        val monthCan = (lunar.year * 12 + lunar.month + 3) % 10
        val monthChi = (lunar.month + 1) % 12

        var sexagenary = 0
        for (i in 0 until 60) {
            if (i % 10 == dayCan && i % 12 == dayChi) {
                sexagenary = i
                break
            }
        }
        val napIdx = sexagenary / 2
        val elemKey = NAP_AM_ELEMENTS[napIdx]
        val elemName = ELEMENT_LABELS[elemKey] ?: "Hành Thổ"
        val napAm = NAP_AM_NAMES[napIdx]

        val startChi = MONTH_START_CHI[(lunar.month - 1).coerceIn(0, 11)]
        val starIdx = (dayChi - startChi + 12) % 12
        val isGood = starIdx in HOANG_DAO_GOOD_IDX
        val starName = HOANG_DAO_STARS[starIdx]
        val hdLabel = if (isGood) "Hoàng Đạo" else "Hắc Đạo"

        val goodHours = GOOD_HOURS_BY_CHI[dayChi % 6]
        val hoursShort = goodHours.take(3).joinToString(", ") { h -> "${CHI[h]} (${HOUR_RANGES[h]})" }

        val dowIdx = (jd + 1) % 7
        val weekdayName = WEEKDAYS[dowIdx]

        val nextTet = lunarToSolar(1, 1, lunar.year + 1, false)
        var tetJd = if (nextTet != null) jdFromDate(nextTet.first, nextTet.second, nextTet.third) else jd
        val thisTet = lunarToSolar(1, 1, lunar.year, false)
        if (thisTet != null) {
            val thisTetJd = jdFromDate(thisTet.first, thisTet.second, thisTet.third)
            if (thisTetJd >= jd) tetJd = thisTetJd
        }
        val daysToTet = (tetJd - jd).coerceAtLeast(0)
        val holiday = getMajorHoliday(dd, mm, lunar)

        return DayInfo(
            solarDay = dd,
            solarMonth = mm,
            solarYear = yy,
            weekdayName = weekdayName,
            lunar = lunar,
            dayChiIndex = dayChi,
            dayCanChi = "${CAN[dayCan]} ${CHI[dayChi]}",
            monthCanChi = "${CAN[monthCan]} ${CHI[monthChi]}",
            yearCanChi = "${CAN[yearCan]} ${CHI[yearChi]}",
            elementKey = elemKey,
            elementName = elemName,
            napAm = napAm,
            isHoangDao = isGood,
            hoangDaoLabel = "$hdLabel ($starName)",
            goodHoursShort = hoursShort,
            majorHoliday = holiday,
            daysToTet = daysToTet
        )
    }

    fun getMajorHoliday(dd: Int, mm: Int, lunar: LunarDate): String? {
        if (!lunar.leap) {
            when (lunar.month to lunar.day) {
                1 to 1 -> return "Mùng 1 Tết Nguyên Đán"
                1 to 2 -> return "Mùng 2 Tết Nguyên Đán"
                1 to 3 -> return "Mùng 3 Tết Nguyên Đán"
                1 to 15 -> return "Rằm tháng Giêng (Tết Nguyên Tiêu)"
                3 to 10 -> return "Giỗ Tổ Hùng Vương"
                4 to 15 -> return "Lễ Phật Đản"
                5 to 5 -> return "Tết Đoan Ngọ"
                7 to 15 -> return "Lễ Vu Lan (Rằm tháng 7)"
                8 to 15 -> return "Tết Trung Thu"
                12 to 23 -> return "Ông Công Ông Táo"
            }
            if (lunar.day == 1) return "Mùng 1 Âm lịch"
            if (lunar.day == 15) return "Ngày Rằm tháng ${lunar.month}"
        }
        return when (mm to dd) {
            1 to 1 -> "Tết Dương lịch"
            4 to 30 -> "Giải phóng miền Nam"
            5 to 1 -> "Quốc tế Lao động"
            9 to 2 -> "Quốc khánh 2/9"
            else -> null
        }
    }
}
