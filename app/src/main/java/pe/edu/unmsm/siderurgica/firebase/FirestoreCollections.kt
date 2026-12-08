package pe.edu.unmsm.siderurgica.firebase

import pe.edu.unmsm.siderurgica.domain.model.RecordKind

/** Nombres de colección de Firestore. Deben coincidir con los `match` de firestore.rules. */
object FirestoreCollections {
    const val QUOTES = "cotizaciones_v2"
    const val ORDERS = "pedidos_v2"
    const val SALES = "ventas_v2"
    const val PURCHASES = "compras_v2"
    const val CLIENTS = "clientes_v2"
    const val MOVEMENTS = "movimientos_v2"
    const val OPERATIONS = "operaciones_v2"
    const val RECEPTIONS = "recepciones_v2"
    const val DISPATCHES = "despachos_v2"
    const val PRODUCTS = "productos"
    const val SUPPLIERS = "proveedores"
    const val USERS = "usuarios"
    const val BUDGETS = "presupuestos_compras"
    const val ATTENDANCE = "asistencias_v2"
    const val INCIDENTS = "incidencias_v2"

    fun forKind(kind: String): String = when (kind) {
        RecordKind.QUOTES -> QUOTES
        RecordKind.ORDERS -> ORDERS
        RecordKind.SALES -> SALES
        RecordKind.PURCHASES -> PURCHASES
        else -> error("Listado inválido.")
    }
}
