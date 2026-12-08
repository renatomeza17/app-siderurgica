package pe.edu.unmsm.siderurgica.domain.model


data class EppChecklist(
    val helmet: Boolean = false,
    val glasses: Boolean = false,
    val gloves: Boolean = false,
    val boots: Boolean = false,
    val vest: Boolean = false,
    val requiresHarness: Boolean = false,
    val harness: Boolean = false
)


data class SafetyDraft(
    val workerName: String = "",
    val workerCode: String = "",
    val area: String = "ALMACÉN",
    val checklist: EppChecklist = EppChecklist(),
    val riskLevel: String = "BAJO",
    val observation: String = "",
    val correctiveAction: String = ""
)

/** inspecciones_epp/{id}: resultado y seguimiento de una inspección. */
data class SafetyInspection(
    val id: String = "",
    val ownerUid: String = "",
    val inspectorName: String = "",
    val workerName: String = "",
    val workerCode: String = "",
    val area: String = "",
    val checklist: EppChecklist = EppChecklist(),
    val result: String = "",
    val caseStatus: String = "",
    val riskLevel: String = "",
    val observation: String = "",
    val correctiveAction: String = "",
    val evidencePath: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val resolvedAt: Long = 0
)


data class SafetyEvent(
    val id: String = "",
    val type: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val fromStatus: String = "",
    val toStatus: String = "",
    val note: String = "",
    val createdAt: Long = 0
)

data class SafetySummary(
    val total: Int = 0,
    val openCases: Int = 0,
    val criticalCases: Int = 0,
    val compliant: Int = 0
)
