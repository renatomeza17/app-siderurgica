package pe.edu.unmsm.siderurgica.data.assistant

import kotlinx.serialization.json.*
import pe.edu.unmsm.siderurgica.domain.assistant.*
import pe.edu.unmsm.siderurgica.domain.model.BusinessRecord
import pe.edu.unmsm.siderurgica.domain.model.UserProfile
import pe.edu.unmsm.siderurgica.domain.repository.BusinessRepository
import pe.edu.unmsm.siderurgica.domain.repository.CommerceRepository
import pe.edu.unmsm.siderurgica.firebase.FirestoreSupplierRepository
import java.time.YearMonth

/** Resultado de una herramienta: datos para Gemini + fuente que se muestra al usuario. */
data class ToolResult(val json: JsonObject, val source: String, val restock: List<RestockSuggestion> = emptyList())

/**
 * HU13 · Ejecuta las herramientas que pide Gemini usando los repositorios existentes.
 * Solo lectura: ninguna herramienta modifica datos. Antes de ejecutar se valida el rol
 * (AssistantPolicy) y Firestore vuelve a validarlo con sus reglas.
 */
class AssistantDataSource(
    private val commerce: CommerceRepository,
    private val business: BusinessRepository,
    private val suppliers: FirestoreSupplierRepository,
) {
    private companion object { const val MAX_ITEMS = 30 }

    suspend fun execute(profile: UserProfile, name: String, args: Map<String, JsonElement>): ToolResult {
        val tool = AssistantTool.byFunction(name)
            ?: return error("Herramienta desconocida: $name", "Asistente")
        if (tool !in AssistantPolicy.toolsFor(profile))
            return error("El rol ${profile.role.name} no tiene acceso a esta información. Indícalo al usuario.", tool.source)
        return try {
            when (tool) {
                AssistantTool.STOCK -> stock(args.text("busqueda"), args.text("filtro"))
                AssistantTool.COMERCIAL -> commercial(args.text("tipo") ?: "pedidos", args.text("estado"), args.text("cliente"))
                AssistantTool.COMPRAS -> purchases(args.text("estado"), args.text("periodo"))
                AssistantTool.PROVEEDORES -> suppliers(args.text("busqueda"))
                AssistantTool.MOVIMIENTOS -> movements(args.text("producto"), args.int("dias") ?: 30)
                AssistantTool.PROCEDIMIENTOS -> procedure(profile, args.text("tema"))
                AssistantTool.REPOSICION -> restock(profile, args.text("producto"))
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error("No se pudo consultar: ${e.message ?: e.javaClass.simpleName}", tool.source) }
    }

    private suspend fun stock(search: String?, filter: String?): ToolResult {
        val all = commerce.products()
        val list = all.filter { search == null || it.name.contains(search, true) || it.category.contains(search, true) }
            .filter { when (filter?.uppercase()) { "BAJO" -> it.stock <= it.minimumStock; "AGOTADO" -> it.stock == 0L; else -> true } }
        return ToolResult(buildJsonObject {
            put("totalCatalogo", all.size); put("coincidencias", list.size)
            putJsonArray("productos") { list.take(MAX_ITEMS).forEach { p -> addJsonObject {
                put("id", p.id); put("nombre", p.name); put("categoria", p.category)
                put("precioSoles", soles(p.priceCents)); put("stock", p.stock); put("stockMinimo", p.minimumStock)
                put("estado", when { p.stock == 0L -> "AGOTADO"; p.stock <= p.minimumStock -> "BAJO"; else -> "NORMAL" })
            } } }
        }, AssistantTool.STOCK.source)
    }

    private suspend fun commercial(type: String, status: String?, client: String?): ToolResult {
        val kind = when (type.lowercase()) { "cotizaciones" -> "quotes"; "ventas" -> "sales"; else -> "orders" }
        val list = business.records(kind)
            .filter { status == null || it.status.equals(status, true) }
            .filter { client == null || it.client.contains(client, true) || it.ruc.contains(client) }
        return ToolResult(records(list, type.lowercase()), "${AssistantTool.COMERCIAL.source.substringBefore(" ·")} · $type")
    }

    private suspend fun purchases(status: String?, period: String?): ToolResult {
        val month = period ?: YearMonth.now().toString()
        val list = business.records("purchases").filter { status == null || it.status.equals(status, true) }
        val budget = runCatching { business.purchaseBudget(month) }.getOrNull()
        val json = records(list, "compras").toMutableMap()
        if (budget != null) json["presupuesto"] = buildJsonObject {
            put("periodo", budget.period); put("totalSoles", soles(budget.totalCents)); put("reservadoSoles", soles(budget.reservedCents))
            put("gastadoSoles", soles(budget.spentCents)); put("disponibleSoles", soles(budget.availableCents))
        }
        return ToolResult(JsonObject(json), AssistantTool.COMPRAS.source)
    }

    private suspend fun suppliers(search: String?): ToolResult {
        val list = suppliers.list().filter { search == null || it.name.contains(search, true) || it.ruc.contains(search) }
        return ToolResult(buildJsonObject {
            put("coincidencias", list.size)
            putJsonArray("proveedores") { list.take(MAX_ITEMS).forEach { s -> addJsonObject {
                put("ruc", s.ruc); put("razonSocial", s.name); put("contacto", s.contact); put("telefono", s.phone)
            } } }
        }, AssistantTool.PROVEEDORES.source)
    }

    private suspend fun movements(product: String?, days: Int): ToolResult {
        val since = System.currentTimeMillis() - days.coerceIn(1, 365) * 86_400_000L
        val list = business.movements().filter { it.createdAt >= since && (product == null || it.productName.contains(product, true)) }
        return ToolResult(buildJsonObject {
            put("dias", days); put("coincidencias", list.size)
            putJsonObject("totalesPorTipo") { list.groupBy { it.type }.forEach { (t, l) -> put(t, l.sumOf { it.quantity }) } }
            putJsonArray("movimientos") { list.take(MAX_ITEMS).forEach { m -> addJsonObject {
                put("producto", m.productName); put("tipo", m.type); put("cantidad", m.quantity)
                put("stockAntes", m.beforeStock); put("stockDespues", m.afterStock); put("motivo", m.reason); put("fecha", date(m.createdAt))
            } } }
        }, AssistantTool.MOVIMIENTOS.source)
    }

    private fun procedure(profile: UserProfile, topic: String?): ToolResult {
        val allowed = ProcedureTopic.forRole(profile.role)
        val match = allowed.firstOrNull { it.name.equals(topic, true) }
        return ToolResult(buildJsonObject {
            if (match != null) { put("tema", match.title); put("pasos", match.steps) }
            else putJsonArray("temasDisponibles") { allowed.forEach { addJsonObject { put("id", it.name); put("titulo", it.title) } } }
        }, "${AssistantTool.PROCEDIMIENTOS.source}${match?.let { " · ${it.title}" }.orEmpty()}")
    }

    private suspend fun restock(profile: UserProfile, product: String?): ToolResult {
        val products = commerce.products()
        val movements = business.movements()
        // ALMACEN no puede leer pedidos_v2 (reglas de Firestore): en ese caso se calcula sin lo comprometido.
        val orders = if (profile.canSell) runCatching { business.records("orders") }.getOrDefault(emptyList()) else emptyList()
        val purchases = runCatching { business.records("purchases") }.getOrDefault(emptyList())
        val list = RestockAdvisor.recommend(products, movements, orders, purchases)
            .filter { product == null || it.productName.contains(product, true) }
        return ToolResult(buildJsonObject {
            putJsonObject("parametros") {
                put("ventanaDias", RestockAdvisor.WINDOW_DAYS); put("tiempoEntregaDias", RestockAdvisor.LEAD_TIME_DAYS)
                put("coberturaDias", RestockAdvisor.COVERAGE_DAYS); put("incluyePedidosAprobados", profile.canSell)
            }
            put("productosAnalizados", products.size); put("productosAReponer", list.size)
            putJsonArray("recomendaciones") { list.take(MAX_ITEMS).forEach { r -> addJsonObject {
                put("producto", r.productName); put("prioridad", r.priority.name); put("cantidadSugerida", r.suggestedQuantity)
                put("stock", r.stock); put("stockMinimo", r.minimumStock); put("demandaDiaria", "%.2f".format(r.dailyDemand))
                put("motivo", r.reason)
            } } }
            put("nota", "Es una sugerencia. La orden de compra solo se crea si el usuario la registra y confirma en Compras.")
        }, AssistantTool.REPOSICION.source, list)
    }

    private fun records(list: List<BusinessRecord>, label: String) = buildJsonObject {
        put("tipo", label); put("coincidencias", list.size)
        putJsonObject("porEstado") { list.groupBy { it.status }.forEach { (s, l) -> put(s, l.size) } }
        putJsonArray("registros") { list.take(MAX_ITEMS).forEach { r -> addJsonObject {
            put("id", r.id.take(8)); put(if (label == "compras") "proveedor" else "cliente", r.client); put("ruc", r.ruc)
            put("estado", r.status); put("totalSoles", soles(r.totalCents)); put("fecha", date(r.createdAt))
            if (r.decisionReason.isNotBlank()) put("sustento", r.decisionReason)
            if (r.deliveryDate.isNotBlank()) put("entregaEstimada", r.deliveryDate)
            putJsonArray("lineas") { r.lines.forEach { l -> addJsonObject { put("producto", l.name); put("cantidad", l.quantity); put("netoSoles", soles(l.netCents)) } } }
        } } }
    }

    private fun error(message: String, source: String) = ToolResult(buildJsonObject { put("error", message) }, source)
    private fun soles(cents: Long) = "%.2f".format(java.util.Locale.US, cents / 100.0)
    private fun date(ms: Long) = if (ms <= 0) "" else java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
    private fun Map<String, JsonElement>.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    private fun Map<String, JsonElement>.int(key: String) = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
}
