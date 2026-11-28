package com.tecsup.control360mobile.notifications

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.tecsup.control360mobile.Control360Application
import com.tecsup.control360mobile.data.remote.PushDeviceDto
import com.tecsup.control360mobile.data.remote.assistantPath
import com.tecsup.control360mobile.data.repository.SessionManager
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.Session
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class PushDevice(private val context: Context, private val sessions: SessionManager) {
    val available: Boolean get() = FirebaseApp.getApps(context).any { it.name == FirebaseApp.DEFAULT_APP_NAME }
    private val binding = Mutex()
    private var last: Registration? = null

    fun path(input: String): String = assistantPath(input)

    suspend fun register(session: Session, path: String) = binding.withLock {
        if (path.isBlank() || session.isDemo || !available) return@withLock
        val now = System.currentTimeMillis()
        val token = currentToken()
        val registration = last
        if (registration != null && registration.scope == session.scope &&
            registration.path == path && registration.token == token && now - registration.time in 0..REFRESH_WINDOW
        ) return@withLock
        sessions.client(session).write { pushDevice(path, PushDeviceDto(token, true)) }
        last = Registration(session.scope, path, token, now)
    }

    suspend fun unregister(session: Session, path: String) = binding.withLock {
        if (path.isBlank() || session.isDemo || !available) return@withLock
        val token = last?.token ?: currentToken()
        try {
            sessions.client(session).write { pushDevice(path, PushDeviceDto(token, false)) }
        } finally {
            last = null
        }
    }

    private suspend fun currentToken(): String = suspendCancellableCoroutine { continuation ->
        FirebaseMessaging.getInstance().token.addOnCompleteListener { result ->
            val token = if (result.isSuccessful) result.result else null
            if (!token.isNullOrBlank()) continuation.resume(token)
            else continuation.resumeWithException(OperationError("Firebase no pudo vincular el dispositivo."))
        }
    }

    private data class Registration(val scope: String, val path: String, val token: String, val time: Long)

    private companion object {
        const val REFRESH_WINDOW = 6L * 60 * 60 * 1000
    }
}

class Control360MessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] == "control360_sync") triggerSync()
    }

    override fun onNewToken(token: String) {
        triggerSync()
    }

    private fun triggerSync() {
        (application as Control360Application).graph.work.syncNow()
    }
}
