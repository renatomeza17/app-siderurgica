package pe.edu.unmsm.siderurgica.ui.screens.dashboard

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import pe.edu.unmsm.siderurgica.domain.model.UserProfile
import pe.edu.unmsm.siderurgica.ui.common.Notice
import pe.edu.unmsm.siderurgica.ui.common.Page
import pe.edu.unmsm.siderurgica.ui.screens.dashboard.components.ExecutiveDashboard
import pe.edu.unmsm.siderurgica.ui.screens.dashboard.components.FilterSummary
import pe.edu.unmsm.siderurgica.ui.screens.dashboard.components.PeriodFilterSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    profile: UserProfile,
    vm: DashboardViewModel = koinViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(profile.uid, profile.role, profile.active) {
        vm.refresh(profile)
    }

    Page(
        title = "Resumen gerencial",
        subtitle = "Ventas, compras e inventario para decidir qué atender primero."
    ) {
        FilterSummary(
            filter = state.filter,
            modifier = Modifier.fillMaxWidth(),
            onClick = vm::openFilters
        )

        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        Notice(state.message)
        if (state.offline) {
            Notice("Algunos datos provienen de la última copia guardada en el dispositivo.")
        }

        ExecutiveDashboard(state.metrics)
    }

    if (state.filtersOpen) {
        PeriodFilterSheet(
            state = state,
            onDismiss = vm::closeFilters,
            onShowOptions = vm::showPeriodOptions,
            onHideOptions = vm::hidePeriodOptions,
            onPeriodSelected = vm::updateDraft,
            onReset = vm::resetDraft,
            onApply = vm::applyDraft
        )
    }
}
