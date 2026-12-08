package pe.edu.unmsm.siderurgica.ui.screens.attendance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pe.edu.unmsm.siderurgica.data.local.QueueRepository
import pe.edu.unmsm.siderurgica.domain.model.*
import pe.edu.unmsm.siderurgica.domain.repository.BusinessRepository
import pe.edu.unmsm.siderurgica.domain.rules.AttendanceRules
import pe.edu.unmsm.siderurgica.ui.common.userMessage

/** queued: marcaciones guardadas en el teléfono que aún no figuran en Firebase ("ATTENDANCE_IN|id" → hora). */
data class AttendanceState(val records: List<Attendance> = emptyList(), val incidents: List<Incident> = emptyList(),
    val employees: List<Employee> = emptyList(), val queued: Map<String, Long> = emptyMap(),
    val busy: Boolean = false, val message: String = "", val saved: Int = 0)

/** HU11. Las marcaciones e incidencias van por la cola de Room y WorkManager, igual que los despachos (HU10). */
class AttendanceViewModel(private val repo: BusinessRepository, private val queue: QueueRepository) : ViewModel() {
    private val mutable = MutableStateFlow(AttendanceState())
    val state = mutable.asStateFlow()

    fun refresh(profile: UserProfile) = action {
        val all = profile.canManageAttendance
        mutable.value = mutable.value.copy(records = repo.attendance(all), incidents = repo.incidents(all),
            employees = if (all) repo.employees() else emptyList(), queued = queued())
    }
    fun report(message: String) { mutable.value = mutable.value.copy(message = message) }
    fun clearMessage() { mutable.value = mutable.value.copy(message = "") }

    fun checkIn(profile: UserProfile) = action {
        val now = System.currentTimeMillis()
        val id = AttendanceRules.recordId(profile.uid, AttendanceRules.date(now))
        val queued = queued()
        AttendanceRules.checkIn(mutable.value.records.any { it.id == id } || "ATTENDANCE_IN|$id" in queued)
        queue.save("BUSINESS", "Ingreso · ${AttendanceRules.date(now)}", BusinessCommand(action = CommandAction.ATTENDANCE_IN, target = id,
            capturedAt = now, employeeName = profile.displayName), true)
        val late = AttendanceRules.lateMinutes(now)
        done(if (late > 0) "Ingreso registrado con $late min de tardanza. Se envía en cuanto haya conexión; revisa Borradores."
            else "Ingreso registrado a tiempo. Se envía en cuanto haya conexión; revisa Borradores.")
    }

    fun checkOut(profile: UserProfile) = action {
        val now = System.currentTimeMillis()
        val id = AttendanceRules.recordId(profile.uid, AttendanceRules.date(now))
        val queued = queued()
        val today = mutable.value.records.firstOrNull { it.id == id }
        AttendanceRules.checkOut(today?.checkIn ?: queued["ATTENDANCE_IN|$id"] ?: 0L,
            today?.checkOut?.takeIf { it > 0 } ?: queued["ATTENDANCE_OUT|$id"] ?: 0L, now)
        queue.save("BUSINESS", "Salida · ${AttendanceRules.date(now)}", BusinessCommand(action = CommandAction.ATTENDANCE_OUT, target = id,
            capturedAt = now, employeeName = profile.displayName), true)
        done("Salida registrada. Se envía en cuanto haya conexión; revisa Borradores.")
    }

    fun registerIncident(employee: Employee?, date: String, type: String, description: String, evidence: String) = action {
        AttendanceRules.employee(employee?.uid.orEmpty())
        AttendanceRules.incidentType(type)
        val command = BusinessCommand(action = CommandAction.INCIDENT_CREATE, target = employee!!.uid, employeeName = employee.name,
            date = AttendanceRules.day(date), type = type, reason = AttendanceRules.description(description),
            evidence = AttendanceRules.evidence(evidence))
        queue.save("BUSINESS", "Incidencia · ${employee.name}", command, true)
        done("Incidencia guardada. Se envía en cuanto haya conexión; revisa Borradores y actualiza.")
    }

    /** Marcaciones de esta cuenta aún en la cola local (sin las que fallaron), para no duplicarlas sin internet. */
    private suspend fun queued(): Map<String, Long> = queue.observe().first()
        .filter { it.kind == "BUSINESS" && it.status != "ERROR" }
        .mapNotNull { runCatching { Gson().fromJson(it.payload, BusinessCommand::class.java) }.getOrNull() }
        .filter { it.action == CommandAction.ATTENDANCE_IN || it.action == CommandAction.ATTENDANCE_OUT }
        .associate { "${it.action}|${it.target}" to it.capturedAt }

    private fun done(message: String) {
        mutable.value = mutable.value.copy(saved = mutable.value.saved + 1, message = message)
    }
    private fun action(block: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, message = "")
        viewModelScope.launch {
            try { block() } catch (e: Exception) { if (e is CancellationException) throw e; mutable.value = mutable.value.copy(message = userMessage(e)) }
            finally { mutable.value = mutable.value.copy(busy = false) }
        }
    }
}
