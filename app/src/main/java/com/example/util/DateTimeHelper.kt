package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object DateTimeHelper {
    fun formatRelativeDateTime(timestampMillis: Long): String {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        val timeText = SimpleDateFormat("hh:mm a", Locale.US).format(Date(timestampMillis))

        return when {
            isSameDay(now, target) -> "Today, $timeText"
            isYesterday(now, target) -> "Yesterday, $timeText"
            else -> SimpleDateFormat("MMM dd, yyyy, hh:mm a", Locale.US).format(Date(timestampMillis))
        }
    }

    fun formatTwoLineDateTime(timestampMillis: Long): String {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        val timeText = SimpleDateFormat("hh:mm a", Locale.US).format(Date(timestampMillis))

        return when {
            isSameDay(now, target) -> "Today\n$timeText"
            isYesterday(now, target) -> "Yesterday\n$timeText"
            else -> SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(timestampMillis)) + "\n$timeText"
        }
    }

    private fun isSameDay(a: Calendar, b: Calendar): Boolean =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    private fun isYesterday(now: Calendar, target: Calendar): Boolean {
        val y = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        return isSameDay(y, target)
    }
}
