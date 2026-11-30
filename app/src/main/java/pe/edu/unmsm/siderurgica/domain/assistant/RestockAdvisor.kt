package pe.edu.unmsm.siderurgica.domain.assistant

import pe.edu.unmsm.siderurgica.domain.model.BusinessRecord
import pe.edu.unmsm.siderurgica.domain.model.Product
import pe.edu.unmsm.siderurgica.domain.model.StockMovement
import kotlin.math.ceil
import kotlin.math.max

enum class RestockPriority(val label: String) { ALTA("Alta"), MEDIA("Media"), BAJA("Baja") }

data class RestockSuggestion(
    val productId: String,
    val productName: String,
    val stock: Long,
    val minimumStock: Long,
    /** Unidades en pedidos APROBADOS que aún no se facturan (el stock se descuenta al confirmar la venta). */
    val committed: Long,
    /** Unidades en órdenes de compra APROBADAS que aún no se reciben. */
    val incoming: Long,
    val dailyDemand: Double,
    val daysOfCoverage: Double?,
    val suggestedQuantity: Long,
    val priority: RestockPriority,
    val reason: String,
)

/**
 * HU13 · Funcionalidad IA 3: recomendaciones de reposición.
 *
 * El cálculo es determinista y auditable (lo explica el asistente; el LLM no inventa cantidades):
 *  - Demanda diaria = unidades vendidas o retiradas (VENTA, SALIDA) en la ventana / días de la ventana.
 *  - Disponible proyectado = stock − comprometido en pedidos aprobados + compras aprobadas en tránsito.
 *  - Punto de reorden = demanda diaria × tiempo de entrega + stock mínimo.
 *  - Objetivo = demanda diaria × (tiempo de entrega + días de cobertura) + stock mínimo.
 *  - Si el disponible proyectado ≤ punto de reorden, se sugiere comprar (objetivo − disponible).
 */
object RestockAdvisor {
    const val WINDOW_DAYS = 30
    const val LEAD_TIME_DAYS = 7
    const val COVERAGE_DAYS = 15
    private const val DAY_MS = 86_400_000L

    fun recommend(
        products: List<Product>,
        movements: List<StockMovement>,
        orders: List<BusinessRecord> = emptyList(),
        purchases: List<BusinessRecord> = emptyList(),
        now: Long = System.currentTimeMillis(),
        windowDays: Int = WINDOW_DAYS,
        leadTimeDays: Int = LEAD_TIME_DAYS,
        coverageDays: Int = COVERAGE_DAYS,
    ): List<RestockSuggestion> {
        require(windowDays > 0 && leadTimeDays >= 0 && coverageDays >= 0)
        val since = now - windowDays * DAY_MS
        val demand = movements.filter { it.type in OUTGOING && it.createdAt >= since }
            .groupBy { it.productId }.mapValues { (_, list) -> list.sumOf { it.quantity } }
        val committed = sumLines(orders.filter { it.status == "APROBADO" })
        val incoming = sumLines(purchases.filter { it.status == "APROBADA" })

        return products.mapNotNull { p ->
            val daily = (demand[p.id] ?: 0L).toDouble() / windowDays
            val reserved = committed[p.id] ?: 0L
            val arriving = incoming[p.id] ?: 0L
            val available = p.stock - reserved + arriving
            val reorderPoint = ceil(daily * leadTimeDays).toLong() + p.minimumStock
            if (available > reorderPoint) return@mapNotNull null
            val target = ceil(daily * (leadTimeDays + coverageDays)).toLong() + p.minimumStock
            val quantity = max(1L, target - available)
            val coverage = if (daily > 0) max(0.0, available / daily) else null
            val priority = when {
                p.stock == 0L || available <= 0 -> RestockPriority.ALTA
                available <= p.minimumStock || (coverage != null && coverage < leadTimeDays) -> RestockPriority.MEDIA
                else -> RestockPriority.BAJA
            }
            RestockSuggestion(p.id, p.name, p.stock, p.minimumStock, reserved, arriving, daily, coverage, quantity, priority,
                reason(p, daily, available, reorderPoint, coverage, reserved, arriving))
        }.sortedWith(compareBy<RestockSuggestion> { it.priority.ordinal }.thenBy { it.daysOfCoverage ?: Double.MAX_VALUE })
    }

    private val OUTGOING = setOf("VENTA", "SALIDA")

    private fun sumLines(records: List<BusinessRecord>): Map<String, Long> =
        records.flatMap { it.lines }.groupBy { it.productId }.mapValues { (_, l) -> l.sumOf { it.quantity } }

    private fun reason(p: Product, daily: Double, available: Long, reorderPoint: Long, coverage: Double?, reserved: Long, arriving: Long) = buildString {
        append(if (p.stock == 0L) "Agotado. " else "Stock ${p.stock} (mínimo ${p.minimumStock}). ")
        if (reserved > 0) append("$reserved comprometidas en pedidos aprobados. ")
        if (arriving > 0) append("$arriving en camino por compras aprobadas. ")
        append("Disponible proyectado $available ≤ punto de reorden $reorderPoint. ")
        append(if (daily > 0) "Demanda ${"%.1f".format(daily)} u/día" + (coverage?.let { ", cobertura ${"%.0f".format(it)} días." } ?: ".")
            else "Sin ventas recientes: se repone solo hasta el mínimo.")
    }
}
