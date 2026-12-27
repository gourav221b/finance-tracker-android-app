package dev.gourav.hisab

import android.app.Application
import dev.gourav.hisab.data.Backup
import dev.gourav.hisab.data.HisabDb
import dev.gourav.hisab.data.Repository
import dev.gourav.hisab.data.SettingsStore
import dev.gourav.hisab.sync.Alerts
import dev.gourav.hisab.sync.Notifier

class App : Application() {
    val repo by lazy { Repository(this, HisabDb.open(this), SettingsStore(this)) }
    val alerts by lazy { Alerts(this, repo) }
    val backup by lazy { Backup(repo) }

    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
    }
}
