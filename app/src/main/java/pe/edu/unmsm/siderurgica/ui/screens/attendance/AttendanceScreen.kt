package pe.edu.unmsm.siderurgica.ui.screens.attendance

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import pe.edu.unmsm.siderurgica.domain.model.*
import pe.edu.unmsm.siderurgica.domain.rules.AttendanceRules
import pe.edu.unmsm.siderurgica.ui.common.*
import java.time.Instant
import java.time.format.DateTimeFormatter

private val hourFormat = DateTimeFormatter.ofPattern("HH:mm")
private fun hour(time: Long) = if (time <= 0) "—" else Instant.ofEpochMilli(time).atZone(AttendanceRules.zone).format(hourFormat)
private fun statusText(a: Attendance) = if (a.status == AttendanceRules.LATE) "Tardanza (${a.lateMinutes} min)" else "Puntual"
private fun typeText(type: String) = when (type) { "TARDANZA" -> "Tardanza"; "FALTA" -> "Falta"; "PERMISO" -> "Permiso"; else -> "Otra" }

/**
 * HU11. Todo el personal marca su ingreso y salida (hora de entrada 08:15).
 * RRHH y ADMIN ven al personal del día y registran faltas, tardanzas e incidencias, con dictado por voz.
 */
@Composable fun AttendanceScreen(profile: UserProfile, vm: AttendanceViewModel = koinViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(profile.uid, profile.role, profile.active) { vm.refresh(profile) }
    val today = AttendanceRules.date(System.currentTimeMillis())
    val todayId = AttendanceRules.recordId(profile.uid, today)
    val mine = state.records.firstOrNull { it.id == todayId }
    val queuedIn = state.queued["ATTENDANCE_IN|$todayId"]
    val queuedOut = state.queued["ATTENDANCE_OUT|$todayId"]
    Page("Asistencia", "Marca tu ingreso y salida. Hora de entrada: ${AttendanceRules.startTime.format(hourFormat)}.") {
        Notice(state.message)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(onClick = { vm.refresh(profile) }, enabled = !state.busy) { Text("Actualizar") }

        SectionTitle("Hoy · $today")
        OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(profile.displayName, style = MaterialTheme.typography.titleMedium)
            when {
                mine != null -> { Text("Ingreso: ${hour(mine.checkIn)}   ·   Salida: ${hour(mine.checkOut.takeIf { it > 0 } ?: queuedOut ?: 0L)}"); StatusBadge(statusText(mine), mine.status == AttendanceRules.LATE) }
                queuedIn != null -> { Text("Ingreso: ${hour(queuedIn)}   ·   Salida: ${hour(queuedOut ?: 0L)}"); StatusBadge("Guardado en el teléfono, pendiente de envío", true) }
                else -> Text("Aún no marcas tu ingreso.")
            }
            val hasIn = mine != null || queuedIn != null
            val hasOut = (mine?.checkOut ?: 0L) > 0L || queuedOut != null
            if (!hasIn) ConfirmButton("Marcar ingreso", "Se guardará la hora actual del teléfono con tu usuario. Sin internet se conserva y se envía al reconectar.", !state.busy) { vm.checkIn(profile) }
            else if (!hasOut) ConfirmButton("Marcar salida", "Se guardará la hora actual como tu salida de hoy.", !state.busy) { vm.checkOut(profile) }
            else Text("Jornada completa.", style = MaterialTheme.typography.bodySmall)
        } }

        if (profile.canManageAttendance) StaffSection(state, today, vm)

        SectionTitle("Mi historial")
        val history = state.records.filter { it.uid == profile.uid }.take(31)
        if (history.isEmpty() && !state.busy) EmptyCard("Sin marcaciones", "Tus ingresos y salidas aparecerán aquí cuando se sincronicen.")
        history.forEach { a -> AttendanceRow(a) }

        SectionTitle(if (profile.canManageAttendance) "Incidencias registradas" else "Mis incidencias")
        val incidents = if (profile.canManageAttendance) state.incidents else state.incidents.filter { it.employeeUid == profile.uid }
        if (incidents.isEmpty() && !state.busy) Text("No hay incidencias.", style = MaterialTheme.typography.bodySmall)
        incidents.forEach { i -> OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { StatusBadge(typeText(i.type), i.type != "PERMISO"); Text(i.date) }
            if (profile.canManageAttendance) Text(i.employeeName, style = MaterialTheme.typography.titleMedium)
            Text(i.description)
            if (i.evidence.isNotBlank()) Text("Evidencia: ${i.evidence}", style = MaterialTheme.typography.bodySmall)
        } } }
    }
}

@Composable private fun AttendanceRow(a: Attendance, showName: Boolean = false) {
    OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showName) Text(a.name.ifBlank { a.uid.take(8) }, style = MaterialTheme.typography.titleMedium)
        Text("${a.date} · Ingreso ${hour(a.checkIn)} · Salida ${hour(a.checkOut)}")
        StatusBadge(statusText(a), a.status == AttendanceRules.LATE)
    } }
}

/** Solo RRHH y ADMIN: resumen del día por persona y registro de incidencias. */
@Composable private fun StaffSection(state: AttendanceState, today: String, vm: AttendanceViewModel) {
    val todayRecords = state.records.filter { it.date == today }
    val missing = state.employees.filter { e -> todayRecords.none { it.uid == e.uid } }
    SectionTitle("Personal de hoy")
    Text("${todayRecords.size} marcaron · ${todayRecords.count { it.status == AttendanceRules.LATE }} con tardanza · ${missing.size} sin marcación")
    todayRecords.forEach { AttendanceRow(it, showName = true) }
    if (missing.isNotEmpty()) Text("Sin marcación: " + missing.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodySmall)

    var employeeId by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today) }
    var type by rememberSaveable { mutableStateOf("FALTA") }
    var description by rememberSaveable { mutableStateOf("") }
    var evidence by rememberSaveable { mutableStateOf("") }
    var seenSaved by rememberSaveable { mutableIntStateOf(state.saved) }
    LaunchedEffect(state.saved) { if (state.saved != seenSaved) { seenSaved = state.saved; description = ""; evidence = "" } }
    SectionTitle("Registrar incidencia")
    SearchableSelector("Persona", employeeId, state.employees.map { SelectorOption(it.uid, it.name, it.role) }, { employeeId = it },
        enabled = !state.busy, emptyText = "No hay personal activo. Actualiza el listado.")
    OutlinedTextField(date, { date = it.take(10) }, Modifier.fillMaxWidth(), label = { Text("Fecha (AAAA-MM-DD)") }, singleLine = true, enabled = !state.busy)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AttendanceRules.incidentTypes.forEach { t -> FilterChip(type == t, { type = t }, label = { Text(typeText(t)) }) }
    }
    OutlinedTextField(description, { description = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("Descripción") }, minLines = 3, enabled = !state.busy)
    VoiceInputButton(!state.busy, { text -> description = (description.trim() + " " + text).trim().take(500) }, vm::report)
    OutlinedTextField(evidence, { evidence = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Evidencia (opcional)") },
        placeholder = { Text("N.º de certificado médico, papeleta, etc.") }, singleLine = true, enabled = !state.busy)
    Button(onClick = { vm.registerIncident(state.employees.firstOrNull { it.uid == employeeId }, date, type, description, evidence) },
        enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Guardar incidencia") }
}
