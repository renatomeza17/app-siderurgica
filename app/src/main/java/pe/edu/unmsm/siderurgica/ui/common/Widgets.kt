package pe.edu.unmsm.siderurgica.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pe.edu.unmsm.siderurgica.ui.theme.LocalStatusPalette
import java.text.NumberFormat
import java.util.Locale

// ---------- Tonos semánticos ----------

enum class Tone { NEUTRAL, INFO, SUCCESS, WARNING, DANGER }

/** Colores (fondo, contenido) para un tono. */
@Composable fun toneColors(tone: Tone): Pair<Color, Color> {
    val s = LocalStatusPalette.current
    val c = MaterialTheme.colorScheme
    return when (tone) {
        Tone.NEUTRAL -> c.surfaceContainerHigh to c.onSurfaceVariant
        Tone.INFO -> c.primaryContainer to c.onPrimaryContainer
        Tone.SUCCESS -> s.successContainer to s.onSuccess
        Tone.WARNING -> s.warningContainer to s.onWarning
        Tone.DANGER -> s.dangerContainer to s.onDanger
    }
}

/** Deduce el tono a partir del texto visible de un estado ("Rechazada", "Pendiente de validación", ...). */
fun toneFor(status: String): Tone {
    val t = status.lowercase()
    return when {
        listOf("rechaz", "agotad", "cancel", "suspend", "error", "anulad").any { it in t } -> Tone.DANGER
        listOf("pendiente", "esperando", "por aprobar", "por recibir", "bajo", "próximamente", "borrador", "en ruta", "en_ruta").any { it in t } -> Tone.WARNING
        listOf("acept", "validad", "aprobad", "confirmad", "recibid", "registrad", "creado", "activa", "normal", "entregad", "enviado", "facturad").any { it in t } -> Tone.SUCCESS
        else -> Tone.NEUTRAL
    }
}

// ---------- Estructura de página ----------

@Composable fun Page(title: String, subtitle: String = "", content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 6.dp))
}

/** Barra de progreso fina que no desplaza el contenido cuando no hay carga. */
@Composable fun BusyBar(busy: Boolean) {
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
}

// ---------- Avisos y estados ----------

@Composable fun Notice(message: String, tone: Tone = Tone.INFO) {
    if (message.isBlank()) return
    val (bg, fg) = toneColors(tone)
    val icon = when (tone) {
        Tone.SUCCESS -> Icons.Default.CheckCircle
        Tone.WARNING, Tone.DANGER -> Icons.Default.Warning
        else -> Icons.Default.Info
    }
    Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, Modifier.size(20.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Etiqueta de estado con color según su significado. `warning = true` fuerza el tono de advertencia. */
@Composable fun StatusBadge(text: String, warning: Boolean = false) {
    val tone = if (warning) Tone.WARNING else toneFor(text)
    val (bg, fg) = toneColors(tone)
    Surface(shape = RoundedCornerShape(50), color = bg, contentColor = fg) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(6.dp).background(fg, CircleShape))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable fun EmptyCard(title: String, description: String, icon: ImageVector = Icons.Default.Search) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(28.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(icon, null, Modifier.padding(12.dp).size(26.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

// ---------- Entradas ----------

@Composable fun SearchField(value: String, onValueChange: (String) -> Unit, label: String) {
    OutlinedTextField(value, onValueChange, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text(label) }, shape = MaterialTheme.shapes.extraLarge,
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = { if (value.isNotEmpty()) IconButton(onClick = { onValueChange("") }) { Icon(Icons.Default.Clear, "Limpiar búsqueda") } },
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant))
}

@Composable fun PasswordField(value: String, onChange: (String) -> Unit, label: String = "Contraseña", enabled: Boolean = true) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        enabled = enabled, shape = MaterialTheme.shapes.medium,
        leadingIcon = { Icon(Icons.Default.Lock, null) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Ocultar" else "Ver") } })
}

// ---------- Tarjetas ----------

@Composable fun BrandBanner() {
    val c = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = c.primary) {
        Column(Modifier.fillMaxWidth()
            .background(Brush.linearGradient(listOf(c.primary, Color(0xFF0E3445), c.primary.copy(alpha = .85f))))
            .padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = MaterialTheme.shapes.medium, color = c.onPrimary.copy(alpha = .15f)) {
                    Text("SP", Modifier.padding(horizontal = 12.dp, vertical = 10.dp), color = c.onPrimary, fontWeight = FontWeight.Black)
                }
                Text("SIDERÚRGICA PERÚ", color = c.onPrimary, style = MaterialTheme.typography.labelLarge, letterSpacing = androidx.compose.ui.unit.TextUnit(1.5f, androidx.compose.ui.unit.TextUnitType.Sp))
            }
            Text("Tu operación,\nsiempre a mano.", style = MaterialTheme.typography.headlineLarge, color = c.onPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Ventas", "Inventario", "Abastecimiento").forEach {
                    Surface(shape = RoundedCornerShape(50), color = c.onPrimary.copy(alpha = .12f), contentColor = c.onPrimary) {
                        Text(it, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable fun ActionCard(title: String, description: String, icon: ImageVector, pending: Boolean = false, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                Icon(icon, null, Modifier.padding(11.dp).size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (pending) StatusBadge("Próximamente", true)
            }
            Icon(Icons.Default.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Tarjeta de listado: título + estado arriba, detalle al medio, importe destacado y metadatos abajo.
 * Se usa en cotizaciones, pedidos, ventas y compras.
 */
@Composable fun ListCard(title: String, status: String, supporting: String, amount: String, meta: String, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                StatusBadge(status)
            }
            if (supporting.isNotBlank()) Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(amount, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Indicador numérico compacto (inicio, resúmenes). */
@Composable fun MetricTile(title: String, value: String, caption: String, icon: ImageVector, modifier: Modifier = Modifier, tone: Tone = Tone.INFO, onClick: () -> Unit) {
    val (bg, fg) = toneColors(tone)
    ElevatedCard(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(shape = MaterialTheme.shapes.small, color = bg, contentColor = fg) { Icon(icon, null, Modifier.padding(7.dp).size(18.dp)) }
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

fun money(cents: Long): String = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-PE"))
    .format(java.math.BigDecimal.valueOf(cents, 2))

/** Fecha y hora en formato peruano (17/10/26 00:21), independiente del idioma del teléfono. */
fun formatDate(millis: Long, empty: String = "Sin fecha disponible"): String =
    if (millis <= 0) empty
    else java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT, Locale.forLanguageTag("es-PE"))
        .format(java.util.Date(millis))

/** "1 registro" / "3 registros". */
fun plural(count: Int, singular: String, plural: String = singular + "s") = "$count ${if (count == 1) singular else plural}"

@Composable fun ConfirmButton(label: String, description: String, enabled: Boolean = true, confirm: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(label) }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text(label) }, text = { Text(description) },
        confirmButton = { Button(onClick = { open = false; confirm() }, enabled = enabled) { Text("Confirmar") } },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancelar") } })
}
