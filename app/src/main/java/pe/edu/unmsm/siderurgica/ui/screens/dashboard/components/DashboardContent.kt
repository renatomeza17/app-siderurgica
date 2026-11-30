package pe.edu.unmsm.siderurgica.ui.screens.dashboard.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pe.edu.unmsm.siderurgica.ui.common.EmptyCard
import pe.edu.unmsm.siderurgica.ui.common.money
import pe.edu.unmsm.siderurgica.ui.screens.dashboard.DashboardMetrics
import pe.edu.unmsm.siderurgica.ui.theme.LocalDashboardPalette

@Composable
fun ExecutiveDashboard(metrics: DashboardMetrics) {
    val palette = LocalDashboardPalette.current

    Highlight(
        label = "VENTAS CONFIRMADAS",
        value = money(metrics.sales.confirmedCents),
        detail = "${metrics.sales.confirmedCount} ventas en el período",
        accent = palette.chartPrimary
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Metric(
            title = "Compras pendientes",
            value = metrics.purchases.pendingCount.toString(),
            detail = "Por recibir o atender",
            modifier = Modifier.weight(1f),
            accent = palette.warning
        )
        Metric(
            title = "Stock crítico",
            value = metrics.inventory.criticalProducts.toString(),
            detail = "Productos bajo mínimo",
            modifier = Modifier.weight(1f),
            accent = palette.success
        )
    }

    Metric(
        title = "Compras recibidas",
        value = metrics.purchases.receivedCount.toString(),
        detail = money(metrics.purchases.receivedCents),
        modifier = Modifier.fillMaxWidth(),
        accent = palette.purchase
    )

    ChartCard("Evolución de ventas", "Monto confirmado por día") {
        if (metrics.sales.byDay.isEmpty()) {
            EmptyCard("Sin ventas confirmadas", "Aún no hay datos para este período.")
        } else {
            LineChart(metrics.sales.byDay)
        }
    }

    ChartCard("Estado de compras", "Operaciones del período") {
        if (metrics.purchases.statusDistribution.isEmpty()) {
            EmptyCard("Sin compras", "Aún no hay operaciones para este período.")
        } else {
            DonutChart(metrics.purchases.statusDistribution, "compras")
        }
    }

    ChartCard("Productos con menor stock", "Unidades disponibles actualmente") {
        if (metrics.inventory.lowStockProducts.isEmpty()) {
            EmptyCard("Sin inventario", "Aún no existen productos registrados.")
        } else {
            ColumnChart(metrics.inventory.lowStockProducts, currency = false)
        }
    }
}

@Composable
private fun Highlight(label: String, value: String, detail: String, accent: Color) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(MaterialTheme.colorScheme.primaryContainer, accent.copy(alpha = .22f))
                    )
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Metric(title: String, value: String, detail: String, modifier: Modifier, accent: Color) {
    OutlinedCard(modifier = modifier, shape = RoundedCornerShape(18.dp)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Surface(modifier = Modifier.size(9.dp), shape = RoundedCornerShape(50), color = accent) {}
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChartCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}
