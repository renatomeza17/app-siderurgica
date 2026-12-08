package pe.edu.unmsm.siderurgica.domain.repository

import java.io.File
import pe.edu.unmsm.siderurgica.domain.model.SafetyDraft
import pe.edu.unmsm.siderurgica.domain.model.SafetyEvent
import pe.edu.unmsm.siderurgica.domain.model.SafetyInspection

interface SafetyRepository {
    suspend fun list(): List<SafetyInspection>
    suspend fun events(inspectionId: String): List<SafetyEvent>
    suspend fun create(draft: SafetyDraft, inspectorName: String, evidenceLocalPath: String): SafetyInspection
    suspend fun updateCase(
        inspection: SafetyInspection,
        nextStatus: String,
        correctiveAction: String,
        actorName: String
    ): SafetyInspection
    suspend fun downloadEvidence(inspection: SafetyInspection): File
}
