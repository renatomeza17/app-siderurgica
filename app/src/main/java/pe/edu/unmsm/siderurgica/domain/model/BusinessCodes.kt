package pe.edu.unmsm.siderurgica.domain.model

/*
 * Códigos de negocio compartidos por UI, dominio y persistencia.
 * Son `const val` String (y no enums) porque se serializan tal cual en Firestore
 * y en la cola local de Room: cambiar su valor rompería datos ya guardados.
 */

/** Tipo de listado comercial; también se usa como ruta de navegación. */
object RecordKind {
    const val QUOTES = "quotes"
    const val ORDERS = "orders"
    const val SALES = "sales"
    const val PURCHASES = "purchases"
    const val MOVEMENTS = "movements"

    val commercial = listOf(QUOTES, ORDERS, SALES)
}

/** Valor de [BusinessCommand.action]. */
object CommandAction {
    const val CLIENT_CREATE = "CLIENT_CREATE"
    const val QUOTE_CREATE = "QUOTE_CREATE"
    const val QUOTE_STATE = "QUOTE_STATE"
    const val ORDER_CREATE = "ORDER_CREATE"
    const val ORDER_STATE = "ORDER_STATE"
    const val SALE_CREATE = "SALE_CREATE"
    const val BUDGET_SET = "BUDGET_SET"
    const val PURCHASE_CREATE = "PURCHASE_CREATE"
    const val PURCHASE_STATE = "PURCHASE_STATE"
    const val PURCHASE_RECEIVE = "PURCHASE_RECEIVE"
    const val MOVEMENT = "MOVEMENT"
    const val DISPATCH_PREPARE = "DISPATCH_PREPARE"
    const val DISPATCH_START = "DISPATCH_START"
    const val DISPATCH_DELIVER = "DISPATCH_DELIVER"
    const val ATTENDANCE_IN = "ATTENDANCE_IN"
    const val ATTENDANCE_OUT = "ATTENDANCE_OUT"
    const val INCIDENT_CREATE = "INCIDENT_CREATE"

    val labels = mapOf(
        CLIENT_CREATE to "Registrar cliente",
        QUOTE_CREATE to "Crear cotización",
        QUOTE_STATE to "Registrar respuesta del cliente",
        ORDER_CREATE to "Crear pedido",
        ORDER_STATE to "Validar pedido",
        SALE_CREATE to "Confirmar venta",
        BUDGET_SET to "Configurar presupuesto",
        PURCHASE_STATE to "Autorizar/cancelar compra",
        PURCHASE_CREATE to "Crear orden de compra",
        PURCHASE_RECEIVE to "Recibir compra",
        MOVEMENT to "Movimiento de stock",
        DISPATCH_PREPARE to "Preparar despacho",
        DISPATCH_START to "Salida de despacho",
        DISPATCH_DELIVER to "Entrega de despacho",
        ATTENDANCE_IN to "Marcar ingreso",
        ATTENDANCE_OUT to "Marcar salida",
        INCIDENT_CREATE to "Registrar incidencia",
    )
}

/** Estados de cotizaciones (femenino), pedidos (masculino), ventas y compras. */
object RecordStatus {
    const val PENDING = "PENDIENTE"

    // Cotizaciones y compras
    const val APPROVED_F = "APROBADA"
    const val REJECTED_F = "RECHAZADA"
    const val CONVERTED = "CONVERTIDA"

    // Pedidos
    const val APPROVED_M = "APROBADO"
    const val REJECTED_M = "RECHAZADO"
    const val INVOICED = "FACTURADO"

    // Ventas
    const val CONFIRMED = "CONFIRMADA"

    // Compras
    const val RECEIVED = "RECIBIDA"
    const val CANCELLED = "CANCELADA"
}

object MovementType {
    const val IN = "ENTRADA"
    const val OUT = "SALIDA"
    const val ADJUSTMENT = "AJUSTE"
    const val PURCHASE = "COMPRA"
    const val SALE = "VENTA"

    val manual = listOf(IN, OUT, ADJUSTMENT)
}

object UserRole {
    const val ADMIN = "ADMIN"
}

const val INTERNAL_CHANNEL = "INTERNO"
