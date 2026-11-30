@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package pe.edu.unmsm.siderurgica.ui.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import pe.edu.unmsm.siderurgica.domain.assistant.AssistantPolicy
import pe.edu.unmsm.siderurgica.domain.assistant.RestockPriority
import pe.edu.unmsm.siderurgica.domain.assistant.RestockSuggestion
import pe.edu.unmsm.siderurgica.domain.model.UserProfile
import pe.edu.unmsm.siderurgica.ui.common.StatusBadge

/** HU13 · Globo flotante del asistente IA. Se ubica abajo a la derecha, sobre "Más". */
@Composable fun AssistantBubble(profile: UserProfile, onNavigate: (String) -> Unit, vm: AssistantViewModel = koinViewModel()) {
    if (!AssistantPolicy.canUse(profile)) return
    var open by rememberSaveable { mutableStateOf(false) }
    FloatingActionButton(onClick = { open = true }, shape = RoundedCornerShape(50),
        containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
        Text("IA", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
    if (open) AssistantSheet(profile, vm, onClose = { open = false }, onNavigate = { open = false; onNavigate(it) })
}

@Composable private fun AssistantSheet(profile: UserProfile, vm: AssistantViewModel, onClose: () -> Unit, onNavigate: (String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val list = rememberLazyListState()
    var input by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(state.messages.size, state.busy) {
        val last = state.messages.size + (if (state.busy) 1 else 0)
        if (last > 0) list.animateScrollToItem(last - 1)
    }
    fun send(text: String) { vm.send(profile, text); input = "" }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Asistente IA", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Consulta stock, pedidos y procedimientos", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusBadge(profile.role.name)
                IconButton(onClick = vm::clear, enabled = !state.busy && state.messages.isNotEmpty()) { Icon(Icons.Default.Refresh, "Nueva conversación") }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Cerrar") }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 12.dp)) {
                if (state.messages.isEmpty()) item { Welcome(profile, ::send) }
                items(state.messages) { Bubble(it, onNavigate) }
                if (state.busy) item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Consultando datos…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text("Solo lectura: el asistente no registra ni modifica operaciones.", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { if (it.length <= 1000) input = it }, Modifier.weight(1f),
                    placeholder = { Text("Escribe tu consulta") }, maxLines = 4, shape = RoundedCornerShape(20.dp), enabled = !state.busy)
                IconButton(onClick = { send(input) }, enabled = !state.busy && input.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Enviar")
                }
            }
        }
    }
}

@Composable private fun Welcome(profile: UserProfile, send: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Hola, ${profile.displayName.ifBlank { "equipo" }}. Respondo con los datos que tu rol puede ver e indico la fuente de cada respuesta.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistantPolicy.suggestions(profile).forEach { q -> SuggestionChip(onClick = { send(q) }, label = { Text(q) }) }
        }
    }
}

@Composable private fun Bubble(message: ChatMessage, onNavigate: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = if (message.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(shape = RoundedCornerShape(18.dp, 18.dp, if (message.fromUser) 4.dp else 18.dp, if (message.fromUser) 18.dp else 4.dp),
            color = when { message.fromUser -> colors.primary; message.failed -> colors.errorContainer; else -> colors.surfaceVariant },
            modifier = Modifier.widthIn(max = 320.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(message.text, color = when { message.fromUser -> colors.onPrimary; message.failed -> colors.onErrorContainer; else -> colors.onSurfaceVariant })
                message.restock.take(5).forEach { RestockRow(it) }
                if (message.restock.isNotEmpty()) TextButton(onClick = { onNavigate("purchases") }) { Text("Revisar en Compras") }
                if (message.sources.isNotEmpty()) Text("Fuente: " + message.sources.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable private fun RestockRow(r: RestockSuggestion) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(r.productName, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                StatusBadge("Prioridad ${r.priority.label}", r.priority != RestockPriority.BAJA)
            }
            Text("Sugerido: ${r.suggestedQuantity} u · Stock ${r.stock} / mín. ${r.minimumStock}", style = MaterialTheme.typography.bodySmall)
        }
    }
}
