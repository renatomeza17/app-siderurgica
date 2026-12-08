package pe.edu.unmsm.siderurgica.ui.screens.products

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import pe.edu.unmsm.siderurgica.domain.model.Product
import pe.edu.unmsm.siderurgica.ui.common.*
import pe.edu.unmsm.siderurgica.ui.theme.LocalStatusPalette

@Composable fun ProductScreen(canManage: Boolean, onBack: () -> Unit, vm: ProductViewModel = koinViewModel(), onPurchases: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    var stockFilter by rememberSaveable { mutableStateOf("Todos") }
    var search by rememberSaveable { mutableStateOf("") }
    var form by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var stock by rememberSaveable { mutableStateOf("0") }
    var minimum by rememberSaveable { mutableStateOf("10") }
    LaunchedEffect(state.saved) { if (state.saved) { form = false; name = ""; category = ""; price = ""; vm.dismissSaved() } }
    Page("Productos e inventario", "El stock mostrado corresponde a la última consulta confirmada.") {
        Notice(state.message)
        BusyBar(state.busy)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::refresh, enabled = !state.busy) { Icon(Icons.Default.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Actualizar") }
            if (canManage) OutlinedButton(onClick = onPurchases) { Icon(Icons.Default.ShoppingCart, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Reponer stock") }
        }
        if (canManage) {
            Button(onClick = { form = !form }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Icon(if (form) Icons.Default.Close else Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(if (form) "Cerrar formulario" else "Nuevo producto")
            }
            if (form) ElevatedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Registrar producto", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Producto") }, singleLine = true)
                    OutlinedTextField(category, { category = it }, Modifier.fillMaxWidth(), label = { Text("Categoría") }, singleLine = true)
                    OutlinedTextField(price, { price = it }, Modifier.fillMaxWidth(), label = { Text("Precio de venta sin IGV") }, prefix = { Text("S/ ") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(stock, { stock = it }, Modifier.weight(1f), label = { Text("Stock inicial") }, singleLine = true)
                        OutlinedTextField(minimum, { minimum = it }, Modifier.weight(1f), label = { Text("Stock mínimo") }, singleLine = true)
                    }
                    Button(onClick = { vm.save(name, category, price, stock, minimum) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Registrar producto") }
                }
            }
            Notice("Las compras recibidas suman stock y las ventas confirmadas lo descuentan. No registres otra entrada manual por la misma compra.", Tone.NEUTRAL)
        }
        SearchField(search, { search = it }, "Buscar producto o categoría")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Todos", "Bajo", "Agotado").forEach { f -> FilterChip(stockFilter == f, { stockFilter = f }, label = { Text(f) }) }
        }
        val products = state.products.filter {
            (it.name.contains(search, true) || it.category.contains(search, true)) &&
                when (stockFilter) { "Bajo" -> it.stock > 0 && it.stock <= it.minimumStock; "Agotado" -> it.stock == 0L; else -> true }
        }
        Text(plural(products.size, "producto"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (products.isEmpty() && !state.busy) EmptyCard("Sin productos para mostrar", "Registra un producto o ajusta la búsqueda.", Icons.Default.List)
        products.forEach { ProductCard(it) }
    }
}

@Composable private fun ProductCard(product: Product) {
    val status = LocalStatusPalette.current
    val label = when { product.stock == 0L -> "Agotado"; product.stock <= product.minimumStock -> "Stock bajo"; else -> "Stock normal" }
    val barColor = when { product.stock == 0L -> status.danger; product.stock <= product.minimumStock -> status.warning; else -> status.success }
    // La barra se llena al doble del mínimo: por debajo de la mitad está en zona crítica.
    val target = (product.minimumStock * 2).coerceAtLeast(1)
    val ratio = (product.stock.toFloat() / target).coerceIn(0f, 1f)
    ElevatedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(product.name, style = MaterialTheme.typography.titleMedium)
                    Text(product.category.ifBlank { "Sin categoría" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(money(product.priceCents), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth().height(6.dp), color = barColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${product.stock} unidades · mínimo ${product.minimumStock}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                StatusBadge(label)
            }
        }
    }
}
