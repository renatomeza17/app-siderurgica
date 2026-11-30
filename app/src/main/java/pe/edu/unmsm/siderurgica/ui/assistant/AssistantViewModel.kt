package pe.edu.unmsm.siderurgica.ui.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.ai.type.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pe.edu.unmsm.siderurgica.data.assistant.GeminiAssistant
import pe.edu.unmsm.siderurgica.domain.assistant.RestockSuggestion
import pe.edu.unmsm.siderurgica.domain.model.UserProfile
import pe.edu.unmsm.siderurgica.ui.common.userMessage

data class ChatMessage(val fromUser: Boolean, val text: String, val sources: List<String> = emptyList(),
    val restock: List<RestockSuggestion> = emptyList(), val failed: Boolean = false)
data class AssistantState(val messages: List<ChatMessage> = emptyList(), val busy: Boolean = false)

class AssistantViewModel(private val assistant: GeminiAssistant) : ViewModel() {
    private val mutable = MutableStateFlow(AssistantState())
    val state = mutable.asStateFlow()
    private var history: List<Content> = emptyList()
    private var owner: String? = null

    fun send(profile: UserProfile, question: String) {
        val text = question.trim()
        if (text.isEmpty() || mutable.value.busy) return
        if (owner != profile.uid) { clear(); owner = profile.uid }
        mutable.value = AssistantState(mutable.value.messages + ChatMessage(true, text), busy = true)
        viewModelScope.launch {
            val reply = try {
                assistant.ask(profile, history, text).let { r ->
                    history = r.history
                    ChatMessage(false, r.text, r.sources, r.restock)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // Diagnóstico: filtra Logcat por "AsistenteIA" para ver el error completo.
                android.util.Log.e("AsistenteIA", "Fallo al consultar Gemini", e)
                val detail = "\n(Detalle: ${e.javaClass.simpleName}: ${listOfNotNull(e.message, e.cause?.message).joinToString(" | ").take(400)})"
                // El detalle técnico solo se muestra al probar desde Android Studio (debug).
                ChatMessage(false, friendly(e) + if (pe.edu.unmsm.siderurgica.BuildConfig.DEBUG) detail else "", failed = true)
            }
            mutable.value = AssistantState(mutable.value.messages + reply, busy = false)
        }
    }

    fun clear() { history = emptyList(); mutable.value = AssistantState() }

    private fun friendly(e: Exception): String = when {
        e.message.orEmpty().contains("App Check", true) ->
            "Este dispositivo no está autorizado por App Check. Registra su token de depuración en Firebase > App Check."
        e.message.orEmpty().contains("prepayment credits", true) ->
            "Gemini no tiene saldo disponible. Carga créditos en Google AI Studio (Billing del proyecto)."
        else -> when (e) {
            is APINotConfiguredException, is ServiceDisabledException, is InvalidAPIKeyException ->
                "El asistente no está habilitado. Activa Firebase AI Logic (Gemini Developer API) en la consola de Firebase."
            is QuotaExceededException -> "Se alcanzó el límite de consultas a Gemini. Intenta más tarde."
            is PromptBlockedException, is ContentBlockedException -> "La consulta fue bloqueada por los filtros de seguridad. Reformúlala."
            is UnsupportedUserLocationException -> "Gemini no está disponible en tu ubicación actual."
            is FirebaseAIException -> "Gemini no pudo responder en este momento. Intenta nuevamente en unos segundos."
            is IllegalArgumentException, is IllegalStateException -> e.message ?: "No se pudo completar la consulta."
            else -> userMessage(e)
        }
    }
}
