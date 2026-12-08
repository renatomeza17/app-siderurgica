package pe.edu.unmsm.siderurgica.ui.screens.safety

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
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import pe.edu.unmsm.siderurgica.data.documents.DispatchImageStore
import pe.edu.unmsm.siderurgica.ui.common.Notice
import pe.edu.unmsm.siderurgica.ui.common.userMessage

/** Captura y reduce la evidencia antes de que el repositorio la suba a Firebase Storage. */
@Composable
internal fun SafetyPhotoCapture(
    path: String,
    enabled: Boolean,
    onPhoto: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var captureUri by rememberSaveable { mutableStateOf("") }
    var preparing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    fun prepare(uri: android.net.Uri) {
        preparing = true
        scope.launch {
            try {
                onPhoto(DispatchImageStore.fromUri(context, uri))
                message = "Foto preparada como evidencia."
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                message = userMessage(error)
            } finally {
                preparing = false
            }
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success && captureUri.isNotBlank()) prepare(android.net.Uri.parse(captureUri))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(::prepare)
    }

    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Evidencia fotográfica", style = MaterialTheme.typography.titleMedium)
            Text(
                "Opcional. Adjunta una foto del EPP, del área o de la condición encontrada.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (path.isNotBlank()) {
                SafetyImage(path, "Evidencia de seguridad")
                TextButton(onClick = { onPhoto("") }, enabled = enabled && !preparing) {
                    Text("Quitar foto")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val file = File(context.cacheDir, "capturas/${java.util.UUID.randomUUID()}.jpg")
                            .apply { parentFile?.mkdirs() }
                        captureUri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.files",
                            file
                        ).toString()
                        runCatching { camera.launch(android.net.Uri.parse(captureUri)) }
                            .onFailure { message = "No se pudo abrir la cámara. Puedes elegir una imagen." }
                    },
                    enabled = enabled && !preparing
                ) {
                    Text(if (path.isBlank()) "Tomar foto" else "Repetir foto")
                }
                TextButton(
                    onClick = { gallery.launch("image/*") },
                    enabled = enabled && !preparing
                ) { Text("Galería") }
            }
            if (preparing) LinearProgressIndicator(Modifier.fillMaxWidth())
            Notice(message)
        }
    }
}

@Composable
internal fun SafetyImage(path: String, description: String) {
    val bitmap = remember(path) {
        android.graphics.BitmapFactory.decodeFile(
            path,
            android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
        )
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = description,
            modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp),
            contentScale = ContentScale.Fit
        )
    }
}
