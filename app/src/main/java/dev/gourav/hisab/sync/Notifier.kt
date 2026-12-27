package dev.gourav.hisab.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.gourav.hisab.MainActivity
import dev.gourav.hisab.R

enum class Channel(val id: String, val title: String, val about: String, val importance: Int) {
    SYNC("sync", "Sync reminders", "Tells you when it has been a while since you last synced", NotificationManager.IMPORTANCE_DEFAULT),
    BUDGET("budget", "Budget alerts", "When spending nears or passes a limit you set", NotificationManager.IMPORTANCE_DEFAULT),
    BILLS("bills", "Upcoming bills", "Before a bill is due", NotificationManager.IMPORTANCE_DEFAULT),
    SUMMARY("summary", "Summaries", "Your week in one line, and transactions added in the background", NotificationManager.IMPORTANCE_LOW),
}

object Notifier {
    fun createChannels(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            Channel.entries.map { NotificationChannel(it.id, it.title, it.importance).apply { description = it.about } },
        )
    }

    fun allowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Returns false when the phone won't let Hisab show it, so the caller can try again later. */
    fun show(context: Context, channel: Channel, id: Int, title: String, text: String, open: String): Boolean {
        if (!allowed(context)) return false
        val intent = Intent(context, MainActivity::class.java).putExtra("open", open).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val tap = PendingIntent.getActivity(context, open.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(tap).setAutoCancel(true)
            // Amounts stay off a locked screen.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(context, channel.id).setSmallIcon(R.drawable.ic_notification).setContentTitle("Hisab").setContentText(channel.title).build())
            .build()
        return try { NotificationManagerCompat.from(context).notify(id, n); true } catch (e: SecurityException) { false }
    }
}
