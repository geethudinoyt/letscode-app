package com.letscode.buddy.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.letscode.buddy.core.IcsExporter
import com.letscode.buddy.data.AppSettings
import com.letscode.buddy.data.db.ScheduledCallEntity
import java.io.File

/** Small Android sharing helpers used by the coach screens. */
object ShareUtils {
    /**
     * Writes the armed schedule to a real .ics file in the app cache and opens the Android share
     * sheet so the participant can add it to Google Calendar, Samsung Calendar or any other app.
     */
    fun exportCalendar(context: Context, settings: AppSettings, schedules: List<ScheduledCallEntity>) {
        runCatching {
            val now = System.currentTimeMillis()
            val ics = IcsExporter.build(settings, schedules, now)
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val file = File(dir, IcsExporter.fileName(now))
            file.writeText(ics, Charsets.UTF_8)
            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/calendar"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "${settings.eventName.ifBlank { "Hackathon" }} schedule")
                putExtra(Intent.EXTRA_TEXT, "Let's Code schedule — open with your calendar app to import.")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, "Add schedule to calendar").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(chooser) }.onFailure {
                Toast.makeText(context, "ICS saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
            }
        }.onFailure {
            Toast.makeText(context, "Couldn't build the calendar file: ${it.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
        }
    }

    fun shareText(context: Context, subject: String, text: String, chooserTitle: String = "Share") {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { context.startActivity(Intent.createChooser(send, chooserTitle)) }
    }
}
