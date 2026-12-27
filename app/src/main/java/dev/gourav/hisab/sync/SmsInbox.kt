package dev.gourav.hisab.sync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import dev.gourav.hisab.core.Candidate
import dev.gourav.hisab.core.SmsParser
import dev.gourav.hisab.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads bank messages already on the phone. Hisab has no internet permission, so nothing it reads can leave. */
object SmsInbox {
    fun allowed(context: Context) = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    suspend fun read(context: Context, since: Long, settings: Settings): List<Candidate> = withContext(Dispatchers.IO) {
        if (!allowed(context)) return@withContext emptyList()
        val ignored = settings.ignoredSenders.split(',', '\n').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val out = ArrayList<Candidate>()
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} >= ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val sender = c.getString(0) ?: continue
                val body = c.getString(1) ?: continue
                if (settings.businessOnly && !SmsParser.isBusinessSender(sender)) continue
                if (ignored.any { sender.lowercase().contains(it) }) continue
                runCatching { SmsParser.parse(sender, body, c.getLong(2)) }.getOrNull()?.let(out::add)
            }
        }
        out
    }

    /** Starts a little before the last sync, because messages can arrive late. Repeats are recognised and dropped. */
    fun resumeFrom(settings: Settings): Long = if (settings.lastSmsSync == 0L) System.currentTimeMillis() - 90L * DAY else settings.lastSmsSync - 2 * DAY

    const val DAY = 86_400_000L
}
