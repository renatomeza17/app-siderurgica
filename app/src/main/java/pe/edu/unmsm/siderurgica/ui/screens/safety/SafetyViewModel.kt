package pe.edu.unmsm.siderurgica.ui.screens.safety

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pe.edu.unmsm.siderurgica.domain.model.EppChecklist
import pe.edu.unmsm.siderurgica.domain.model.SafetyDraft
import pe.edu.unmsm.siderurgica.domain.model.SafetyEvent
import pe.edu.unmsm.siderurgica.domain.model.SafetyInspection
import pe.edu.unmsm.siderurgica.domain.model.SafetySummary
import pe.edu.unmsm.siderurgica.domain.model.UserProfile
import pe.edu.unmsm.siderurgica.domain.repository.SafetyRepository
import pe.edu.unmsm.siderurgica.domain.rules.SafetyRules
import pe.edu.unmsm.siderurgica.ui.common.userMessage

data class SafetyUiState(
    val inspections: List<SafetyInspection> = emptyList(),
    val summary: SafetySummary = SafetySummary(),
    val filter: String = ALL_CASES,
    val formOpen: Boolean = false,
    val draft: SafetyDraft = SafetyDraft(),
    val evidenceLocalPath: String = "",
    val selected: SafetyInspection? = null,
    val events: List<SafetyEvent> = emptyList(),
    val resolutionDraft: String = "",
    val evidencePreviewPath: String = "",
    val busy: Boolean = false,
    val detailBusy: Boolean = false,
    val message: String = ""
) {
    companion object {
        const val ALL_CASES = "TODAS"
    }
}

class SafetyViewModel(private val repository: SafetyRepository) : ViewModel() {
    private val mutable = MutableStateFlow(SafetyUiState())
    val state = mutable.asStateFlow()

    fun refresh() = action {
        val inspections = repository.list()
        mutable.value = mutable.value.copy(
            inspections = inspections,
            summary = summary(inspections)
        )
    }

    fun openForm() {
        if (!mutable.value.busy) mutable.value = mutable.value.copy(
            formOpen = true,
            draft = SafetyDraft(),
            evidenceLocalPath = "",
            message = ""
        )
    }

    fun closeForm() {
        if (!mutable.value.busy) mutable.value = mutable.value.copy(formOpen = false, message = "")
    }

    fun updateDraft(transform: (SafetyDraft) -> SafetyDraft) {
        mutable.value = mutable.value.copy(draft = transform(mutable.value.draft))
    }

    fun updateChecklist(transform: (EppChecklist) -> EppChecklist) = updateDraft { draft ->
        draft.copy(checklist = transform(draft.checklist))
    }

    fun setEvidence(path: String) {
        if (!mutable.value.busy) mutable.value = mutable.value.copy(evidenceLocalPath = path)
    }

    fun save(profile: UserProfile) = action {
        val inspection = repository.create(
            draft = mutable.value.draft,
            inspectorName = profile.displayName,
            evidenceLocalPath = mutable.value.evidenceLocalPath
        )
        val all = listOf(inspection) + repository.list().filterNot { it.id == inspection.id }
        mutable.value = mutable.value.copy(
            inspections = all,
            summary = summary(all),
            formOpen = false,
            draft = SafetyDraft(),
            evidenceLocalPath = "",
            message = if (inspection.caseStatus == SafetyRules.CLOSED) {
                "Checklist conforme registrado y cerrado."
            } else {
                "Incidencia registrada. Quedó abierta para su seguimiento."
            }
        )
    }

    fun setFilter(status: String) {
        mutable.value = mutable.value.copy(filter = status)
    }

    fun select(inspection: SafetyInspection) {
        if (mutable.value.detailBusy) return
        mutable.value = mutable.value.copy(
            selected = inspection,
            events = emptyList(),
            resolutionDraft = inspection.correctiveAction,
            evidencePreviewPath = "",
            detailBusy = true,
            message = ""
        )
        viewModelScope.launch {
            try {
                mutable.value = mutable.value.copy(events = repository.events(inspection.id))
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutable.value = mutable.value.copy(message = userMessage(error))
            } finally {
                mutable.value = mutable.value.copy(detailBusy = false)
            }
        }
    }

    fun dismissDetail() {
        if (!mutable.value.detailBusy) mutable.value = mutable.value.copy(
            selected = null,
            events = emptyList(),
            resolutionDraft = "",
            evidencePreviewPath = ""
        )
    }

    fun updateResolution(value: String) {
        mutable.value = mutable.value.copy(resolutionDraft = value)
    }

    fun moveCase(nextStatus: String, profile: UserProfile) = action {
        val current = mutable.value.selected ?: return@action
        val updated = repository.updateCase(
            inspection = current,
            nextStatus = nextStatus,
            correctiveAction = mutable.value.resolutionDraft,
            actorName = profile.displayName
        )
        val inspections = mutable.value.inspections.map { if (it.id == updated.id) updated else it }
        mutable.value = mutable.value.copy(
            inspections = inspections,
            summary = summary(inspections),
            selected = updated,
            events = repository.events(updated.id),
            resolutionDraft = updated.correctiveAction,
            message = if (nextStatus == SafetyRules.RESOLVED) {
                "Incidencia resuelta y registrada en el historial."
            } else {
                "La incidencia pasó a seguimiento."
            }
        )
    }

    fun loadEvidence() {
        val inspection = mutable.value.selected ?: return
        if (inspection.evidencePath.isBlank() || mutable.value.detailBusy) return
        mutable.value = mutable.value.copy(detailBusy = true, message = "")
        viewModelScope.launch {
            try {
                mutable.value = mutable.value.copy(
                    evidencePreviewPath = repository.downloadEvidence(inspection).absolutePath
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutable.value = mutable.value.copy(message = userMessage(error))
            } finally {
                mutable.value = mutable.value.copy(detailBusy = false)
            }
        }
    }

    fun closeEvidencePreview() {
        mutable.value = mutable.value.copy(evidencePreviewPath = "")
    }

    private fun action(block: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, message = "")
        viewModelScope.launch {
            try {
                block()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutable.value = mutable.value.copy(message = userMessage(error))
            } finally {
                mutable.value = mutable.value.copy(busy = false)
            }
        }
    }

    private fun summary(inspections: List<SafetyInspection>) = SafetySummary(
        total = inspections.size,
        openCases = inspections.count { it.caseStatus in setOf(SafetyRules.OPEN, SafetyRules.IN_PROGRESS) },
        criticalCases = inspections.count { it.result == SafetyRules.CRITICAL && it.caseStatus != SafetyRules.RESOLVED },
        compliant = inspections.count { it.result == SafetyRules.COMPLIANT }
    )
}
