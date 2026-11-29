package pe.edu.unmsm.siderurgica.ui.screens.dispatch

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import pe.edu.unmsm.siderurgica.data.location.LocationProvider
import pe.edu.unmsm.siderurgica.domain.model.*
import pe.edu.unmsm.siderurgica.domain.rules.DispatchRules
import pe.edu.unmsm.siderurgica.ui.common.*
import java.util.Locale
import kotlin.math.roundToInt

internal fun dispatchStatus(status: String) = when (status) {
    DispatchRules.PENDING -> "Pendiente de salida"; DispatchRules.EN_ROUTE -> "En ruta"; DispatchRules.DELIVERED -> "Entregado"; else -> status }
private fun date(time: Long) = if (time <= 0) "Sin fecha disponible" else java.text.DateFormat.getDateTimeInstance().format(java.util.Date(time))
private fun coords(g: GeoStamp) = String.format(Locale.ROOT, "%.5f, %.5f", g.latitude, g.longitude)

/**
 * HU10. ADMIN y ALMACEN registran salida y entrega; VENTAS consulta y prepara el despacho de ventas anteriores.
 * Los datos no incluyen importes, así que ALMACEN nunca ve precios.
 */
@Composable fun DispatchScreen(profile: UserProfile, onSales: () -> Unit, vm: DispatchViewModel = koinViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val location: LocationProvider = koinInject()
    var selectedId by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(DispatchRules.PENDING) }
    var search by rememberSaveable { mutableStateOf("") }
    var seenSaved by rememberSaveable { mutableIntStateOf(state.saved) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    LaunchedEffect(profile.uid, profile.role, profile.active) { vm.refresh(profile.canSell) }
    LaunchedEffect(state.saved) { if (state.saved != seenSaved) { seenSaved = state.saved; selectedId = "" } }
    BackHandler(selectedId.isNotBlank()) { selectedId = ""; vm.clearMessage() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val action = pending; pending = null
        if (result.values.any { it }) action?.invoke()
        else vm.report("Sin permiso de ubicación no se puede registrar la salida ni la entrega. Concédelo en Ajustes del teléfono; los datos que escribiste siguen aquí.")
    }
    fun withLocation(action: () -> Unit) {
        if (location.hasPermission()) action()
        else { pending = action; permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
    }
    val selected = state.dispatches.firstOrNull { it.id == selectedId }
    if (selected != null) Page("Detalle del despacho") {
        OutlinedButton(onClick = { selectedId = ""; vm.clearMessage() }, enabled = !state.busy) { Text("Volver al listado") }
        Notice(state.message)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(onClick = { vm.refresh(profile.canSell) }, enabled = !state.busy) { Text("Actualizar estado") }
        SectionTitle(selected.client)
        Text("RUC: ${selected.ruc.ifBlank { "No indicado" }}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { StatusBadge(dispatchStatus(selected.status)); ReceiptBadge(selected) }
        Text("Venta: ${selected.id}\nCreado: ${date(selected.createdAt)}", style = MaterialTheme.typography.bodySmall)
        SectionTitle("Productos")
        selected.lines.forEach { line -> OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(line.name, style = MaterialTheme.typography.titleMedium); Text("${line.quantity} unidades") } } }
        selected.departure?.let { SectionTitle("Salida"); GeoSummary(it) }
        selected.delivery?.let {
            SectionTitle("Entrega")
            Text("Receptor: ${selected.receiver}\nEvidencia: ${if (selected.evidence == "FIRMA") "Firma" else "Foto"}")
            GeoSummary(it)
        }
        if (!profile.canDispatch) Notice("Almacén o administración registran la salida y la entrega. Ventas adjunta el comprobante y prepara el despacho.")
        else when (selected.status) {
            DispatchRules.PENDING -> {
                if (selected.receiptType.isBlank()) Notice("No se puede registrar la salida: falta validar el comprobante. Ventas debe generar y subir el comprobante de esta venta.")
                ConfirmButton("Registrar salida con GPS", "Se guardará tu ubicación actual y la hora real. Sin internet, se conservan y se envían al reconectar.",
                    !state.busy && selected.receiptType.isNotBlank()) { withLocation { vm.start(selected) } }
            }
            DispatchRules.EN_ROUTE -> DeliveryForm(selected, state.busy) { receiver, kind, path -> withLocation { vm.deliver(selected, receiver, kind, path) } }
            else -> DispatchEvidenceButton(selected.id)
        }
        if (profile.canSell && selected.receiptType.isBlank()) TextButton(onClick = onSales) { Text("Ir a Ventas para subir el comprobante") }
    } else Page("Despachos", if (profile.canDispatch) "Prepara, rastrea y confirma entregas con GPS y evidencia." else "Consulta el estado de los despachos y prepara los de ventas anteriores.") {
        Notice(state.message)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(onClick = { vm.refresh(profile.canSell) }, enabled = !state.busy) { Text("Actualizar listado") }
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Buscar cliente, RUC o producto") }, singleLine = true)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Todos", DispatchRules.PENDING, DispatchRules.EN_ROUTE, DispatchRules.DELIVERED).forEach { f ->
                FilterChip(filter == f, { filter = f }, label = { Text(if (f == "Todos") f else dispatchStatus(f)) }) } }
        val items = state.dispatches.filter { d -> (filter == "Todos" || d.status == filter) &&
            (d.client.contains(search, true) || d.ruc.contains(search) || d.id.contains(search, true) || d.lines.any { it.name.contains(search, true) }) }
        Text("${items.size} despachos")
        if (items.isEmpty() && !state.busy) EmptyCard("Sin despachos", "Cada venta confirmada genera su despacho. Cambia el filtro o actualiza el listado.")
        items.forEach { d -> OutlinedCard(onClick = { selectedId = d.id; vm.clearMessage() }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(d.client, style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { StatusBadge(dispatchStatus(d.status)); ReceiptBadge(d) }
                Text(d.lines.joinToString(" · ") { "${it.name} × ${it.quantity}" })
                Text("${d.id.take(12)} · ${date(d.createdAt)}", style = MaterialTheme.typography.bodySmall)
                Text("Abrir detalle", color = MaterialTheme.colorScheme.primary)
            } } }
        if (profile.canSell) {
            SectionTitle("Ventas confirmadas sin despacho")
            Text("Son ventas anteriores a este módulo. Prepararlas crea un despacho pendiente; no mueve stock.", style = MaterialTheme.typography.bodySmall)
            if (state.unprepared.isEmpty()) Text("No hay ventas pendientes de preparar.", style = MaterialTheme.typography.bodySmall)
            state.unprepared.forEach { sale -> OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(sale.client, style = MaterialTheme.typography.titleMedium)
                Text(sale.lines.joinToString(" · ") { "${it.name} × ${it.quantity}" })
                Text("${sale.id.take(12)} · ${date(sale.createdAt)}", style = MaterialTheme.typography.bodySmall)
                ConfirmButton("Preparar despacho", "Se creará el despacho PENDIENTE de esta venta, sin importes. Luego sube su comprobante para habilitar la salida.", !state.busy) { vm.prepare(sale) }
            } } }
        }
    }
}

@Composable private fun ReceiptBadge(d: Dispatch) =
    StatusBadge(if (d.receiptType.isBlank()) "Falta comprobante" else "Comprobante ${d.receiptType}", d.receiptType.isBlank())

@Composable private fun GeoSummary(g: GeoStamp) =
    Text("Hora capturada: ${date(g.capturedAt)}\nUbicación: ${coords(g)} (±${g.accuracyMeters.roundToInt()} m)\nRegistrado por: ${g.by}")

@Composable private fun DeliveryForm(dispatch: Dispatch, busy: Boolean, onSubmit: (String, String, String) -> Unit) {
    var receiver by rememberSaveable(dispatch.id) { mutableStateOf("") }
    var kind by rememberSaveable(dispatch.id) { mutableStateOf("FOTO") }
    var photo by rememberSaveable(dispatch.id) { mutableStateOf("") }
    var signature by rememberSaveable(dispatch.id) { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    SectionTitle("Confirmar entrega")
    OutlinedTextField(receiver, { receiver = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Nombre del receptor") }, singleLine = true, enabled = !busy)
    Text("Evidencia (elige una)")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(kind == "FOTO", { kind = "FOTO" }, label = { Text("Foto") })
        FilterChip(kind == "FIRMA", { kind = "FIRMA" }, label = { Text("Firma") })
    }
    if (kind == "FOTO") DispatchPhotoCapture(photo, { photo = it }, { working = it }) else SignaturePad(signature, { signature = it }, { working = it })
    val path = if (kind == "FOTO") photo else signature
    Notice(error)
    Button(onClick = {
        error = runCatching { DispatchRules.receiver(receiver); DispatchRules.evidence(kind, path.isNotBlank()) }.exceptionOrNull()?.message.orEmpty()
        if (error.isBlank()) onSubmit(receiver, kind, path)
    }, enabled = !busy && !working, modifier = Modifier.fillMaxWidth()) { Text("Confirmar entrega con GPS") }
    Text("La entrega y su evidencia se guardan juntas en el teléfono y WorkManager las envía sin duplicados al reconectar.", style = MaterialTheme.typography.bodySmall)
}
