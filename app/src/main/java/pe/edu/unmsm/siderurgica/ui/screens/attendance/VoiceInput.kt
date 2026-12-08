package pe.edu.unmsm.siderurgica.ui.screens.attendance

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/**
 * HU11 · Recurso móvil: micrófono con reconocimiento de voz.
 * Abre el reconocedor de Android en español; él pide y usa el micrófono, así que la app no necesita RECORD_AUDIO.
 */
@Composable fun VoiceInputButton(enabled: Boolean, onText: (String) -> Unit, onError: (String) -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK)
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
    }
    OutlinedButton(enabled = enabled, onClick = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-PE")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Dicta la observación")
        try { launcher.launch(intent) }
        catch (e: ActivityNotFoundException) { onError("Este teléfono no tiene reconocimiento de voz. Escribe la observación.") }
    }) { Text("Dictar con el micrófono") }
}
