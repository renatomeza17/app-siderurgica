package pe.edu.unmsm.siderurgica.data.assistant

import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.*
import pe.edu.unmsm.siderurgica.BuildConfig
import pe.edu.unmsm.siderurgica.domain.assistant.AssistantPolicy
import pe.edu.unmsm.siderurgica.domain.assistant.AssistantTool
import pe.edu.unmsm.siderurgica.domain.assistant.ProcedureTopic
import pe.edu.unmsm.siderurgica.domain.assistant.RestockSuggestion
import pe.edu.unmsm.siderurgica.domain.model.UserProfile
import java.time.LocalDate

data class AssistantReply(
    val text: String,
    val sources: List<String>,
    val restock: List<RestockSuggestion>,
    /** Conversación completa (incluye llamadas a funciones) para el siguiente turno. */
    val history: List<Content>,
)

/**
 * HU13 · Funcionalidad IA 2: chat con Gemini mediante Firebase AI Logic.
 *
 * Flujo (function calling):
 *  1. Se envía la pregunta junto con las herramientas permitidas para el rol.
 *  2. Si Gemini pide una herramienta, la app la ejecuta con AssistantDataSource (lectura, sesión del usuario).
 *  3. Se devuelve el resultado a Gemini, que redacta la respuesta final en español.
 * Las fuentes que se muestran al usuario se registran aquí, no las inventa el modelo.
 */
class GeminiAssistant(private val data: AssistantDataSource) {
    private companion object {
        const val MAX_TOOL_ROUNDS = 4
        const val MAX_HISTORY = 24
    }
    private val models = mutableMapOf<String, GenerativeModel>()

    suspend fun ask(profile: UserProfile, history: List<Content>, question: String): AssistantReply {
        require(AssistantPolicy.canUse(profile)) { "Tu rol no tiene acceso al asistente." }
        val clean = question.trim()
        require(clean.length in 2..1000) { "Escribe una pregunta de 2 a 1000 caracteres." }
        val model = model(profile)
        val contents = history.takeLast(MAX_HISTORY).dropWhile { it.role != "user" || it.parts.none { p -> p is TextPart } }
            .toMutableList().apply { add(Content("user", listOf(TextPart(clean)))) }
        val sources = linkedSetOf<String>()
        val restock = mutableListOf<RestockSuggestion>()

        repeat(MAX_TOOL_ROUNDS + 1) { round ->
            val response = model.generateContent(contents)
            val answer = response.candidates.firstOrNull()?.content
                ?: error("Gemini no devolvió una respuesta. Reformula la pregunta.")
            contents += answer
            val calls = response.functionCalls
            if (calls.isEmpty() || round == MAX_TOOL_ROUNDS) {
                val text = response.text?.trim().orEmpty().ifBlank { "No encontré información suficiente para responder." }
                return AssistantReply(text, sources.toList(), restock.distinctBy { it.productId }, contents)
            }
            val results = calls.map { call ->
                val result = data.execute(profile, call.name, call.args)
                sources += result.source
                restock += result.restock
                FunctionResponsePart(call.name, result.json, call.id)
            }
            contents += Content("user", results)
        }
        error("No se pudo completar la consulta.")
    }

    private fun model(profile: UserProfile): GenerativeModel {
        val tools = AssistantPolicy.toolsFor(profile)
        val key = "${profile.uid}:${profile.role}:${tools.joinToString { it.name }}"
        return models.getOrPut(key) {
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = BuildConfig.GEMINI_MODEL,
                tools = listOf(Tool.functionDeclarations(tools.map(::declaration))),
                systemInstruction = Content(parts = listOf(TextPart(instructions(profile, tools)))),
            )
        }
    }

    private fun instructions(profile: UserProfile, tools: Set<AssistantTool>) = """
        Eres el asistente interno de la app móvil de Siderúrgica Perú (ventas, inventario y abastecimiento).
        Usuario: ${profile.displayName.ifBlank { profile.email }} · Rol: ${profile.role.name} · Fecha: ${LocalDate.now()}.
        Reglas:
        - Responde siempre en español, breve y claro (máximo 8 líneas o una lista corta).
        - Usa SOLO datos obtenidos con las herramientas. Si no hay herramienta para algo, di que tu rol no tiene acceso o que no tienes esa información. Nunca inventes cifras, productos ni estados.
        - Los montos están en soles (S/). Las cantidades son unidades.
        - No puedes crear, modificar ni eliminar nada. Si el usuario pide un cambio, explica los pasos para hacerlo en la pantalla correspondiente; el cambio requiere su confirmación ahí.
        - Para reposición, usa recomendar_reposicion y explica prioridad, cantidad sugerida y motivo. Aclara que es una sugerencia.
        - Si una herramienta devuelve "error", explícalo al usuario sin detalles técnicos.
        - No respondas temas ajenos a la operación de la empresa.
        Herramientas disponibles para este rol: ${tools.joinToString { it.functionName }}.
    """.trimIndent()

    private fun declaration(tool: AssistantTool): FunctionDeclaration = when (tool) {
        AssistantTool.STOCK -> FunctionDeclaration(tool.functionName,
            "Consulta productos del inventario: nombre, categoría, precio, stock, stock mínimo y estado (NORMAL, BAJO, AGOTADO).",
            mapOf("busqueda" to Schema.string("Texto para filtrar por nombre o categoría."),
                "filtro" to Schema.enumeration(listOf("TODOS", "BAJO", "AGOTADO"), "Filtra por estado del stock.")),
            optionalParameters = listOf("busqueda", "filtro"))
        AssistantTool.COMERCIAL -> FunctionDeclaration(tool.functionName,
            "Consulta cotizaciones, pedidos o ventas con cliente, estado, total, fecha y productos.",
            mapOf("tipo" to Schema.enumeration(listOf("cotizaciones", "pedidos", "ventas"), "Qué registros consultar."),
                "estado" to Schema.string("Estado exacto. Cotizaciones: PENDIENTE, APROBADA, RECHAZADA, CONVERTIDA. Pedidos: PENDIENTE, APROBADO, RECHAZADO, FACTURADO. Ventas: CONFIRMADA."),
                "cliente" to Schema.string("Nombre o RUC del cliente.")),
            optionalParameters = listOf("estado", "cliente"))
        AssistantTool.COMPRAS -> FunctionDeclaration(tool.functionName,
            "Consulta órdenes de compra a proveedores y el presupuesto de compras del período.",
            mapOf("estado" to Schema.enumeration(listOf("PENDIENTE", "APROBADA", "RECHAZADA", "CANCELADA", "RECIBIDA"), "Estado de la orden."),
                "periodo" to Schema.string("Período de presupuesto AAAA-MM. Por defecto el mes actual.")),
            optionalParameters = listOf("estado", "periodo"))
        AssistantTool.PROVEEDORES -> FunctionDeclaration(tool.functionName,
            "Consulta proveedores registrados: RUC, razón social, contacto y teléfono.",
            mapOf("busqueda" to Schema.string("Nombre o RUC del proveedor.")), optionalParameters = listOf("busqueda"))
        AssistantTool.MOVIMIENTOS -> FunctionDeclaration(tool.functionName,
            "Consulta el historial de movimientos de stock (ENTRADA, SALIDA, AJUSTE, VENTA, COMPRA) y totales por tipo.",
            mapOf("producto" to Schema.string("Nombre del producto."),
                "dias" to Schema.integer("Cantidad de días hacia atrás (1 a 365). Por defecto 30.")),
            optionalParameters = listOf("producto", "dias"))
        AssistantTool.PROCEDIMIENTOS -> FunctionDeclaration(tool.functionName,
            "Devuelve los pasos de un procedimiento interno. Sin tema, lista los temas disponibles para el rol.",
            mapOf("tema" to Schema.enumeration(ProcedureTopic.entries.map { it.name }, "Tema del procedimiento.")),
            optionalParameters = listOf("tema"))
        AssistantTool.REPOSICION -> FunctionDeclaration(tool.functionName,
            "Calcula recomendaciones de reposición con stock actual, stock mínimo, demanda de los últimos 30 días, pedidos aprobados y compras en camino.",
            mapOf("producto" to Schema.string("Nombre del producto para filtrar.")), optionalParameters = listOf("producto"))
    }
}
