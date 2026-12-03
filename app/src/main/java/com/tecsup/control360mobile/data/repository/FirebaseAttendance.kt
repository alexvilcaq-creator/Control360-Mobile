package com.tecsup.control360mobile.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.tecsup.control360mobile.domain.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

internal data class FirebaseShiftSchedule(
    val name: String,
    val starts: String,
    val ends: String,
    val days: Set<Int>,
)

internal class FirebaseAttendance(private val store: FirebaseStore) {
    private fun shift(uid: String) = store.collection("turnos").document(uid)

    suspend fun schedule(uid: String): FirebaseShiftSchedule? {
        val current = store.row(shift(uid))
        return if (current.exists()) current.schedule() else null
    }

    suspend fun saveSchedule(uid: String, input: FirebaseShiftSchedule) {
        store.requireAdmin()
        val format = DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)
        fun time(value: String): String = runCatching { LocalTime.parse(value, format) }
            .getOrNull()?.toString() ?: throw OperationError("Usa el formato HH:mm para el horario.", 422)
        val start = time(input.starts)
        val end = time(input.ends)
        if (input.days.isEmpty() || input.days.any { it !in 1..7 } || start == end) {
            throw OperationError("Elige días y horas distintas de entrada y salida.", 422)
        }
        val reference = shift(uid)
        store.transaction { transaction ->
            val current = transaction.get(reference)
            val fields = mapOf(
                "name" to input.name.trim(), "starts" to start, "ends" to end,
                "days" to input.days.sorted(),
            )
            if (current.exists()) transaction.update(reference, fields)
            else transaction.set(reference, fields + mapOf("pendingId" to null, "openId" to null, "lastEntryAt" to null))
        }
    }

    suspend fun states(): Map<String, AttendanceState> {
        store.requireAdmin()
        val today = LocalDate.now(vendiaZone)
        return store.rows(store.collection("turnos")).associate { it.id to it.attendanceState(today) }
    }

    suspend fun state(): AttendanceState {
        val snapshot = store.row(shift(store.uid))
        if (!snapshot.exists()) return AttendanceState(false, null, false, false, false)
        val today = LocalDate.now(vendiaZone)
        val current = snapshot.attendanceState(today)
        if (!snapshot.contains("lastEntryAt") && current.canRequest && !current.open &&
            store.rows(shared("jornadas")).any { it.time("clockIn").operationDay() == today }) {
            return current.copy(canRequest = false, completedToday = true)
        }
        return current
    }

    private fun DocumentSnapshot.attendanceState(today: LocalDate): AttendanceState {
        val schedule = schedule()
        val active = Shift(schedule.name, schedule.starts, schedule.ends, today.dayOfWeek.value in schedule.days)
        val open = getLong("openId") != null
        val pending = getLong("pendingId") != null
        val completed = !open && time("lastEntryAt").operationDay() == today
        return AttendanceState(true, active, open, pending, !pending && (open || active.workingToday && !completed), completed)
    }

    suspend fun requests(status: RequestStatus?): List<AttendanceRequest> =
        store.rows(shared("solicitudesAsistencia")).map { it.request() }
            .filter { status == null || it.status == status }.sortedByDescending(AttendanceRequest::requested)

    suspend fun records(): List<AttendanceRecord> =
        store.rows(shared("jornadas")).map { it.record() }.sortedByDescending(AttendanceRecord::clockIn)

    suspend fun punch(action: Punch): AttendanceRequest {
        val current = state()
        if (!current.linked) throw OperationError("Pide a Administración que asigne tu ficha y turno.", 422)
        if (current.completedToday) throw OperationError("Ya completaste la jornada de hoy.", 409)
        if (action == Punch.IN && current.shift?.workingToday == false) {
            throw OperationError("Hoy no es un día laboral de tu turno.", 422)
        }
        val shift = shift(store.uid)
        val id = newDocumentId()
        val request = store.doc("solicitudesAsistencia", id)
        store.transaction { transaction ->
            val schedule = transaction.get(shift).required()
            if (schedule.getLong("pendingId") != null) throw OperationError("Ya tienes una solicitud pendiente.", 409)
            val open = schedule.getLong("openId")
            if ((open == null) != (action == Punch.IN)) throw OperationError("La jornada cambió. Actualiza tu turno.", 409)
            transaction.set(request, mapOf(
                "id" to id, "workerUid" to store.uid, "worker" to store.name, "shift" to schedule.text("name"),
                "starts" to schedule.text("starts"), "ends" to schedule.text("ends"),
                "kind" to action.code, "openId" to open, "status" to RequestStatus.PENDING.code,
                "createdAt" to nowOnServer(), "reviewedAt" to null, "reviewer" to null, "note" to null,
            ))
            transaction.update(shift, "pendingId", id)
        }
        return store.row("solicitudesAsistencia", id).required().request()
    }

    suspend fun decide(id: Long, decision: RequestStatus, note: String): AttendanceRequest {
        store.requireAdmin()
        if (decision == RequestStatus.PENDING) throw OperationError("Elige aprobar o rechazar la solicitud.", 422)
        val request = store.doc("solicitudesAsistencia", id)
        store.transaction { transaction ->
            val current = transaction.get(request).required()
            if (current.text("status") == decision.code) return@transaction
            if (current.text("status") != RequestStatus.PENDING.code) {
                throw OperationError("La solicitud ya fue revisada.", 409)
            }
            val uid = current.text("workerUid")
            val shift = shift(uid)
            val schedule = transaction.get(shift).required()
            if (schedule.getLong("pendingId") != id) throw OperationError("La solicitud dejó de estar pendiente.", 409)
            var open = schedule.getLong("openId")
            val shiftChanges = mutableMapOf<String, Any?>("pendingId" to null)
            if (decision == RequestStatus.APPROVED) {
                val timestamp = checkNotNull(current.getTimestamp("createdAt"))
                if (current.text("kind") == Punch.IN.code) {
                    transaction.set(store.doc("jornadas", id), mapOf(
                        "id" to id, "workerUid" to uid, "worker" to current.text("worker"), "shift" to current.text("shift"),
                        "starts" to current.text("starts"), "ends" to current.text("ends"), "clockIn" to timestamp,
                        "clockOut" to null, "exitId" to null,
                    ))
                    open = id
                    shiftChanges["lastEntryAt"] = timestamp
                } else {
                    val record = store.doc("jornadas", open ?: throw OperationError("No hay una entrada abierta.", 409))
                    shiftChanges["lastEntryAt"] = transaction.get(record).required().getTimestamp("clockIn")
                    transaction.update(record, mapOf("clockOut" to timestamp, "exitId" to id))
                    open = null
                }
            }
            shiftChanges["openId"] = open
            transaction.update(shift, shiftChanges)
            transaction.update(request, mapOf(
                "status" to decision.code, "reviewedAt" to nowOnServer(), "reviewer" to store.name, "note" to note.trim().take(200),
            ))
        }
        return store.row("solicitudesAsistencia", id).required().request()
    }

    private fun shared(path: String): Query = store.collection(path).let {
        if (store.role == Role.ADMIN) it else it.whereEqualTo("workerUid", store.uid)
    }

    private fun DocumentSnapshot.schedule() = FirebaseShiftSchedule(
        text("name"), text("starts"), text("ends"), (get("days") as? List<*>).orEmpty().mapNotNull {
            (it as? Number)?.toInt()
        }.toSet(),
    )

    private fun DocumentSnapshot.request() = AttendanceRequest(
        number("id"), text("worker"), text("shift"), time("createdAt").operationDay().toString(),
        Punch.fromCode(text("kind")), RequestStatus.fromCode(text("status")), time("createdAt"),
        time("reviewedAt").ifBlank { null }, getString("reviewer"), getString("note"),
    )

    private fun DocumentSnapshot.record(): AttendanceRecord {
        val checkIn = Instant.parse(time("clockIn")).atZone(vendiaZone)
        val day = checkIn.toLocalDate()
        val start = LocalTime.parse(text("starts"))
        val end = LocalTime.parse(text("ends"))
        val scheduledStart = day.atTime(start).atZone(vendiaZone)
        val scheduledEnd = (if (end < start) day.plusDays(1) else day).atTime(end).atZone(vendiaZone)
        val checkOut = time("clockOut").ifBlank { null }
        fun minutes(after: Instant, before: Instant) = Duration.between(before, after).toMinutes().coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        return AttendanceRecord(
            number("id"), text("worker"), text("shift"), day.toString(), time("clockIn"), checkOut,
            minutes(checkIn.toInstant(), scheduledStart.toInstant()),
            checkOut?.let { minutes(Instant.parse(it), scheduledEnd.toInstant()) },
        )
    }
}
