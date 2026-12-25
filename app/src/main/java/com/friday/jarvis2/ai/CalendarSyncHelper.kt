package com.friday.jarvis2.ai

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract

object CalendarSyncHelper {
    fun openCalendarEventDraft(
        context: Context,
        title: String,
        description: String,
        startMillis: Long = System.currentTimeMillis() + 30 * 60 * 1000L
    ): Result<String> {
        return try {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, "Jarvis: $title")
                putExtra(CalendarContract.Events.DESCRIPTION, description)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMillis + 30 * 60 * 1000L)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success("Opened Calendar event draft.")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
