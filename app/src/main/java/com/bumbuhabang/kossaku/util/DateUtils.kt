package com.bumbuhabang.kossaku.util

import com.bumbuhabang.kossaku.data.model.CycleType
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object DateUtils {
    private const val MILLIS_PER_DAY = 1000L * 60L * 60L * 24L
    private val localeId = Locale("id", "ID")

    fun getStartOfDay(): Long = getStartOfDayFor(System.currentTimeMillis())

    fun getStartOfDayFor(timestamp: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = timestamp
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /** Awal hari sebelum [dayStart] (aman terhadap pergantian DST). */
    fun getStartOfPreviousDay(dayStart: Long = getStartOfDay()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = getStartOfDayFor(dayStart)
            add(Calendar.DAY_OF_YEAR, -1)
        }.timeInMillis
    }

    fun getStartOfMonth(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /** Awal minggu berjalan (Senin pukul 00:00:00). */
    fun getStartOfWeek(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = getStartOfDayFor(nowMillis)
        }
        val daysFromMonday = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> 6
            else -> cal.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY
        }
        if (daysFromMonday > 0) {
            cal.add(Calendar.DAY_OF_YEAR, -daysFromMonday)
        }
        return cal.timeInMillis
    }

    fun getEndOfDay(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun getDaysUntil(timestamp: Long, fromMillis: Long = System.currentTimeMillis()): Int {
        val diff = getStartOfDayFor(timestamp) - getStartOfDayFor(fromMillis)
        return (diff.toDouble() / MILLIS_PER_DAY).roundToInt().coerceAtLeast(0)
    }

    fun getDaysSince(timestamp: Long, nowMillis: Long = System.currentTimeMillis()): Int {
        val diff = getStartOfDayFor(nowMillis) - getStartOfDayFor(timestamp)
        return (diff.toDouble() / MILLIS_PER_DAY).roundToInt().coerceAtLeast(0) + 1
    }

    fun getNextPayday(dayOfMonth: Int, fromMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = fromMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val currentDay = cal.get(Calendar.DAY_OF_MONTH)
        val maxDayThisMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val targetThisMonth = dayOfMonth.coerceIn(1, maxDayThisMonth)
        if (currentDay >= targetThisMonth) {
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.add(Calendar.MONTH, 1)
        }
        val clampedDay = dayOfMonth.coerceIn(1, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
        cal.set(Calendar.DAY_OF_MONTH, clampedDay)
        return cal.timeInMillis
    }

    /**
     * isoDayOfWeek: 1 = Senin .. 7 = Minggu
     */
    fun getNextWeeklyPayday(isoDayOfWeek: Int, fromMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = fromMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val currentIsoDay = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> 7
            else -> cal.get(Calendar.DAY_OF_WEEK) - 1
        }
        val targetIso = isoDayOfWeek.coerceIn(1, 7)
        var daysAhead = targetIso - currentIsoDay
        if (daysAhead <= 0) {
            daysAhead += 7
        }
        cal.add(Calendar.DAY_OF_YEAR, daysAhead)
        return cal.timeInMillis
    }

    fun addDaysFrom(days: Int, fromMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = getStartOfDayFor(fromMillis)
            add(Calendar.DAY_OF_YEAR, days.coerceAtLeast(1))
        }.timeInMillis
    }

    fun getDayOfWeekName(isoDayOfWeek: Int): String = when (isoDayOfWeek) {
        1 -> "Senin"
        2 -> "Selasa"
        3 -> "Rabu"
        4 -> "Kamis"
        5 -> "Jumat"
        6 -> "Sabtu"
        7 -> "Minggu"
        else -> "Senin"
    }

    fun rolloverBudgetIfNeeded(
        budget: MonthlyBudget,
        nowMillis: Long = System.currentTimeMillis()
    ): MonthlyBudget? {
        val todayStart = getStartOfDayFor(nowMillis)
        var candidate = getStartOfDayFor(budget.nextPayday)
        if (todayStart < candidate) return null

        var lastPassedPayday = candidate
        var safetyCounter = 0
        while (candidate <= todayStart && safetyCounter < 500) {
            lastPassedPayday = candidate
            candidate = stepToNextCycleDate(
                fromPaydayStart = candidate,
                cycleType = budget.cycleType,
                paydayDay = budget.paydayDay,
                intervalDays = budget.cycleIntervalDays
            )
            safetyCounter++
        }

        val maxProtected = budget.totalBudget.coerceAtLeast(0.0)
        val safeBrankas = budget.brankasAmount.coerceIn(0.0, maxProtected)
        val safeFixed = budget.fixedCostAmount.coerceIn(0.0, (maxProtected - safeBrankas).coerceAtLeast(0.0))

        val calNow = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return budget.copy(
            currentBalance = budget.totalBudget,
            balanceSetAt = lastPassedPayday,
            cycleStartAt = lastPassedPayday,
            brankasAmount = safeBrankas,
            fixedCostAmount = safeFixed,
            nextPayday = candidate,
            month = calNow.get(Calendar.MONTH) + 1,
            year = calNow.get(Calendar.YEAR)
        )
    }

    private fun stepToNextCycleDate(
        fromPaydayStart: Long,
        cycleType: String,
        paydayDay: Int,
        intervalDays: Int
    ): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = getStartOfDayFor(fromPaydayStart)
        }
        when (cycleType) {
            CycleType.MINGGUAN -> cal.add(Calendar.DAY_OF_YEAR, 7)
            CycleType.DUA_MINGGUAN -> cal.add(Calendar.DAY_OF_YEAR, 14)
            CycleType.CUSTOM -> cal.add(Calendar.DAY_OF_YEAR, intervalDays.coerceAtLeast(1))
            else -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.add(Calendar.MONTH, 1)
                val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                cal.set(Calendar.DAY_OF_MONTH, paydayDay.coerceIn(1, maxDay))
            }
        }
        return cal.timeInMillis
    }

    fun formatDate(timestamp: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy", localeId)
        return sdf.format(Date(timestamp))
    }

    fun formatDateWithDay(timestamp: Long): String {
        val sdf = SimpleDateFormat("EEE, dd MMM yyyy", localeId)
        return sdf.format(Date(timestamp))
    }

    fun formatDateTime(timestamp: Long): String {
        val sdf = SimpleDateFormat("dd MMM, HH:mm", localeId)
        return sdf.format(Date(timestamp))
    }

    fun formatFullDateHeader(timestamp: Long): String {
        val sdf = SimpleDateFormat("dd MMMM yyyy", localeId)
        return sdf.format(Date(timestamp))
    }

    fun formatTimeOnly(timestamp: Long): String {
        val sdf = SimpleDateFormat("HH:mm", localeId)
        return sdf.format(Date(timestamp))
    }

    fun getCurrentMonth(): Int = Calendar.getInstance().get(Calendar.MONTH) + 1
    fun getCurrentYear(): Int = Calendar.getInstance().get(Calendar.YEAR)
}
