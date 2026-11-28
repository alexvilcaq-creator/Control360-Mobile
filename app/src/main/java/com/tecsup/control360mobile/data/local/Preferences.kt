package com.tecsup.control360mobile.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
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

    suspend fun widget(scope: String): WidgetSnapshot? {
        val value = data.first()
        if (value[widgetScope] != scope) return null
        val time = value[widgetTime] ?: return null
        return WidgetSnapshot(scope, value[widgetPending] ?: 0, value[widgetLow] ?: 0, time)
    }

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
