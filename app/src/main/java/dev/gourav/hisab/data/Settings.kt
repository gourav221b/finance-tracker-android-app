package dev.gourav.hisab.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.gourav.hisab.core.Calendar
import dev.gourav.hisab.core.Matcher
import dev.gourav.hisab.core.MoneyStyle
import java.time.DayOfWeek
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class Palette { NEEL, CHA, PADMA, SHIULI, KASH, WALLPAPER }
enum class HomePart { DAYS, BUDGETS, BILLS, ACCOUNTS, RECENT }

data class Settings(
    val onboarded: Boolean = false,
    val installedAt: Long = 0,
    // Look
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val black: Boolean = false,
    val palette: Palette = Palette.NEEL,
    val compact: Boolean = false,
    val homeParts: List<HomePart> = HomePart.entries,
    // Money and dates
    val symbol: String = "₹",
    val lakh: Boolean = true,
    val paise: Boolean = false,
    val hidden: Boolean = false,
    val monthStart: Int = 1,
    val weekStart: Int = 1,
    val yearStart: Int = 1,
    val defaultAccount: Long = 0,
    // Reading messages
    val lastSync: Long = 0,
    val lastSmsSync: Long = 0,
    val reviewFirst: Boolean = true,
    val autoSyncHours: Int = 0,
    val businessOnly: Boolean = true,
    val makeAccounts: Boolean = false,
    val ignoredSenders: String = "",
    /** Accounts the person chose not to track, one "bank|digits" per line. "|" stands for messages that name no account. */
    val leftOut: String = "",
    /** False until the person has chosen their accounts once. */
    val accountsChosen: Boolean = false,
    /** Early versions gave several categories the same colour. True once that has been put right. */
    val colorsSpread: Boolean = false,
    // Sync reminder
    val remindSync: Boolean = true,
    val remindAfter: Int = 3,
    val remindEvery: Int = 1,
    val remindAt: Int = 20 * 60,
    // Alerts
    val budgetAlerts: Boolean = true,
    val paceAlerts: Boolean = true,
    val largeAmount: Long = 0,
    val dailyLimit: Long = 0,
    val billAlerts: Boolean = true,
    val weeklySummary: Boolean = false,
    // Privacy
    val lock: Boolean = false,
    val secure: Boolean = false,
) {
    val money get() = MoneyStyle(symbol, lakh, paise, hidden)
    fun isLeftOut(bank: String?, digits: String?): Boolean = leftOut.lineSequence().filter { '|' in it }.any { line ->
        val (b, d) = line.split('|', limit = 2)
        if (d.isEmpty()) digits == null else digits != null && Matcher.sameHint(d, digits) && (b.isEmpty() || bank == null || b == bank)
    }
    val calendar get() = Calendar(monthStart, DayOfWeek.of(weekStart), yearStart)
}

private val Context.store by preferencesDataStore("settings")

class SettingsStore(private val context: Context) {
    val flow: Flow<Settings> = context.store.data.map(::read)

    suspend fun update(change: (Settings) -> Settings) {
        context.store.edit { p -> write(change(read(p))).forEach { (k, v) ->
            when (v) {
                is Boolean -> p[booleanPreferencesKey(k)] = v
                is Int -> p[intPreferencesKey(k)] = v
                is Long -> p[longPreferencesKey(k)] = v
                is String -> p[stringPreferencesKey(k)] = v
            }
        } }
    }

    private fun read(p: Preferences) = fromMap(p.asMap().entries.associate { it.key.name to it.value })

    companion object {
        fun write(s: Settings): Map<String, Any> = mapOf(
            "onboarded" to s.onboarded, "installedAt" to s.installedAt, "theme" to s.theme.name, "black" to s.black, "palette" to s.palette.name,
            "compact" to s.compact, "homeParts" to s.homeParts.joinToString(",") { it.name }, "symbol" to s.symbol, "lakh" to s.lakh, "paise" to s.paise,
            "hidden" to s.hidden, "monthStart" to s.monthStart, "weekStart" to s.weekStart, "yearStart" to s.yearStart, "defaultAccount" to s.defaultAccount,
            "lastSync" to s.lastSync, "lastSmsSync" to s.lastSmsSync, "reviewFirst" to s.reviewFirst, "autoSyncHours" to s.autoSyncHours,
            "businessOnly" to s.businessOnly, "addAccounts" to s.makeAccounts, "ignoredSenders" to s.ignoredSenders, "leftOut" to s.leftOut, "accountsChosen" to s.accountsChosen, "colorsSpread" to s.colorsSpread, "remindSync" to s.remindSync,
            "remindAfter" to s.remindAfter, "remindEvery" to s.remindEvery, "remindAt" to s.remindAt, "budgetAlerts" to s.budgetAlerts, "paceAlerts" to s.paceAlerts,
            "largeAmount" to s.largeAmount, "dailyLimit" to s.dailyLimit, "billAlerts" to s.billAlerts, "weeklySummary" to s.weeklySummary, "lock" to s.lock, "secure" to s.secure,
        )

        fun fromMap(m: Map<String, Any?>): Settings {
            val d = Settings()
            fun b(k: String, or: Boolean) = m[k] as? Boolean ?: or
            fun i(k: String, or: Int) = (m[k] as? Number)?.toInt() ?: or
            fun l(k: String, or: Long) = (m[k] as? Number)?.toLong() ?: or
            fun s(k: String, or: String) = m[k] as? String ?: or
            return Settings(
                b("onboarded", false), l("installedAt", 0), ThemeMode.entries.find { it.name == m["theme"] } ?: d.theme, b("black", d.black),
                Palette.entries.find { it.name == m["palette"] } ?: d.palette, b("compact", d.compact),
                (m["homeParts"] as? String)?.split(',')?.mapNotNull { n -> HomePart.entries.find { it.name == n } } ?: d.homeParts,
                s("symbol", d.symbol), b("lakh", d.lakh), b("paise", d.paise), b("hidden", d.hidden),
                i("monthStart", 1).coerceIn(1, 28), i("weekStart", 1).coerceIn(1, 7), i("yearStart", 1).coerceIn(1, 12), l("defaultAccount", 0),
                l("lastSync", 0), l("lastSmsSync", 0), b("reviewFirst", d.reviewFirst), i("autoSyncHours", 0), b("businessOnly", true), b("addAccounts", false), s("ignoredSenders", ""), s("leftOut", ""), b("accountsChosen", false), b("colorsSpread", false),
                b("remindSync", true), i("remindAfter", d.remindAfter).coerceAtLeast(1), i("remindEvery", d.remindEvery).coerceAtLeast(1), i("remindAt", d.remindAt).coerceIn(0, 1439),
                b("budgetAlerts", true), b("paceAlerts", true), l("largeAmount", 0), l("dailyLimit", 0), b("billAlerts", true), b("weeklySummary", false), b("lock", false), b("secure", false),
            )
        }

        fun fromJson(o: JSONObject) = fromMap(o.keys().asSequence().associateWith { o.get(it) })
    }
}
