package pe.edu.unmsm.siderurgica

import org.junit.Assert.*
import org.junit.Test
import pe.edu.unmsm.siderurgica.domain.assistant.*
import pe.edu.unmsm.siderurgica.domain.model.*

class AssistantRulesTest {
    private fun profile(role: Role, active: Boolean = true) = UserProfile("u1", "a@b.pe", "Ana", role, active)
    private val day = 86_400_000L
    private val now = 100 * day

    @Test fun pendingAndInactiveUsersCannotUseAssistant() {
        assertFalse(AssistantPolicy.canUse(profile(Role.PENDIENTE)))
        assertFalse(AssistantPolicy.canUse(profile(Role.ADMIN, active = false)))
        assertTrue(AssistantPolicy.canUse(profile(Role.RRHH)))
    }

    @Test fun toolsFollowRoleMatrix() {
        val ventas = AssistantPolicy.toolsFor(profile(Role.VENTAS))
        assertTrue(AssistantTool.COMERCIAL in ventas)
        assertFalse(AssistantTool.COMPRAS in ventas)
        assertFalse(AssistantTool.REPOSICION in ventas)
        val almacen = AssistantPolicy.toolsFor(profile(Role.ALMACEN))
        assertTrue(AssistantTool.REPOSICION in almacen)
        assertFalse(AssistantTool.COMERCIAL in almacen)
        assertEquals(setOf(AssistantTool.PROCEDIMIENTOS), AssistantPolicy.toolsFor(profile(Role.RRHH)))
        assertEquals(AssistantTool.entries.toSet(), AssistantPolicy.toolsFor(profile(Role.ADMIN)))
    }

    @Test fun proceduresAreFilteredByRole() {
        assertTrue(ProcedureTopic.forRole(Role.VENTAS).none { it == ProcedureTopic.RECEPCION })
        assertTrue(ProcedureTopic.forRole(Role.ALMACEN).none { it == ProcedureTopic.COTIZACION })
        assertTrue(ProcedureTopic.forRole(Role.PENDIENTE).isEmpty())
    }

    @Test fun suggestsRestockWhenDemandExceedsAvailability() {
        val products = listOf(Product("p1", "Varilla 1/2", "Acero", 3000, stock = 20, minimumStock = 10))
        // 60 unidades vendidas en 30 días = 2 u/día. Punto de reorden = 2*7 + 10 = 24 > 20.
        val sales = listOf(StockMovement(productId = "p1", type = "VENTA", quantity = 60, createdAt = now - 5 * day))
        val result = RestockAdvisor.recommend(products, sales, now = now).single()
        // Objetivo = 2*(7+15) + 10 = 54 → sugerido 54 - 20 = 34.
        assertEquals(34L, result.suggestedQuantity)
        assertEquals(RestockPriority.MEDIA, result.priority)
    }

    @Test fun incomingPurchasesAvoidDuplicateSuggestion() {
        val products = listOf(Product("p1", "Varilla", "Acero", 3000, stock = 20, minimumStock = 10))
        val sales = listOf(StockMovement(productId = "p1", type = "VENTA", quantity = 60, createdAt = now - day))
        val purchase = BusinessRecord(status = "APROBADA", lines = listOf(BusinessLine(productId = "p1", quantity = 40)))
        assertTrue(RestockAdvisor.recommend(products, sales, purchases = listOf(purchase), now = now).isEmpty())
    }

    @Test fun ignoresOldMovementsAndFlagsOutOfStock() {
        val products = listOf(Product("p1", "Plancha", "Acero", 9000, stock = 0, minimumStock = 5),
            Product("p2", "Perfil", "Acero", 5000, stock = 50, minimumStock = 5))
        val old = listOf(StockMovement(productId = "p2", type = "VENTA", quantity = 500, createdAt = now - 60 * day))
        val result = RestockAdvisor.recommend(products, old, now = now)
        assertEquals(listOf("p1"), result.map { it.productId })
        assertEquals(RestockPriority.ALTA, result.first().priority)
        assertEquals(5L, result.first().suggestedQuantity)
    }

    @Test fun committedOrdersReduceAvailability() {
        val products = listOf(Product("p1", "Varilla", "Acero", 3000, stock = 30, minimumStock = 10))
        val order = BusinessRecord(status = "APROBADO", lines = listOf(BusinessLine(productId = "p1", quantity = 25)))
        val result = RestockAdvisor.recommend(products, emptyList(), orders = listOf(order), now = now).single()
        assertEquals(25L, result.committed)
        assertEquals(RestockPriority.MEDIA, result.priority)
    }
}
