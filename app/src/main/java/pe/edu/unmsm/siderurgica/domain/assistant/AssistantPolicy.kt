package pe.edu.unmsm.siderurgica.domain.assistant

import pe.edu.unmsm.siderurgica.domain.model.Role
import pe.edu.unmsm.siderurgica.domain.model.UserProfile

/**
 * HU13 · Herramientas que el asistente IA puede usar para responder.
 * Cada herramienta consulta datos con los repositorios existentes y la sesión del usuario,
 * por lo que las reglas de Firestore siguen siendo la barrera final.
 */
enum class AssistantTool(val functionName: String, val source: String) {
    STOCK("consultar_stock", "Inventario · productos"),
    COMERCIAL("consultar_comercial", "Gestión comercial · cotizaciones, pedidos y ventas"),
    COMPRAS("consultar_compras", "Abastecimiento · órdenes de compra y presupuesto"),
    PROVEEDORES("consultar_proveedores", "Abastecimiento · proveedores"),
    MOVIMIENTOS("consultar_movimientos", "Inventario · movimientos de stock"),
    PROCEDIMIENTOS("consultar_procedimiento", "Procedimientos internos"),
    REPOSICION("recomendar_reposicion", "IA 3 · recomendación de reposición");

    companion object {
        fun byFunction(name: String): AssistantTool? = entries.firstOrNull { it.functionName == name }
    }
}

/** Mapa de acceso por rol. Ver docs/ROLES_Y_PERMISOS.md, sección 5. */
object AssistantPolicy {
    private val byRole: Map<Role, Set<AssistantTool>> = mapOf(
        Role.ADMIN to AssistantTool.entries.toSet(),
        Role.VENTAS to setOf(AssistantTool.STOCK, AssistantTool.COMERCIAL, AssistantTool.PROCEDIMIENTOS),
        Role.ALMACEN to setOf(AssistantTool.STOCK, AssistantTool.COMPRAS, AssistantTool.PROVEEDORES,
            AssistantTool.MOVIMIENTOS, AssistantTool.PROCEDIMIENTOS, AssistantTool.REPOSICION),
        Role.RRHH to setOf(AssistantTool.PROCEDIMIENTOS),
        Role.PENDIENTE to emptySet(),
    )

    fun canUse(profile: UserProfile): Boolean = toolsFor(profile).isNotEmpty()

    fun toolsFor(profile: UserProfile): Set<AssistantTool> =
        if (!profile.active) emptySet() else byRole[profile.role].orEmpty()

    /** Preguntas sugeridas que se muestran al abrir el chat vacío. */
    fun suggestions(profile: UserProfile): List<String> {
        val tools = toolsFor(profile)
        return buildList {
            if (AssistantTool.STOCK in tools) add("¿Qué productos tienen stock bajo?")
            if (AssistantTool.COMERCIAL in tools) add("¿Qué pedidos están pendientes de aprobación?")
            if (AssistantTool.REPOSICION in tools) add("¿Qué debo reponer esta semana?")
            if (AssistantTool.COMPRAS in tools) add("¿Cuánto presupuesto de compras queda este mes?")
            if (AssistantTool.PROCEDIMIENTOS in tools) add(when {
                AssistantTool.COMPRAS in tools -> "¿Cómo se registra la recepción de una compra?"
                AssistantTool.COMERCIAL in tools -> "¿Cómo se convierte una cotización en pedido?"
                else -> "¿Cómo funciona la sincronización sin conexión?"
            })
        }
    }
}
