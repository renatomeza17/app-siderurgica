package pe.edu.unmsm.siderurgica.ui.screens.dashboard.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pe.edu.unmsm.siderurgica.ui.screens.dashboard.DashboardFilter
import pe.edu.unmsm.siderurgica.ui.screens.dashboard.DashboardPeriod
import pe.edu.unmsm.siderurgica.ui.screens.dashboard.DashboardUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodFilterSheet(
    state: DashboardUiState,
    onDismiss: () -> Unit,
    onShowOptions: () -> Unit,
    onHideOptions: () -> Unit,
    onPeriodSelected: (DashboardPeriod) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)
        ) {
            Text("Período de análisis", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = "El período se aplica a ventas y compras. El inventario muestra el stock actual.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box {
                OutlinedButton(onClick = onShowOptions, modifier = Modifier.fillMaxWidth()) {
                    Text(periodText(state.draftFilter.period))
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Abrir períodos")
                }
                DropdownMenu(expanded = state.periodMenuOpen, onDismissRequest = onHideOptions) {
                    DashboardPeriod.entries.forEach { period ->
                        DropdownMenuItem(
                            text = { Text(periodText(period)) },
                            onClick = { onPeriodSelected(period) }
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                    Text("Restablecer")
                }
                Spacer(Modifier.width(12.dp))
                Button(onClick = onApply, modifier = Modifier.weight(1f)) {
                    Text("Aplicar")
                }
            }
        }
    }
}

@Composable
fun FilterSummary(filter: DashboardFilter, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Edit, "Cambiar período", tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Período de análisis", style = MaterialTheme.typography.labelSmall)
                Text(periodText(filter.period), style = MaterialTheme.typography.bodySmall)
            }
            Text("Cambiar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

fun periodText(period: DashboardPeriod): String = when (period) {
    DashboardPeriod.ALL -> "Todo el historial"
    DashboardPeriod.LAST_30 -> "Últimos 30 días"
    DashboardPeriod.LAST_7 -> "Últimos 7 días"
}
