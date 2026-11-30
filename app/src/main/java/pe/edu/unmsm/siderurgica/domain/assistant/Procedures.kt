package pe.edu.unmsm.siderurgica.domain.assistant

import pe.edu.unmsm.siderurgica.domain.model.Role

/**
 * HU13 · Procedimientos internos que el asistente puede citar.
 * Redactados a partir de las reglas reales del código (BusinessRules, PurchaseRules, SalesRules,
 * FirestoreBusinessRepository) para que la respuesta coincida con lo que la app permite.
 */
enum class ProcedureTopic(val title: String, val roles: Set<Role>, val steps: String) {
    COTIZACION("Registrar una cotización", setOf(Role.ADMIN, Role.VENTAS), """
        1. Ventas > Gestión comercial > nueva cotización.
        2. Selecciona un cliente registrado (si no existe, créalo con nombre y RUC opcional de 11 dígitos).
        3. Agrega de 1 a 3 productos distintos con su cantidad. El precio es el del catálogo.
        4. El descuento es automático por cantidad: desde 10 unidades 5 %, desde 50 unidades 7 %, desde 100 unidades 10 %.
        5. Revisa subtotal, IGV (18 %) y total antes de confirmar. Sin conexión queda como borrador o pendiente de envío.
        6. La cotización queda PENDIENTE hasta registrar la respuesta del cliente.
    """.trimIndent()),
    RESPUESTA_CLIENTE("Registrar la respuesta del cliente", setOf(Role.ADMIN, Role.VENTAS), """
        1. Abre la cotización PENDIENTE.
        2. Marca APROBADA o RECHAZADA.
        3. Indica el canal (llamada, WhatsApp, correo, presencial u otro) y el sustento (5 a 240 caracteres).
        4. Solo una cotización APROBADA puede convertirse en pedido.
    """.trimIndent()),
    PEDIDO("Crear y aprobar un pedido", setOf(Role.ADMIN, Role.VENTAS), """
        1. Desde una cotización APROBADA, conviértela en pedido (la cotización pasa a CONVERTIDA), o crea un pedido directo.
        2. El pedido nace PENDIENTE. Al crearlo se valida que haya stock suficiente.
        3. Para aprobar o rechazar indica el sustento (5 a 240 caracteres). Al aprobar se vuelve a validar el stock.
        4. Aprobar NO descuenta stock: el stock se descuenta al confirmar la venta.
    """.trimIndent()),
    VENTA("Confirmar una venta y emitir comprobante", setOf(Role.ADMIN, Role.VENTAS), """
        1. Abre un pedido APROBADO y confirma la venta.
        2. La confirmación es atómica: descuenta el stock de todas las líneas, el pedido pasa a FACTURADO y la venta queda CONFIRMADA. No hay ventas parciales ni sobreventa.
        3. Genera la boleta o factura en PDF (documento académico, no se emite a SUNAT), revisa la vista previa y compártela o súbela a Firebase Storage.
    """.trimIndent()),
    PRESUPUESTO("Configurar el presupuesto de compras", setOf(Role.ADMIN, Role.ALMACEN), """
        1. Solo ADMIN define el presupuesto de un período AAAA-MM.
        2. Al aprobar una orden se reserva su total; al recibirla, la reserva pasa a gastado; al cancelarla se libera.
        3. Disponible = total − reservado − gastado. Una orden no se aprueba si supera el disponible.
    """.trimIndent()),
    ORDEN_COMPRA("Crear una orden de compra", setOf(Role.ADMIN, Role.ALMACEN), """
        1. Más > Compras > nueva orden.
        2. Selecciona un proveedor registrado y sincronizado.
        3. Agrega de 1 a 3 productos con cantidad y precio pactado (sin descuento).
        4. Indica período de presupuesto (AAAA-MM), fecha estimada de entrega (AAAA-MM-DD) y referencia de la cotización del proveedor (3 a 120 caracteres).
        5. La orden queda PENDIENTE. Solo ADMIN la aprueba, rechaza o cancela, con sustento.
    """.trimIndent()),
    RECEPCION("Registrar la recepción de una compra", setOf(Role.ADMIN, Role.ALMACEN), """
        1. Abre una orden APROBADA y elige Registrar entrega.
        2. Indica la factura o guía del proveedor (3 a 120 caracteres) y observaciones opcionales (hasta 240).
        3. Opcional: toma una foto de la guía o factura; el número se sugiere por OCR y debes revisarlo.
        4. La recepción es completa: suma stock una sola vez y la orden pasa a RECIBIDA. No registres además una entrada manual.
        5. Sin conexión queda en cola y se envía al recuperar la red.
    """.trimIndent()),
    MOVIMIENTO_STOCK("Registrar entradas, salidas y ajustes", setOf(Role.ADMIN, Role.ALMACEN), """
        1. Más > Movimientos de stock.
        2. Tipo ENTRADA o SALIDA con cantidad, o AJUSTE con el nuevo stock total.
        3. Motivo obligatorio (5 a 240 caracteres).
        4. El ajuste verifica que el stock no haya cambiado desde tu última consulta; si cambió, actualiza y vuelve a intentar.
        5. Las compras recibidas y las ventas confirmadas generan su propio movimiento automáticamente.
    """.trimIndent()),
    PROVEEDOR("Registrar un proveedor", setOf(Role.ADMIN, Role.ALMACEN), """
        1. Más > Proveedores.
        2. Ingresa el RUC (11 dígitos válidos). Puedes consultar el RUC para completar la razón social y dirección.
        3. No se permiten proveedores duplicados por RUC.
    """.trimIndent()),
    DOCUMENTO_OCR("Capturar un documento con OCR", setOf(Role.ADMIN, Role.ALMACEN), """
        1. Más > Documentos y códigos.
        2. Fotografía la factura o elige una imagen. El OCR se procesa en el dispositivo y sugiere RUC, número, fecha y monto.
        3. Revisa y corrige los campos antes de confirmar. Luego puedes enviar la imagen a Firebase.
    """.trimIndent()),
    SINCRONIZACION("Trabajar sin conexión", Role.entries.toSet() - Role.PENDIENTE, """
        1. Sin internet se muestran los últimos datos consultados.
        2. Las operaciones se guardan como BORRADOR (no se envían solas) o PENDIENTE (se envían al recuperar conexión).
        3. Revisa su estado en Borradores y sincronización: ENVIADO confirma recepción; ERROR requiere revisión.
    """.trimIndent()),
    CUENTA_ROLES("Cuenta y roles", Role.entries.toSet() - Role.PENDIENTE, """
        1. Al registrarte tu cuenta queda con rol PENDIENTE.
        2. Un ADMIN asigna el rol empresarial (VENTAS, ALMACEN, RRHH o ADMIN) y puede desactivar la cuenta.
        3. Puedes activar el acceso con huella en Más > Mi cuenta.
    """.trimIndent());

    companion object {
        fun forRole(role: Role) = entries.filter { role in it.roles }
    }
}
