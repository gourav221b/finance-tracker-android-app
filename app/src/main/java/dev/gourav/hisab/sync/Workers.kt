package dev.gourav.hisab.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.gourav.hisab.App
import dev.gourav.hisab.core.Source
import dev.gourav.hisab.data.Settings
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as App
        app.repo.seed()
        app.alerts.daily()
        return Result.success()
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as App
        app.repo.seed()
        val s = app.repo.settings()
        if (s.autoSyncHours == 0 || !SmsInbox.allowed(app)) return Result.success()
        val items = app.repo.review(SmsInbox.read(app, SmsInbox.resumeFrom(s), s))
        val added = app.repo.commit(items, "Messages, in the background", Source.SMS)
        if (added.isNotEmpty()) {
            Notifier.show(app, Channel.SUMMARY, 101, "${added.size} new ${if (added.size == 1) "transaction" else "transactions"} added", added.take(3).joinToString { it.merchant }, "transactions")
            app.alerts.afterChange(added)
        }
        return Result.success()
    }
}

object Schedule {
    fun apply(context: Context, s: Settings, restart: Boolean) {
        val work = WorkManager.getInstance(context)
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(s.remindAt / 60, s.remindAt % 60)
        if (!next.isAfter(now)) next = next.plusDays(1)
        work.enqueueUniquePeriodicWork(
            "daily", if (restart) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DailyWorker>(1, TimeUnit.DAYS).setInitialDelay(Duration.between(now, next)).build(),
        )
        if (s.autoSyncHours == 0) work.cancelUniqueWork("sync")
        else work.enqueueUniquePeriodicWork(
            "sync", if (restart) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(s.autoSyncHours.toLong(), TimeUnit.HOURS).setInitialDelay(Duration.ofMinutes(1)).build(),
        )
    }
}
