package pe.edu.unmsm.siderurgica.ui.screens.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pe.edu.unmsm.siderurgica.domain.model.BusinessRecord
import pe.edu.unmsm.siderurgica.domain.model.Product
import pe.edu.unmsm.siderurgica.domain.model.UserProfile
import pe.edu.unmsm.siderurgica.domain.repository.BusinessRepository
import pe.edu.unmsm.siderurgica.domain.repository.CommerceRepository
import pe.edu.unmsm.siderurgica.ui.common.userMessage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class DashboardPeriod(val label: String, val days: Long?) {
    ALL("Todo", null),
    LAST_30("30 días", 30),
    LAST_7("7 días", 7)
}

data class DashboardFilter(
    val period: DashboardPeriod = DashboardPeriod.ALL
)

data class SalesMetrics(
    val confirmedCents: Long = 0,
    val confirmedCount: Int = 0,
    val byDay: List<Pair<String, Long>> = emptyList()
)

data class PurchaseMetrics(
    val receivedCents: Long = 0,
    val receivedCount: Int = 0,
    val pendingCount: Int = 0,
    val rejectedCount: Int = 0,
    val statusDistribution: List<Pair<String, Int>> = emptyList()
)

data class InventoryMetrics(
    val criticalProducts: Int = 0,
    val lowStockProducts: List<Pair<String, Long>> = emptyList()
)

data class DashboardMetrics(
    val sales: SalesMetrics = SalesMetrics(),
    val purchases: PurchaseMetrics = PurchaseMetrics(),
    val inventory: InventoryMetrics = InventoryMetrics()
)

data class DashboardUiState(
    val metrics: DashboardMetrics = DashboardMetrics(),
    val filter: DashboardFilter = DashboardFilter(),
    val draftFilter: DashboardFilter = DashboardFilter(),
    val filtersOpen: Boolean = false,
    val periodMenuOpen: Boolean = false,
    val busy: Boolean = false,
    val offline: Boolean = false,
    val message: String = ""
)

private data class DashboardSource(
    val products: List<Product> = emptyList(),
    val sales: List<BusinessRecord> = emptyList(),
    val purchases: List<BusinessRecord> = emptyList()
)

class DashboardViewModel(
    private val commerce: CommerceRepository,
    private val business: BusinessRepository
) : ViewModel() {

    private val mutable = MutableStateFlow(DashboardUiState())
    val state = mutable.asStateFlow()

    private var source = DashboardSource()

    fun refresh(profile: UserProfile) {
        if (mutable.value.busy) return

        mutable.value = mutable.value.copy(busy = true, message = "")

        viewModelScope.launch {
            val errors = mutableListOf<String>()

            suspend fun <T> load(label: String, block: suspend () -> T): T? = try {
                block()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                errors += "$label: ${userMessage(error)}"
                null
            }

            source = DashboardSource(
                products = if (profile.canReadProducts) {
                    load("Inventario") { commerce.products() } ?: emptyList()
                } else emptyList(),
                sales = if (profile.canSell) {
                    load("Ventas") { business.records("sales") } ?: emptyList()
                } else emptyList(),
                purchases = if (profile.canManageProducts) {
                    load("Compras") { business.records("purchases") } ?: emptyList()
                } else emptyList()
            )

            val activeFilter = mutable.value.filter
            mutable.value = mutable.value.copy(
                metrics = metrics(source, activeFilter),
                busy = false,
                offline = errors.isNotEmpty(),
                message = errors.joinToString("\n")
            )
        }
    }

    fun openFilters() {
        mutable.value = mutable.value.copy(
            filtersOpen = true,
            draftFilter = mutable.value.filter,
            periodMenuOpen = false
        )
    }

    fun closeFilters() {
        mutable.value = mutable.value.copy(
            filtersOpen = false,
            periodMenuOpen = false
        )
    }

    fun showPeriodOptions() {
        mutable.value = mutable.value.copy(periodMenuOpen = true)
    }

    fun hidePeriodOptions() {
        mutable.value = mutable.value.copy(periodMenuOpen = false)
    }

    fun updateDraft(period: DashboardPeriod) {
        mutable.value = mutable.value.copy(
            draftFilter = DashboardFilter(period),
            periodMenuOpen = false
        )
    }

    fun resetDraft() {
        mutable.value = mutable.value.copy(
            draftFilter = DashboardFilter(),
            periodMenuOpen = false
        )
    }

    fun applyDraft() {
        val activeFilter = mutable.value.draftFilter
        mutable.value = mutable.value.copy(
            filter = activeFilter,
            metrics = metrics(source, activeFilter),
            filtersOpen = false,
            periodMenuOpen = false
        )
    }

    private fun metrics(data: DashboardSource, filter: DashboardFilter): DashboardMetrics {
        fun isInPeriod(record: BusinessRecord): Boolean {
            val days = filter.period.days ?: return true
            if (record.createdAt <= 0) return false
            return Instant.ofEpochMilli(record.createdAt) >=
                Instant.now().minus(days, ChronoUnit.DAYS)
        }

        fun byDay(records: List<BusinessRecord>): List<Pair<String, Long>> = records
            .filter { it.createdAt > 0 }
            .groupBy {
                Instant.ofEpochMilli(it.createdAt)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
            }
            .toSortedMap()
            .entries
            .toList()
            .takeLast(7)
            .map { (date, items) ->
                date.format(DateTimeFormatter.ofPattern("dd MMM")) to
                    items.sumOf { it.totalCents }
            }

        val confirmedSales = data.sales
            .filter(::isInPeriod)
            .filter { it.status == "CONFIRMADA" }

        val purchases = data.purchases.filter(::isInPeriod)
        val receivedPurchases = purchases.filter { it.status == "RECIBIDA" }

        val purchaseStatuses = listOf(
            "Pendientes" to purchases.count { it.status == "PENDIENTE" },
            "Recibidas" to purchases.count { it.status == "RECIBIDA" },
            "Rechazadas" to purchases.count { it.status == "RECHAZADA" }
        ).filter { it.second > 0 }

        val lowStockProducts = data.products
            .sortedBy { it.stock }
            .take(5)
            .map { it.name to it.stock }

        return DashboardMetrics(
            sales = SalesMetrics(
                confirmedCents = confirmedSales.sumOf { it.totalCents },
                confirmedCount = confirmedSales.size,
                byDay = byDay(confirmedSales)
            ),
            purchases = PurchaseMetrics(
                receivedCents = receivedPurchases.sumOf { it.totalCents },
                receivedCount = receivedPurchases.size,
                pendingCount = purchases.count { it.status == "PENDIENTE" },
                rejectedCount = purchases.count { it.status == "RECHAZADA" },
                statusDistribution = purchaseStatuses
            ),
            inventory = InventoryMetrics(
                criticalProducts = data.products.count { it.stock <= it.minimumStock },
                lowStockProducts = lowStockProducts
            )
        )
    }
}
