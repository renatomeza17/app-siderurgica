package pe.edu.unmsm.siderurgica.domain.rules

import pe.edu.unmsm.siderurgica.domain.model.EppChecklist
import pe.edu.unmsm.siderurgica.domain.model.SafetyDraft

/** Reglas puras de la HU de seguridad: resultado, riesgo y trazabilidad de incidencias. */
object SafetyRules {
    const val COMPLIANT = "CONFORME"
    const val OBSERVED = "OBSERVADA"
    const val CRITICAL = "CRITICA"

    const val OPEN = "ABIERTA"
    const val IN_PROGRESS = "EN_PROCESO"
    const val RESOLVED = "RESUELTA"
    const val CLOSED = "CERRADA"

    val areas = listOf("ALMACÉN", "CORTE Y SOLDADURA", "CARGA Y DESPACHO", "PATIO", "OFICINA")
    val riskLevels = listOf("BAJO", "MEDIO", "ALTO")

    fun workerName(value: String): String {
        val clean = value.trim()
        require(clean.length in 2..100) { "Escribe el nombre del trabajador (2 a 100 caracteres)." }
        return clean
    }

    fun workerCode(value: String): String {
        val clean = value.trim().uppercase()
        require(clean.length <= 24) { "El código del trabajador no puede superar 24 caracteres." }
        return clean
    }

    fun area(value: String): String {
        require(value in areas) { "Selecciona un área de trabajo válida." }
        return value
    }

    fun risk(value: String): String {
        require(value in riskLevels) { "Selecciona un nivel de riesgo válido." }
        return value
    }

    fun allEpp(checklist: EppChecklist): Boolean =
        checklist.helmet && checklist.glasses && checklist.gloves && checklist.boots &&
            checklist.vest && (!checklist.requiresHarness || checklist.harness)

    fun isCritical(checklist: EppChecklist, riskLevel: String): Boolean =
        !checklist.helmet || !checklist.boots ||
            (checklist.requiresHarness && !checklist.harness) || riskLevel == "ALTO"

    fun result(draft: SafetyDraft): String = when {
        allEpp(draft.checklist) && draft.riskLevel == "BAJO" -> COMPLIANT
        isCritical(draft.checklist, draft.riskLevel) -> CRITICAL
        else -> OBSERVED
    }

    fun initialCaseStatus(result: String): String = if (result == COMPLIANT) CLOSED else OPEN

    fun validate(draft: SafetyDraft): SafetyDraft {
        val clean = draft.copy(
            workerName = workerName(draft.workerName),
            workerCode = workerCode(draft.workerCode),
            area = area(draft.area),
            riskLevel = risk(draft.riskLevel),
            observation = draft.observation.trim(),
            correctiveAction = draft.correctiveAction.trim()
        )
        require(clean.observation.length <= 500) { "La observación no puede superar 500 caracteres." }
        require(clean.correctiveAction.length <= 500) { "La acción correctiva no puede superar 500 caracteres." }
        if (result(clean) != COMPLIANT) {
            require(clean.observation.length >= 5) { "Describe la observación o el riesgo detectado." }
        }
        return clean
    }

    fun correctiveAction(value: String): String {
        val clean = value.trim()
        require(clean.length in 5..500) { "Describe la acción correctiva (5 a 500 caracteres)." }
        return clean
    }

    fun canMove(from: String, to: String): Boolean =
        (from == OPEN && to in setOf(IN_PROGRESS, RESOLVED)) ||
            (from == IN_PROGRESS && to == RESOLVED)
}
