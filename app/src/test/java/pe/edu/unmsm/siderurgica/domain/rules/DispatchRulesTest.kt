package pe.edu.unmsm.siderurgica.domain.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DispatchRulesTest {
    private val now = 1_800_000_000_000L
    private val id = "0b8f1c52-3a4e-4d1f-9a7b-6c2d5e8f9a10"

    @Test fun `state machine only moves forward one step`() {
        assertTrue(DispatchRules.canMove("PENDIENTE", "EN_RUTA"))
        assertTrue(DispatchRules.canMove("EN_RUTA", "ENTREGADO"))
        assertFalse(DispatchRules.canMove("PENDIENTE", "ENTREGADO"))
        assertFalse(DispatchRules.canMove("EN_RUTA", "PENDIENTE"))
        assertFalse(DispatchRules.canMove("ENTREGADO", "EN_RUTA"))
        assertFalse(DispatchRules.canMove("ENTREGADO", "ENTREGADO"))
    }

    @Test fun `departure requires pending status and a receipt`() {
        DispatchRules.start("PENDIENTE", "BOLETA")
        DispatchRules.start("PENDIENTE", "FACTURA")
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.start("PENDIENTE", "") }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.start("EN_RUTA", "BOLETA") }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.start("ENTREGADO", "BOLETA") }
    }

    @Test fun `delivery requires a dispatch on route`() {
        DispatchRules.deliver("EN_RUTA")
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.deliver("PENDIENTE") }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.deliver("ENTREGADO") }
    }

    @Test fun `valid coordinates pass and boundaries are inclusive`() {
        DispatchRules.location(-12.0464, -77.0428, 12.0, now - 1_000, now)
        DispatchRules.location(90.0, 180.0, 0.0, now, now)
        DispatchRules.location(-90.0, -180.0, 100_000.0, now, now)
    }

    @Test fun `out of range or missing coordinates are rejected`() {
        for ((lat, lng) in listOf(90.1 to 0.5, -90.1 to 0.5, 1.0 to 180.1, 1.0 to -180.1, Double.NaN to 1.0, 1.0 to Double.POSITIVE_INFINITY, 0.0 to 0.0))
            assertThrows("$lat,$lng", IllegalArgumentException::class.java) { DispatchRules.location(lat, lng, 5.0, now, now) }
    }

    @Test fun `accuracy and capture time are validated`() {
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.location(-12.0, -77.0, -1.0, now, now) }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.location(-12.0, -77.0, 100_001.0, now, now) }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.location(-12.0, -77.0, 5.0, 0, now) }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.location(-12.0, -77.0, 5.0, now + 6 * 60 * 1000, now) }
        // Una posición capturada sin internet puede ser antigua al sincronizar: es válida.
        DispatchRules.location(-12.0, -77.0, 5.0, now - 3 * 24 * 3_600_000L, now)
        DispatchRules.location(-12.0, -77.0, 5.0, now + 60_000, now)
    }

    @Test fun `receiver is trimmed and limited to 2 to 120 characters`() {
        assertEquals("Ana Pérez", DispatchRules.receiver("  Ana Pérez  "))
        DispatchRules.receiver("Al")
        DispatchRules.receiver("a".repeat(120))
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.receiver("") }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.receiver("  A ") }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.receiver("a".repeat(121)) }
    }

    @Test fun `delivery needs photo or signature with a file`() {
        DispatchRules.evidence("FOTO", true)
        DispatchRules.evidence("FIRMA", true)
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.evidence("FOTO", false) }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.evidence("", true) }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.evidence("VIDEO", true) }
    }

    @Test fun `sale id must look like a generated identifier`() {
        DispatchRules.target(id)
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.target("../x") }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.target("") }
        assertThrows(IllegalArgumentException::class.java) { DispatchRules.target(id + "x") }
    }
}
