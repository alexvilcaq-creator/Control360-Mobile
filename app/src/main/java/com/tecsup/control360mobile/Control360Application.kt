package com.tecsup.control360mobile

import android.app.Application
import com.google.gson.Gson
import com.tecsup.control360mobile.data.local.EncryptedCookies
import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.data.local.OperationsDatabase
import com.tecsup.control360mobile.data.local.Preferences
import com.tecsup.control360mobile.data.repository.DemoOperations
import com.tecsup.control360mobile.data.repository.DemoStore
import com.tecsup.control360mobile.data.repository.RemoteOperations
import com.tecsup.control360mobile.data.repository.SessionManager
import com.tecsup.control360mobile.domain.Control360Repository
import com.tecsup.control360mobile.domain.Session

class Control360Application : Application() {
    internal val graph by lazy { AppGraph(this) }
}

internal class AppGraph(application: Application) {
    private val gson = Gson()
    private val cache = OperationsCache(OperationsDatabase.create(application))
    val preferences = Preferences(application)
    val sessions = SessionManager(preferences, cache, EncryptedCookies(application), gson)
    private val demo by lazy { DemoStore() }

    fun repository(session: Session): Control360Repository = if (session.isDemo) {
        DemoOperations(demo, session, cache, sessions)
    } else {
        RemoteOperations(session, sessions, cache, gson)
    }
}
