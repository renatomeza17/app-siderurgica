@file:OptIn(ExperimentalMaterial3Api::class)

package pe.edu.unmsm.siderurgica.ui.screens.safety

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import pe.edu.unmsm.siderurgica.domain.model.EppChecklist
import pe.edu.unmsm.siderurgica.domain.model.SafetyDraft
import pe.edu.unmsm.siderurgica.domain.model.SafetyEvent
import pe.edu.unmsm.siderurgica.domain.model.SafetyInspection
import pe.edu.unmsm.siderurgica.domain.model.SafetySummary
import pe.edu.unmsm.siderurgica.domain.model.UserProfile
import pe.edu.unmsm.siderurgica.domain.rules.SafetyRules
import pe.edu.unmsm.siderurgica.ui.common.BusyBar
import pe.edu.unmsm.siderurgica.ui.common.EmptyCard
import pe.edu.unmsm.siderurgica.ui.common.MetricTile
import pe.edu.unmsm.siderurgica.ui.common.Notice
import pe.edu.unmsm.siderurgica.ui.common.Page
import pe.edu.unmsm.siderurgica.ui.common.SectionTitle
import pe.edu.unmsm.siderurgica.ui.common.StatusBadge
import pe.edu.unmsm.siderurgica.ui.common.Tone
import pe.edu.unmsm.siderurgica.ui.common.formatDate

@Composable
fun SafetyScreen(profile: UserProfile, vm: SafetyViewModel = koinViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(profile.uid, profile.role, profile.active) {
        vm.refresh()
    }

    val visible = state.inspections.filter {
        state.filter == SafetyUiState.ALL_CASES || it.caseStatus == state.filter
    }
    Page(
        "Seguridad industrial",
        "Verifica EPP, registra incidencias y conserva su trazabilidad."
    ) {
        SafetySummaryCards(state.summary)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = vm::refresh,
                enabled = !state.busy,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Refresh, null)
                Spacer(Modifier.width(8.dp))
                Text("Actualizar")
            }
            Button(
                onClick = vm::openForm,
                enabled = !state.busy,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Nueva revisión")
            }
        }
        BusyBar(state.busy)
        Notice(state.message)

        if (state.formOpen) {
            SafetyForm(
                draft = state.draft,
                photoPath = state.evidenceLocalPath,
                busy = state.busy,
                onDraft = vm::updateDraft,
                onChecklist = vm::updateChecklist,
                onPhoto = vm::setEvidence,
                onClose = vm::closeForm,
                onSave = { vm.save(profile) }
            )
        }

        SectionTitle("Inspecciones registradas")
        SafetyFilters(selected = state.filter, onSelect = vm::setFilter)
        if (visible.isEmpty() && !state.busy) {
            EmptyCard(
                title = "Sin inspecciones",
                description = "Registra una revisión de EPP para iniciar el control de seguridad.",
                icon = Icons.Default.Warning
            )
        }
        visible.forEach { inspection ->
            SafetyInspectionCard(inspection = inspection, onClick = { vm.select(inspection) })
        }
    }

    state.selected?.let { selected ->
        SafetyDetailSheet(
            inspection = selected,
            events = state.events,
            actionDraft = state.resolutionDraft,
            busy = state.busy || state.detailBusy,
            onDismiss = vm::dismissDetail,
            onActionChange = vm::updateResolution,
            onMove = { status -> vm.moveCase(status, profile) },
            onShowEvidence = vm::loadEvidence
        )
    }
    if (state.evidencePreviewPath.isNotBlank()) {
        AlertDialog(
            onDismissRequest = vm::closeEvidencePreview,
            title = { Text("Evidencia de inspección") },
            text = { SafetyImage(state.evidencePreviewPath, "Evidencia de inspección") },
            confirmButton = { TextButton(onClick = vm::closeEvidencePreview) { Text("Cerrar") } }
        )
    }
}

@Composable
private fun SafetySummaryCards(summary: SafetySummary) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricTile(
            title = "Incidencias abiertas",
            value = summary.openCases.toString(),
            caption = "Por atender o resolver",
            icon = Icons.Default.Warning,
            tone = Tone.WARNING,
            modifier = Modifier.weight(1f),
            onClick = {}
        )
        MetricTile(
            title = "Riesgo crítico",
            value = summary.criticalCases.toString(),
            caption = "Prioridad inmediata",
            icon = Icons.Default.Warning,
            tone = Tone.DANGER,
            modifier = Modifier.weight(1f),
            onClick = {}
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricTile(
            title = "Conformes",
            value = summary.compliant.toString(),
            caption = "Checklist cerrados",
            icon = Icons.Default.CheckCircle,
            tone = Tone.SUCCESS,
            modifier = Modifier.weight(1f),
            onClick = {}
        )
        MetricTile(
            title = "Total revisado",
            value = summary.total.toString(),
            caption = "Inspecciones registradas",
            icon = Icons.Default.List,
            tone = Tone.INFO,
            modifier = Modifier.weight(1f),
            onClick = {}
        )
    }
}

@Composable
private fun SafetyFilters(selected: String, onSelect: (String) -> Unit) {
    val options = listOf(
        SafetyUiState.ALL_CASES,
        SafetyRules.OPEN,
        SafetyRules.IN_PROGRESS,
        SafetyRules.RESOLVED,
        SafetyRules.CLOSED
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(statusLabel(option)) }
            )
        }
    }
}

@Composable
private fun SafetyForm(
    draft: SafetyDraft,
    photoPath: String,
    busy: Boolean,
    onDraft: ((SafetyDraft) -> SafetyDraft) -> Unit,
    onChecklist: ((EppChecklist) -> EppChecklist) -> Unit,
    onPhoto: (String) -> Unit,
    onClose: () -> Unit,
    onSave: () -> Unit
) {
    val estimatedResult = SafetyRules.result(draft)
    OutlinedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(
            Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Nueva revisión de EPP", style = MaterialTheme.typography.titleLarge)
            Text(
                "El resultado se calcula con los elementos de protección y el nivel de riesgo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = draft.workerName,
                onValueChange = { value -> onDraft { it.copy(workerName = value) } },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Trabajador inspeccionado") },
                enabled = !busy,
                singleLine = true
            )
            OutlinedTextField(
                value = draft.workerCode,
                onValueChange = { value -> onDraft { it.copy(workerCode = value) } },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Código del trabajador (opcional)") },
                enabled = !busy,
                singleLine = true
            )
            Selector(
                title = "Área de trabajo",
                selected = draft.area,
                options = SafetyRules.areas,
                enabled = !busy,
                onSelect = { value -> onDraft { it.copy(area = value) } }
            )
            Text("Checklist de EPP", style = MaterialTheme.typography.titleMedium)
            EppOption("Casco", draft.checklist.helmet, !busy) { checked ->
                onChecklist { it.copy(helmet = checked) }
            }
            EppOption("Lentes de seguridad", draft.checklist.glasses, !busy) { checked ->
                onChecklist { it.copy(glasses = checked) }
            }
            EppOption("Guantes", draft.checklist.gloves, !busy) { checked ->
                onChecklist { it.copy(gloves = checked) }
            }
            EppOption("Botas de seguridad", draft.checklist.boots, !busy) { checked ->
                onChecklist { it.copy(boots = checked) }
            }
            EppOption("Chaleco reflectante", draft.checklist.vest, !busy) { checked ->
                onChecklist { it.copy(vest = checked) }
            }
            EppOption("La tarea requiere arnés", draft.checklist.requiresHarness, !busy) { checked ->
                onChecklist { it.copy(requiresHarness = checked, harness = if (checked) it.harness else false) }
            }
            if (draft.checklist.requiresHarness) {
                EppOption("Arnés colocado", draft.checklist.harness, !busy) { checked ->
                    onChecklist { it.copy(harness = checked) }
                }
            }
            Selector(
                title = "Nivel de riesgo detectado",
                selected = draft.riskLevel,
                options = SafetyRules.riskLevels,
                enabled = !busy,
                onSelect = { value -> onDraft { it.copy(riskLevel = value) } }
            )
            Notice(
                message = when (estimatedResult) {
                    SafetyRules.COMPLIANT -> "Resultado previsto: Conforme. El checklist quedará cerrado."
                    SafetyRules.OBSERVED -> "Resultado previsto: Observada. Se abrirá una incidencia para seguimiento."
                    else -> "Resultado previsto: Crítica. Requiere atención prioritaria y seguimiento."
                },
                tone = when (estimatedResult) {
                    SafetyRules.COMPLIANT -> Tone.SUCCESS
                    SafetyRules.OBSERVED -> Tone.WARNING
                    else -> Tone.DANGER
                }
            )
            OutlinedTextField(
                value = draft.observation,
                onValueChange = { value -> onDraft { it.copy(observation = value) } },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Observación o riesgo detectado") },
                supportingText = { Text("Obligatoria cuando el resultado no es conforme.") },
                enabled = !busy,
                minLines = 2
            )
            OutlinedTextField(
                value = draft.correctiveAction,
                onValueChange = { value -> onDraft { it.copy(correctiveAction = value) } },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Acción preventiva inicial (opcional)") },
                enabled = !busy,
                minLines = 2
            )
            SafetyPhotoCapture(path = photoPath, enabled = !busy, onPhoto = onPhoto)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onClose, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text("Cancelar")
                }
                Button(onClick = onSave, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text("Registrar revisión")
                }
            }
        }
    }
}

@Composable
private fun Selector(
    title: String,
    selected: String,
    options: List<String>,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    enabled = enabled,
                    label = { Text(option) }
                )
            }
        }
    }
}

@Composable
private fun EppOption(label: String, checked: Boolean, enabled: Boolean, onChecked: (Boolean) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = checked, onCheckedChange = onChecked, enabled = enabled)
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SafetyInspectionCard(inspection: SafetyInspection, onClick: () -> Unit) {
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        inspection.workerName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${inspection.area} · ${formatDate(inspection.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusBadge(statusLabel(inspection.caseStatus), inspection.caseStatus == SafetyRules.OPEN)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusBadge(resultLabel(inspection.result), inspection.result == SafetyRules.OBSERVED)
                StatusBadge("Riesgo ${inspection.riskLevel}", inspection.riskLevel != "BAJO")
            }
            if (inspection.observation.isNotBlank()) {
                Text(inspection.observation, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(
                "Inspector: ${inspection.inspectorName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SafetyDetailSheet(
    inspection: SafetyInspection,
    events: List<SafetyEvent>,
    actionDraft: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onActionChange: (String) -> Unit,
    onMove: (String) -> Unit,
    onShowEvidence: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(inspection.workerName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "${inspection.area} · Inspeccionado por ${inspection.inspectorName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusBadge(resultLabel(inspection.result), inspection.result == SafetyRules.OBSERVED)
                StatusBadge(statusLabel(inspection.caseStatus), inspection.caseStatus == SafetyRules.OPEN)
            }
            EppSummary(inspection.checklist)
            if (inspection.observation.isNotBlank()) DetailText("Observación", inspection.observation)
            if (inspection.correctiveAction.isNotBlank()) DetailText("Acción registrada", inspection.correctiveAction)
            if (inspection.evidencePath.isNotBlank()) {
                OutlinedButton(onClick = onShowEvidence, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Ver evidencia fotográfica")
                }
            }
            if (inspection.caseStatus in setOf(SafetyRules.OPEN, SafetyRules.IN_PROGRESS)) {
                HorizontalDivider()
                Text("Seguimiento de incidencia", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = actionDraft,
                    onValueChange = onActionChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Acción correctiva o avance") },
                    supportingText = { Text("Quedará registrado con tu usuario y fecha.") },
                    enabled = !busy,
                    minLines = 2
                )
                if (inspection.caseStatus == SafetyRules.OPEN) {
                    OutlinedButton(
                        onClick = { onMove(SafetyRules.IN_PROGRESS) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Marcar en proceso") }
                }
                Button(
                    onClick = { onMove(SafetyRules.RESOLVED) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Resolver incidencia") }
            }
            HorizontalDivider()
            Text("Historial trazable", style = MaterialTheme.typography.titleMedium)
            if (busy && events.isEmpty()) CircularProgressIndicator()
            if (!busy && events.isEmpty()) {
                Text("Aún no hay eventos disponibles.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            events.forEach { event -> SafetyEventRow(event) }
        }
    }
}

@Composable
private fun EppSummary(checklist: EppChecklist) {
    val items = buildList {
        add("Casco" to checklist.helmet)
        add("Lentes" to checklist.glasses)
        add("Guantes" to checklist.gloves)
        add("Botas" to checklist.boots)
        add("Chaleco" to checklist.vest)
        if (checklist.requiresHarness) add("Arnés" to checklist.harness)
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Elementos revisados", style = MaterialTheme.typography.labelLarge)
            items.forEach { (label, checked) ->
                Text("${if (checked) "✓" else "✕"} $label", color = if (checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun DetailText(label: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SafetyEventRow(event: SafetyEvent) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(event.type.replace('_', ' '), style = MaterialTheme.typography.labelLarge)
            Text(
                if (event.fromStatus.isBlank()) statusLabel(event.toStatus)
                else "${statusLabel(event.fromStatus)} → ${statusLabel(event.toStatus)}",
                style = MaterialTheme.typography.bodySmall
            )
            if (event.note.isNotBlank()) Text(event.note, style = MaterialTheme.typography.bodySmall)
            Text(
                "${event.actorName} · ${formatDate(event.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun statusLabel(value: String) = when (value) {
    SafetyUiState.ALL_CASES -> "Todas"
    SafetyRules.OPEN -> "Abierta"
    SafetyRules.IN_PROGRESS -> "En proceso"
    SafetyRules.RESOLVED -> "Resuelta"
    SafetyRules.CLOSED -> "Cerrada"
    else -> value.lowercase().replaceFirstChar { it.titlecase() }
}

private fun resultLabel(value: String) = when (value) {
    SafetyRules.COMPLIANT -> "Conforme"
    SafetyRules.OBSERVED -> "Observada"
    SafetyRules.CRITICAL -> "Crítica"
    else -> value.lowercase().replaceFirstChar { it.titlecase() }
}
