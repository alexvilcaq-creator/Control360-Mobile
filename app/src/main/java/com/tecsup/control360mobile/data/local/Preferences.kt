package com.tecsup.control360mobile.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.WorkSite
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore("control360")

internal data class Settings(
    val server: String = "",
    val assistantPath: String = "",
    val alerts: Boolean = false,
    val restMinutes: Int = 25,
    val pushPath: String = "",
)

internal data class WidgetSnapshot(val scope: String, val pending: Int, val low: Int, val savedAt: Long)

internal class Preferences(context: Context) {
    private val store = context.applicationContext.settingsStore
    private val data = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val settings = data.map {
        Settings(
            it[server].orEmpty(),
            it[assistantPath].orEmpty(),
            it[alerts] ?: false,
            it[restMinutes] ?: 25,
            it[pushPath].orEmpty(),
        )
    }

    suspend fun server(value: String, ai: String) {
        store.edit { it[server] = value; it[assistantPath] = ai }
    }

    suspend fun assistant(path: String) {
        store.edit { it[assistantPath] = path }
    }

    suspend fun alerts(enabled: Boolean) {
        store.edit {
            it[alerts] = enabled
            if (!enabled) {
                it.remove(alertScope)
                it.remove(alertCursor)
            }
        }
    }

    suspend fun push(path: String) {
        store.edit { it[pushPath] = path }
    }

    suspend fun restMinutes(minutes: Int) {
        store.edit { it[restMinutes] = minutes.coerceIn(5, 90) }
    }

    suspend fun lastNotice(scope: String): Long? =
        data.first().takeIf { it[alertScope] == scope }?.get(alertCursor)

    suspend fun advanceNotices(scope: String, cursor: Long) {
        store.edit {
            if (it[alerts] == true) {
                val previous = it[alertCursor]?.takeIf { _ -> it[alertScope] == scope } ?: 0
                it[alertScope] = scope
                it[alertCursor] = maxOf(previous, cursor)
            }
        }
    }

    suspend fun widget(snapshot: WidgetSnapshot) {
        store.edit {
            it[widgetScope] = snapshot.scope
            it[widgetPending] = snapshot.pending
            it[widgetLow] = snapshot.low
            it[widgetTime] = snapshot.savedAt
        }
    }

    val widgetSnapshots = data.map {
        val scope = it[widgetScope] ?: return@map null
        val time = it[widgetTime] ?: return@map null
        WidgetSnapshot(scope, it[widgetPending] ?: 0, it[widgetLow] ?: 0, time)
    }

    fun workSites(scope: String) = store.data.map { readSites(it[workSiteKey(scope)]) }

    suspend fun saveWorkSite(scope: String, site: WorkSite) {
        val key = workSiteKey(scope)
        store.edit { values ->
            val sites = readSites(values[key]).toMutableList()
            val index = sites.indexOfFirst { it.id == site.id }
            if (index >= 0) {
                sites[index] = site
            } else {
                if (sites.size >= 30) throw OperationError("Puedes guardar hasta 30 ubicaciones en esta cuenta.")
                sites.add(site)
            }
            values[key] = siteJson.toJson(sites)
        }
    }

    suspend fun removeWorkSite(scope: String, id: String) {
        val key = workSiteKey(scope)
        store.edit { values ->
            val remaining = readSites(values[key]).filterNot { it.id == id }
            if (remaining.isEmpty()) values.remove(key)
            else values[key] = siteJson.toJson(remaining)
        }
    }

    private fun readSites(json: String?): List<WorkSite> =
        if (json.isNullOrEmpty()) emptyList() else siteJson.fromJson<List<WorkSite>>(json, siteListType).orEmpty()

    private fun workSiteKey(scope: String) = stringPreferencesKey(
        "work_sites_" + MessageDigest.getInstance("SHA-256")
            .digest(scope.toByteArray()).joinToString("") { "%02x".format(it) },
    )

    suspend fun clearAccount() {
        store.edit {
            it.remove(alerts)
            it.remove(alertScope)
            it.remove(alertCursor)
            it.remove(widgetScope)
            it.remove(widgetPending)
            it.remove(widgetLow)
            it.remove(widgetTime)
            it.remove(pushPath)
        }
    }

    private companion object {
        val siteJson = Gson()
        val siteListType = object : TypeToken<List<WorkSite>>() {}.type
        val server = stringPreferencesKey("server")
        val assistantPath = stringPreferencesKey("assistant_path")
        val alerts = booleanPreferencesKey("alerts")
        val pushPath = stringPreferencesKey("push_path")
        val restMinutes = intPreferencesKey("rest_minutes")
        val alertScope = stringPreferencesKey("alert_scope")
        val alertCursor = longPreferencesKey("alert_cursor")
        val widgetScope = stringPreferencesKey("widget_scope")
        val widgetPending = intPreferencesKey("widget_pending")
        val widgetLow = intPreferencesKey("widget_low")
        val widgetTime = longPreferencesKey("widget_time")
    }
}
