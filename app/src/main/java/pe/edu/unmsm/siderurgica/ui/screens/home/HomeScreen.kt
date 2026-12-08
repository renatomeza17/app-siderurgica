package pe.edu.unmsm.siderurgica.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import pe.edu.unmsm.siderurgica.domain.model.RecordStatus
import pe.edu.unmsm.siderurgica.domain.model.Role
import pe.edu.unmsm.siderurgica.ui.screens.auth.SessionState
import pe.edu.unmsm.siderurgica.ui.common.*

@Composable fun HomeScreen(session: SessionState, navigate: (String) -> Unit, vm: HomeViewModel = koinViewModel()) {
    val profile = session.profile ?: return
    val data by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(profile.uid, profile.role, profile.active) { vm.refresh(profile) }
    Page("Hola, ${profile.displayName}", "Este es el resumen de tu operación.") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusBadge(profile.role.name.lowercase().replaceFirstChar { it.uppercase() })
            StatusBadge(if (profile.active) "Cuenta activa" else "Acceso suspendido")
        }
        if (!profile.active) Notice("Tu acceso está deshabilitado. Contacta al administrador.", Tone.DANGER)
        else if (profile.role == Role.PENDIENTE) Notice("Tu cuenta está registrada. El administrador debe asignarte un rol empresarial.", Tone.WARNING)
        BusyBar(data.busy)
        Notice(data.message)
        Notice(session.message)

        if (profile.canSell) QuotesHero(
            amount = data.quotes?.let { money(it.sumOf { q -> q.totalCents }) } ?: "—",
            caption = data.quotes?.let { "${plural(it.size, "cotización", "cotizaciones")} en la última consulta" } ?: "Actualiza para consultar los importes",
        ) { navigate("quotes") }

        val critical = data.products?.count { it.stock <= it.minimumStock }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val pending = data.quotes?.count { it.status == RecordStatus.PENDING }
            if (profile.canSell) MetricTile("Cotizaciones", pending?.toString() ?: "—",
                "Pendientes de respuesta", Icons.Default.ShoppingCart, Modifier.weight(1f),
                if (pending != null && pending > 0) Tone.WARNING else Tone.INFO) { navigate("quotes") }
            if (profile.canReadProducts) MetricTile("Productos", data.products?.size?.toString() ?: "—",
                if (critical != null && critical > 0) "$critical con stock crítico" else "En catálogo",
                Icons.Default.List, Modifier.weight(1f), if (critical != null && critical > 0) Tone.DANGER else Tone.SUCCESS) { navigate("products") }
        }
        if (critical != null && critical > 0) Notice("$critical productos están en o por debajo del stock mínimo. Revisa la disponibilidad.", Tone.WARNING)

        if (profile.canSell || profile.canViewDispatch) {
            SectionTitle("Comercial")
            if (profile.canSell) {
                ActionCard("Cotizar y vender", "Prepara y consulta cotizaciones", Icons.Default.ShoppingCart) { navigate("quotes") }
                ActionCard("Pedidos", "Aprueba y confirma disponibilidad", Icons.Default.List) { navigate("orders") }
                ActionCard("Ventas", "Consulta las ventas generadas", Icons.Default.Done) { navigate("sales") }
            }
            if (profile.canViewDispatch) ActionCard("Despachos",
                if (profile.canDispatch) "Registra salidas y entregas con GPS y evidencia" else "Consulta y prepara los despachos de tus ventas",
                Icons.Default.Place) { navigate("dispatch") }
        }
        if (profile.canReadProducts || profile.canManageProducts) {
            SectionTitle("Inventario y abastecimiento")
            if (profile.canReadProducts) ActionCard("Consultar inventario", "Productos, disponibilidad y precio", Icons.Default.List) { navigate("products") }
            if (profile.canManageProducts) {
                ActionCard("Abastecimiento", "Proveedores, presupuesto y recepción", Icons.Default.Build) { navigate("purchases") }
                ActionCard("Capturar documento", "Fotografía, OCR y códigos", Icons.Default.Create) { navigate("documents") }
            }
        }
        if (profile.canMarkAttendance) {
            SectionTitle("Personal")
            ActionCard("Asistencia",
                if (profile.canManageAttendance) "Marcaciones del personal, faltas e incidencias" else "Marca tu ingreso y salida",
                Icons.Default.CheckCircle) { navigate("attendance") }
        }
        SectionTitle("General")
        ActionCard("Borradores y sincronización", "Revisa los envíos locales de esta cuenta", Icons.Default.Refresh) { navigate("drafts") }
        ActionCard("Tu cuenta", "Perfil y permisos de acceso", Icons.Default.AccountCircle) { navigate("more") }

        OutlinedButton(onClick = { vm.refresh(profile) }, enabled = !data.busy, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Actualizar resumen")
        }
        Text("Los indicadores corresponden a datos consultados en Firebase. No representan ventas facturadas.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun QuotesHero(amount: String, caption: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Card(onClick = onClick, shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = c.primary)) {
        Column(Modifier.fillMaxWidth()
            .background(Brush.linearGradient(listOf(c.primary, Color(0xFF0E3445))))
            .padding(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PROPUESTAS COMERCIALES", style = MaterialTheme.typography.labelMedium, color = c.onPrimary.copy(alpha = .85f), modifier = Modifier.weight(1f))
                Icon(Icons.Default.KeyboardArrowRight, null, tint = c.onPrimary)
            }
            Text(amount, style = MaterialTheme.typography.headlineLarge, color = c.onPrimary)
            Text(caption, style = MaterialTheme.typography.bodyMedium, color = c.onPrimary.copy(alpha = .85f))
        }
    }
}
