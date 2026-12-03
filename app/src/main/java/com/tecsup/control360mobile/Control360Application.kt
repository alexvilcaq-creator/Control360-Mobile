package com.tecsup.control360mobile

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.glance.appwidget.updateAll
import com.google.firebase.FirebaseApp
import com.google.gson.Gson
import com.tecsup.control360mobile.data.local.EncryptedCookies
import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.data.local.OperationsDatabase
import com.tecsup.control360mobile.data.local.Preferences
import com.tecsup.control360mobile.data.local.WidgetSnapshot
import com.tecsup.control360mobile.data.repository.Access
import com.tecsup.control360mobile.data.repository.DemoOperations
import com.tecsup.control360mobile.data.repository.DemoStore
import com.tecsup.control360mobile.data.repository.FirebaseAccounts
import com.tecsup.control360mobile.data.repository.FirebaseOperations
import com.tecsup.control360mobile.data.repository.RemoteOperations
import com.tecsup.control360mobile.data.repository.SessionManager
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.Control360Repository
import com.tecsup.control360mobile.domain.Dashboard
import com.tecsup.control360mobile.domain.Read
import com.tecsup.control360mobile.domain.Session
import com.tecsup.control360mobile.notifications.DeviceNotifications
import com.tecsup.control360mobile.notifications.OperationalWork
import com.tecsup.control360mobile.notifications.PushDevice
import com.tecsup.control360mobile.widget.Control360Widget
import com.tecsup.control360mobile.widget.Control360WidgetReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

class Control360Application : Application() {
    internal val graph by lazy { AppGraph(this) }
}

internal class AppGraph(private val application: Application) {
    private val gson = Gson()
    private val cache = OperationsCache(OperationsDatabase.create(application))
    val preferences = Preferences(application)
    val firebaseAccounts by lazy {
        FirebaseApp.getApps(application).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }?.let(::FirebaseAccounts)
    }
    val sessions = SessionManager(preferences, cache, EncryptedCookies(application), gson) { firebaseAccounts }
    private val demo by lazy { DemoStore() }
    val deviceNotifications by lazy { DeviceNotifications(application) }
    val work by lazy { OperationalWork(application) }
    val push by lazy { PushDevice(application, sessions) }
    val syncLock = Mutex()
    val widgetRefresh = MutableStateFlow(System.currentTimeMillis())

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            sessions.access.collect { access ->
                when (access) {
                    Access.Checking -> Unit
                    is Access.Active -> {
                        if (!access.session.isDemo) work.startSync()
                        refreshWidgets()
                    }
                    is Access.FirebaseActive -> {
                        deviceNotifications.clear()
                        work.startSync()
                        refreshWidgets()
                    }
                    is Access.SignedOut -> if (!access.retry) {
                        work.stopSync()
                        work.cancelBreak()
                        deviceNotifications.clear()
                        refreshWidgets()
                    }
                }
            }
        }
    }

    fun repository(session: Session): Control360Repository = when {
        session.isFirebase -> FirebaseOperations(checkNotNull(firebaseAccounts).database, session, sessions, cache)
        session.isDemo -> DemoOperations(demo, session, cache, sessions)
        else -> RemoteOperations(session, sessions, cache, gson)
    }

    fun widgetInstalled(): Boolean = AppWidgetManager.getInstance(application).getAppWidgetIds(
        ComponentName(application, Control360WidgetReceiver::class.java),
    ).isNotEmpty()

    suspend fun refreshWidgets() {
        if (widgetInstalled()) {
            widgetRefresh.value = System.currentTimeMillis()
            attempt { Control360Widget().updateAll(application) }
        }
    }

    suspend fun publishSummary(session: Session, dashboard: Read<Dashboard>) {
        if (dashboard.cachedAt == null) {
            sessions.privateData(session) {
                val data = dashboard.value
                preferences.widget(WidgetSnapshot(session.scope, data.pending, data.lowStock, System.currentTimeMillis()))
            }
        }
        refreshWidgets()
    }

    suspend fun alertsEnabled(): Boolean =
        preferences.settings.first().alerts && deviceNotifications.eventsAllowed()
}
