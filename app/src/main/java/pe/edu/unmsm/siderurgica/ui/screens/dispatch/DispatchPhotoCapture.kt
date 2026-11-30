package pe.edu.unmsm.siderurgica.ui.screens.dispatch

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import pe.edu.unmsm.siderurgica.data.documents.DispatchImageStore
import pe.edu.unmsm.siderurgica.firebase.DispatchEvidenceRepository
import pe.edu.unmsm.siderurgica.ui.common.*
import java.io.File

/** Cámara (o galería) con compresión y orientación; sin OCR. Basada en PurchasePhotoCapture. */
@Composable internal fun DispatchPhotoCapture(path: String, onPhoto: (String) -> Unit, onBusy: (Boolean) -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    var capture by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }; var message by remember { mutableStateOf("") }
    fun prepare(uri: android.net.Uri) { busy = true; onBusy(true); scope.launch {
        try { onPhoto(DispatchImageStore.fromUri(context, uri)); message = "Foto preparada." }
        catch (e: Exception) { if (e is CancellationException) throw e; message = userMessage(e) }
        finally { busy = false; onBusy(false) }
    } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok && capture.isNotBlank()) prepare(android.net.Uri.parse(capture)) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(::prepare) }
    OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Foto de la entrega", style = MaterialTheme.typography.titleMedium)
        Text("Fotografía la mercadería entregada o la guía firmada por el receptor.")
        if (path.isNotBlank()) {
            DispatchImage(path)
            TextButton(onClick = { onPhoto(""); message = "" }, enabled = !busy) { Text("Quitar foto") }
        }
        OutlinedButton(onClick = {
            val file = File(context.cacheDir, "capturas/${java.util.UUID.randomUUID()}.jpg").apply { parentFile?.mkdirs() }
            capture = FileProvider.getUriForFile(context, "${context.packageName}.files", file).toString()
            runCatching { camera.launch(android.net.Uri.parse(capture)) }.onFailure { message = "No se pudo abrir la cámara. Puedes elegir una imagen." }
        }, enabled = !busy) { Text(if (path.isBlank()) "Tomar foto" else "Volver a tomar foto") }
        TextButton(onClick = { gallery.launch("image/*") }, enabled = !busy) { Text("Elegir una imagen") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Notice(message)
    } }
}

@Composable internal fun DispatchImage(path: String) {
    val bitmap = remember(path) { android.graphics.BitmapFactory.decodeFile(path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }) }
    if (bitmap != null) Image(bitmap.asImageBitmap(), "Evidencia de entrega", Modifier.fillMaxWidth().height(200.dp), contentScale = ContentScale.Fit)
}

/** ADMIN/ALMACEN: descarga y muestra la foto o firma confirmada de una entrega. */
@Composable internal fun DispatchEvidenceButton(saleId: String) {
    val repository: DispatchEvidenceRepository = koinInject(); val scope = rememberCoroutineScope()
    var path by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var message by remember { mutableStateOf("") }
    OutlinedButton(onClick = { busy = true; message = ""; scope.launch { try { path = repository.download(saleId).absolutePath }
        catch (e: Exception) { if (e is CancellationException) throw e; message = userMessage(e) } finally { busy = false } } }, enabled = !busy) {
        Text(if (busy) "Buscando evidencia…" else "Consultar foto o firma de la entrega") }
    Notice(message)
    if (path.isNotBlank()) AlertDialog(onDismissRequest = { path = "" }, title = { Text("Evidencia de entrega") },
        text = { DispatchImage(path) }, confirmButton = { TextButton(onClick = { path = "" }) { Text("Cerrar") } })
}
