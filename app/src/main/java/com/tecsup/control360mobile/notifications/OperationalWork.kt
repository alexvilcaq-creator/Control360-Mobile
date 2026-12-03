package com.tecsup.control360mobile.notifications

import android.content.Context
import androidx.work.*
import com.tecsup.control360mobile.Control360Application
import com.tecsup.control360mobile.data.repository.attempt
import com.tecsup.control360mobile.domain.Notice
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.Session
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock

internal class OperationalWork(context: Context) {
    private val work = WorkManager.getInstance(context)
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    val breakScheduled = work.getWorkInfosForUniqueWorkFlow(REST).map { requests ->
        requests.any { !it.state.isFinished }
    }

    fun startSync() {
        val request = PeriodicWorkRequestBuilder<Control360SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(network).build()
        work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun syncNow() {
        val request = OneTimeWorkRequestBuilder<Control360SyncWorker>().setConstraints(network).build()
        work.enqueueUniqueWork(ON_DEMAND, ExistingWorkPolicy.KEEP, request)
    }

    fun stopSync() {
        work.cancelUniqueWork(PERIODIC)
        work.cancelUniqueWork(ON_DEMAND)
    }

    fun scheduleBreak(minutes: Int) {
        val reminder = OneTimeWorkRequestBuilder<WorkBreakWorker>()
            .setInitialDelay(minutes.toLong(), TimeUnit.MINUTES).build()
        work.enqueueUniqueWork(REST, ExistingWorkPolicy.REPLACE, reminder)
    }

    fun cancelBreak() {
        work.cancelUniqueWork(REST)
    }

    private companion object {
        const val PERIODIC = "control360_periodic"
        const val ON_DEMAND = "control360_sync_now"
        const val REST = "control360_rest"
    }
}

class Control360SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val graph get() = (applicationContext as Control360Application).graph

    override suspend fun doWork(): Result = graph.syncLock.withLock {
        val shouldAlert = graph.alertsEnabled()
        val hasWidget = graph.widgetInstalled()
        if (!shouldAlert && !hasWidget) return@withLock Result.success()
        val session = graph.sessions.current ?: graph.sessions.restore(retry = true)
        if (session == null || session.isDemo) {
            graph.refreshWidgets()
            return@withLock Result.success()
        }
        val outcome = attempt {
            val currentRole = if (session.isFirebase) {
                try {
                    checkNotNull(graph.firebaseAccounts).verify(checkNotNull(session.firebaseUid)).role
                } catch (error: OperationError) {
                    if (error.status !in setOf(401, 403)) throw error
                    graph.sessions.expire(session)
                    return@attempt
                }
            } else {
                val account = graph.sessions.client(session).me()
                account.role.takeIf { account.id == session.account.id }
            }
            if (currentRole != session.account.role) {
                graph.sessions.expire(session)
                return@attempt
            }
            if (shouldAlert) {
                notifyNew(session)
                val path = graph.preferences.settings.first().pushPath
                if (!session.isFirebase && path.isNotEmpty()) attempt { graph.push.register(session, path) }
            }
            if (hasWidget) graph.publishSummary(session, graph.repository(session).dashboard())
        }
        if (outcome.isFailure) {
            val error = outcome.exceptionOrNull() as? OperationError
            if (error?.status == 401) graph.sessions.expire(session)
            graph.refreshWidgets()
            if (error?.status in setOf(401, 403)) Result.success() else Result.retry()
        } else {
            Result.success()
        }
    }

    private suspend fun notifyNew(session: Session) {
        val repository = graph.repository(session)
        val cursor = graph.preferences.lastNotice(session.scope)
        if (session.isFirebase) {
            val entries = repository.notices(1).items.mapNotNull { notice ->
                runCatching { java.time.Instant.parse(notice.created).toEpochMilli() }.getOrNull()?.let { it to notice }
            }
            val latest = entries.maxOfOrNull { it.first } ?: return
            graph.sessions.privateData(session) {
                if (graph.alertsEnabled()) {
                    if (cursor != null) {
                        graph.deviceNotifications.changes(entries.filter { it.first > cursor && it.second.readAt == null }.map { it.second })
                    }
                    graph.preferences.advanceNotices(session.scope, latest)
                }
            }
            return
        }
        val updates = mutableListOf<Notice>()
        var latest = cursor ?: 0L
        var page = 1
        do {
            val results = repository.notices(page++)
            latest = maxOf(latest, results.items.maxOfOrNull { it.id } ?: 0L)
            if (cursor == null) break
            updates += results.items.filter { it.id > cursor && it.readAt == null }
        } while (results.hasNext && results.items.none { it.id <= cursor } && page <= 12)
        graph.sessions.privateData(session) {
            if (graph.alertsEnabled()) {
                graph.deviceNotifications.changes(updates.distinctBy { it.id })
                graph.preferences.advanceNotices(session.scope, latest)
            }
        }
    }
}

class WorkBreakWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val graph = (applicationContext as Control360Application).graph
        graph.deviceNotifications.rest()
        return Result.success()
    }
}
