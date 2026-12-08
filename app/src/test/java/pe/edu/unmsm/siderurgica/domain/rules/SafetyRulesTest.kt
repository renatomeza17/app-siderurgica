package pe.edu.unmsm.siderurgica.domain.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.edu.unmsm.siderurgica.domain.model.EppChecklist
import pe.edu.unmsm.siderurgica.domain.model.SafetyDraft

class SafetyRulesTest {
    private val completeEpp = EppChecklist(
        helmet = true,
        glasses = true,
        gloves = true,
        boots = true,
        vest = true
    )

    @Test
    fun `checklist completo y riesgo bajo queda conforme y cerrado`() {
        val draft = SafetyDraft(checklist = completeEpp, riskLevel = "BAJO")

        val result = SafetyRules.result(draft)

        assertEquals(SafetyRules.COMPLIANT, result)
        assertEquals(SafetyRules.CLOSED, SafetyRules.initialCaseStatus(result))
    }

    @Test
    fun `falta de lentes registra observacion para seguimiento`() {
        val draft = SafetyDraft(
            checklist = completeEpp.copy(glasses = false),
            riskLevel = "BAJO"
        )

        assertEquals(SafetyRules.OBSERVED, SafetyRules.result(draft))
        assertEquals(SafetyRules.OPEN, SafetyRules.initialCaseStatus(SafetyRules.result(draft)))
    }

    @Test
    fun `sin casco o con riesgo alto es una incidencia critica`() {
        assertEquals(
            SafetyRules.CRITICAL,
            SafetyRules.result(SafetyDraft(checklist = completeEpp.copy(helmet = false)))
        )
        assertEquals(
            SafetyRules.CRITICAL,
            SafetyRules.result(SafetyDraft(checklist = completeEpp, riskLevel = "ALTO"))
        )
    }

    @Test
    fun `solo se permite avanzar una incidencia abierta o en proceso`() {
        assertTrue(SafetyRules.canMove(SafetyRules.OPEN, SafetyRules.IN_PROGRESS))
        assertTrue(SafetyRules.canMove(SafetyRules.IN_PROGRESS, SafetyRules.RESOLVED))
        assertFalse(SafetyRules.canMove(SafetyRules.RESOLVED, SafetyRules.OPEN))
    }
}
