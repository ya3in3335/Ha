package com.jeeb.app.ui.components

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Fmt {
    private val date = SimpleDateFormat("dd/MM/yyyy", Locale.US)
    private val time = SimpleDateFormat("HH:mm", Locale.US)
    private val arDay = SimpleDateFormat("EEEE", Locale("ar"))

    fun date(millis: Long): String = date.format(Date(millis))
    fun dateTime(millis: Long): String = "${date.format(Date(millis))} ${time.format(Date(millis))}"
    fun dayName(millis: Long): String = arDay.format(Date(millis))

    /** "اليوم 14:05", "أمس", "قبل 3 دقائق"… */
    fun relative(millis: Long, now: Long = System.currentTimeMillis()): String {
        val diff = now - millis
        val min = diff / 60_000
        return when {
            diff < 60_000 -> "الآن"
            min < 60 -> "قبل $min د"
            min < 24 * 60 && sameDay(millis, now) -> "اليوم ${time.format(Date(millis))}"
            sameDay(millis, now - 86_400_000) -> "أمس ${time.format(Date(millis))}"
            else -> dateTime(millis)
        }
    }

    /** Short label for a required date: "اليوم", "غداً", or the date. */
    fun dueLabel(millis: Long, now: Long = System.currentTimeMillis()): String = when {
        sameDay(millis, now) -> "اليوم"
        sameDay(millis, now + 86_400_000) -> "غداً"
        else -> "${dayName(millis)} ${date(millis)}"
    }

    fun sameDay(a: Long, b: Long): Boolean {
        val ca = Calendar.getInstance().apply { timeInMillis = a }
        val cb = Calendar.getInstance().apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }

    fun startOfDay(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
