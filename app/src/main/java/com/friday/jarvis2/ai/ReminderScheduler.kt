package com.friday.jarvis2.ai

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock

object ReminderScheduler {
    fun scheduleCallbackReminder(
        context: Context,
        title: String,
        hourOfDay: Int,
        minute: Int
    ): Result<String> {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hourOfDay.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis Reminder: $title")
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success("Reminder scheduled for ${String.format("%02d:%02d", hourOfDay, minute)}")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
