package pe.edu.unmsm.siderurgica.firebase

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Transaction
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import pe.edu.unmsm.siderurgica.domain.model.*
import pe.edu.unmsm.siderurgica.domain.rules.AttendanceRules
import pe.edu.unmsm.siderurgica.domain.rules.BusinessRules
import pe.edu.unmsm.siderurgica.domain.rules.DispatchRules
import pe.edu.unmsm.siderurgica.domain.rules.PurchaseRules
import java.util.Date
import pe.edu.unmsm.siderurgica.firebase.FirestoreCollections as C

/**
 * Aplica un [BusinessCommand] dentro de una transacción de Firestore.
 * Cada handler hace todas sus lecturas (`tx.get`) antes de escribir, como exige Firestore.
 */
internal class BusinessCommandProcessor(private val db: FirebaseFirestore, private val gson: Gson) {

    fun apply(tx: Transaction, id: String, owner: String, command: BusinessCommand) {
        when (command.action) {
            CommandAction.CLIENT_CREATE -> createClient(tx, id, owner, command)
            CommandAction.QUOTE_CREATE,
            CommandAction.ORDER_CREATE,
            CommandAction.PURCHASE_CREATE -> createDocument(tx, id, owner, command)
            CommandAction.QUOTE_STATE,
            CommandAction.ORDER_STATE -> decide(tx, id, owner, command)
            CommandAction.SALE_CREATE,
            CommandAction.PURCHASE_RECEIVE -> fulfill(tx, id, owner, command)
            CommandAction.DISPATCH_PREPARE -> prepareDispatch(tx, id, command)
            CommandAction.DISPATCH_START,
            CommandAction.DISPATCH_DELIVER -> moveDispatch(tx, id, owner, command)
            CommandAction.BUDGET_SET -> setBudget(tx, id, owner, command)
            CommandAction.PURCHASE_STATE -> decidePurchase(tx, id, owner, command)
            CommandAction.MOVEMENT -> manualMovement(tx, id, owner, command)
            CommandAction.ATTENDANCE_IN,
            CommandAction.ATTENDANCE_OUT -> markAttendance(tx, id, owner, command)
            CommandAction.INCIDENT_CREATE -> createIncident(tx, id, owner, command)
            else -> error("Operación comercial desconocida.")
        }
    }

    private fun createClient(tx: Transaction, id: String, owner: String, c: BusinessCommand) {
        BusinessRules.client(c.client, c.ruc)
        val ref = doc(C.CLIENTS, c.ruc.ifBlank { id })
        require(!tx.get(ref).exists()) { "Ya existe un cliente con ese RUC." }
        tx.set(ref, mapOf(
            "name" to c.client.trim(), "ruc" to c.ruc, "owner" to owner,
            "createdAt" to FieldValue.serverTimestamp()))
    }

    private fun createDocument(tx: Transaction, id: String, owner: String, c: BusinessCommand) {
        val purchase = c.action == CommandAction.PURCHASE_CREATE
        val order = c.action == CommandAction.ORDER_CREATE
        val fromQuote = order && c.reference.isNotBlank()
        val collection = when {
            purchase -> C.PURCHASES
            order -> C.ORDERS
            else -> C.QUOTES
        }
        val ref = doc(collection, if (fromQuote) c.reference else id)
        require(!tx.get(ref).exists()) { "El documento ya fue creado." }

        val quote = if (fromQuote) tx.get(doc(C.QUOTES, c.reference)) else null
        val client = if (purchase) null else tx.get(doc(C.CLIENTS, c.clientId))
        val supplier = if (purchase) tx.get(doc(C.SUPPLIERS, c.supplierRuc)) else null
        if (purchase) {
            require(supplier?.exists() == true) { "Selecciona un proveedor registrado y sincronizado." }
        } else {
            require(client?.exists() == true) { "Sincroniza primero el cliente seleccionado." }
            require(client.getString("name") == c.client.trim() && client.getString("ruc") == c.ruc) {
                "Los datos del cliente cambiaron." }
            BusinessRules.client(c.client, c.ruc)
        }
        val snapshots = c.lines.map { tx.get(doc(C.PRODUCTS, it.productId)) }
        require(snapshots.all { it.exists() }) { "Producto no encontrado." }

        val lines = if (quote != null) {
            require(quote.getString("status") == RecordStatus.APPROVED_F) { "Primero aprueba la cotización." }
            require(quote.getString("clientId") == c.clientId) { "Cliente distinto a la cotización." }
            decodeLines(quote)
        } else BusinessRules.lines(c.lines, snapshots.map(::product), purchase)
        require(lines.size in 1..BusinessRules.MAX_LINES && lines.map { it.productId } == c.lines.map { it.productId }) {
            "Detalle inconsistente." }
        if (order) lines.forEach { l ->
            require(snapshots.first { it.id == l.productId }.getLong("stock")!! >= l.quantity) {
                "Stock insuficiente para ${l.name}." }
        }
        val (subtotal, tax, total) = BusinessRules.total(lines)
        if (purchase) PurchaseRules.metadata(c.budgetPeriod, c.deliveryDate, c.supplierQuote)

        val data = mapOf(
            "owner" to owner,
            "client" to (if (purchase) supplier!!.getString("nombre").orEmpty() else c.client.trim()),
            "ruc" to (if (purchase) c.supplierRuc else c.ruc),
            "clientId" to c.clientId,
            "lines" to lines.map(::lineMap),
            "status" to RecordStatus.PENDING,
            "subtotalCents" to subtotal, "taxCents" to tax, "totalCents" to total,
            "reference" to c.reference,
            "supplierRuc" to c.supplierRuc,
            "budgetCents" to (if (purchase) 0L else c.budgetCents),
            "lastOperation" to id,
            "createdAt" to FieldValue.serverTimestamp())
        val purchaseData = if (purchase) mapOf(
            "budgetPeriod" to c.budgetPeriod, "deliveryDate" to c.deliveryDate,
            "supplierQuote" to c.supplierQuote.trim()) else emptyMap()
        tx.set(ref, data + purchaseData)
        if (quote != null) tx.update(quote.reference, mapOf(
            "status" to RecordStatus.CONVERTED, "lastOperation" to id, "updatedAt" to FieldValue.serverTimestamp()))
    }

    /** Respuesta del cliente a una cotización o validación de un pedido. */
    private fun decide(tx: Transaction, id: String, owner: String, c: BusinessCommand) {
        val quote = c.action == CommandAction.QUOTE_STATE
        BusinessRules.decision(c.reason, c.responseChannel, quote)
        val ref = doc(if (quote) C.QUOTES else C.ORDERS, c.target)
        val d = tx.get(ref)
        require(d.exists() && d.getString("status") == RecordStatus.PENDING) {
            "El documento ya no está pendiente. Actualiza el listado." }
        val allowed = if (quote) listOf(RecordStatus.APPROVED_F, RecordStatus.REJECTED_F)
                      else listOf(RecordStatus.APPROVED_M, RecordStatus.REJECTED_M)
        require(c.state in allowed) { "Estado inválido." }
        if (!quote && c.state == RecordStatus.APPROVED_M) decodeLines(d).forEach { l ->
            val p = tx.get(doc(C.PRODUCTS, l.productId))
            require((p.getLong("stock") ?: 0) >= l.quantity) { "Stock insuficiente para ${l.name}." }
        }
        tx.update(ref, mapOf(
            "status" to c.state, "lastOperation" to id, "updatedAt" to FieldValue.serverTimestamp(),
            "decisionBy" to owner, "decisionAt" to FieldValue.serverTimestamp(),
            "decisionReason" to c.reason.trim(), "responseChannel" to c.responseChannel))
    }

    /**
     * Confirmación de venta (descuenta stock y crea el despacho PENDIENTE, HU10)
     * o recepción de compra (suma stock y consume presupuesto).
     */
    private fun fulfill(tx: Transaction, id: String, owner: String, c: BusinessCommand) {
        val purchase = c.action == CommandAction.PURCHASE_RECEIVE
        val ref = doc(if (purchase) C.PURCHASES else C.ORDERS, c.target)
        val d = tx.get(ref)
        require(d.exists()) { "Documento no encontrado." }
        require(d.getString("status") == (if (purchase) RecordStatus.APPROVED_F else RecordStatus.APPROVED_M)) {
            "La operación ya fue completada o cambió de estado." }
        val budgetRef = if (purchase) budgetRefOf(d, "Orden histórica: crea una orden nueva con período.") else null
        val budget = budgetRef?.let { tx.get(it) }
        if (purchase) PurchaseRules.receipt(c.receiptDocument, c.receiptNotes)

        val saleRef = doc(C.SALES, c.target)
        if (!purchase) require(!tx.get(saleRef).exists()) { "La venta ya existe." }
        val lines = decodeLines(d)
        val products = lines.map { tx.get(doc(C.PRODUCTS, it.productId)) }
        val movements = lines.mapIndexed { i, l ->
            movement(id, l.productId, l.name,
                type = if (purchase) MovementType.PURCHASE else MovementType.SALE,
                before = products[i].getLong("stock") ?: error("Stock inexistente."),
                quantity = l.quantity, expected = -1,
                reason = if (purchase) "Recepción de compra" else "Confirmación de venta",
                owner = owner, source = c.target)
        }

        if (purchase) {
            val reserved = budget!!.getLong("reservedCents") ?: 0
            val spent = budget.getLong("spentCents") ?: 0
            val total = d.getLong("totalCents")!!
            require(reserved >= total) { "La reserva presupuestal no está disponible." }
            tx.update(budgetRef!!, mapOf(
                "reservedCents" to reserved - total, "spentCents" to spent + total,
                "lastOperation" to id, "lastOrder" to c.target, "updatedAt" to FieldValue.serverTimestamp()))
            tx.set(doc(C.RECEPTIONS, c.target), mapOf(
                "orderId" to c.target, "operationId" to id, "receivedBy" to owner,
                "createdAt" to FieldValue.serverTimestamp(), "document" to c.receiptDocument.trim(),
                "notes" to c.receiptNotes.trim(), "lines" to lines.map(::lineMap)))
            tx.update(ref, mapOf(
                "status" to RecordStatus.RECEIVED, "lastOperation" to id, "updatedAt" to FieldValue.serverTimestamp(),
                "receivedBy" to owner, "receivedAt" to FieldValue.serverTimestamp(),
                "receiptDocument" to c.receiptDocument.trim(), "receiptNotes" to c.receiptNotes.trim()))
        } else {
            tx.set(saleRef, d.data!!.filterKeys { it !in listOf("updatedAt", "lastOperation", "createdAt") } + mapOf(
                "status" to RecordStatus.CONFIRMED, "reference" to c.target, "lastOperation" to id,
                "createdAt" to FieldValue.serverTimestamp()))
            // HU10: el despacho nace PENDIENTE en la misma transacción que confirma la venta (sin importes, no mueve stock).
            tx.set(doc(C.DISPATCHES, c.target), dispatchData(c.target, id,
                d.getString("client").orEmpty(), d.getString("ruc").orEmpty(), lines))
            tx.update(ref, mapOf(
                "status" to RecordStatus.INVOICED, "lastOperation" to id, "updatedAt" to FieldValue.serverTimestamp()))
        }
        movements.forEach { m -> writeMovement(tx, id, m) }
    }

    private fun setBudget(tx: Transaction, id: String, owner: String, c: BusinessCommand) {
        PurchaseRules.period(c.target)
        val ref = doc(C.BUDGETS, c.target)
        val old = tx.get(ref)
        requireAdmin(tx, owner, "Solo ADMIN configura el presupuesto.")
        val reserved = old.getLong("reservedCents") ?: 0L
        val spent = old.getLong("spentCents") ?: 0L
        PurchaseRules.available(c.budgetCents, reserved, spent)
        tx.set(ref, mapOf(
            "totalCents" to c.budgetCents, "reservedCents" to reserved, "spentCents" to spent,
            "lastOperation" to id, "lastOrder" to "", "updatedAt" to FieldValue.serverTimestamp()))
    }

    /** Aprobar/rechazar/cancelar una orden de compra, reservando o liberando presupuesto. */
    private fun decidePurchase(tx: Transaction, id: String, owner: String, c: BusinessCommand) {
        PurchaseRules.reason(c.reason)
        val ref = doc(C.PURCHASES, c.target)
        val d = tx.get(ref)
        val status = d.getString("status")
        val fromPending = status == RecordStatus.PENDING &&
            c.state in listOf(RecordStatus.APPROVED_F, RecordStatus.REJECTED_F, RecordStatus.CANCELLED)
        val cancelApproved = status == RecordStatus.APPROVED_F && c.state == RecordStatus.CANCELLED
        require(d.exists() && (fromPending || cancelApproved)) { "Transición de compra no permitida. Actualiza." }
        requireAdmin(tx, owner, "Solo ADMIN autoriza o cancela compras.")

        if (c.state == RecordStatus.APPROVED_F || status == RecordStatus.APPROVED_F) {
            val budgetRef = budgetRefOf(d, "Orden histórica: crea una nueva orden con período.")
            val b = tx.get(budgetRef)
            val total = b.getLong("totalCents") ?: 0L
            val reserved = b.getLong("reservedCents") ?: 0L
            val spent = b.getLong("spentCents") ?: 0L
            val amount = d.getLong("totalCents")!!
            val approving = c.state == RecordStatus.APPROVED_F
            if (approving) require(PurchaseRules.available(total, reserved, spent) >= amount) {
                "Presupuesto insuficiente. Solicita disponibilidad a administración." }
            val next = reserved + if (approving) amount else -amount
            PurchaseRules.available(total, next, spent)
            tx.update(budgetRef, mapOf(
                "reservedCents" to next, "lastOperation" to id, "lastOrder" to c.target,
                "updatedAt" to FieldValue.serverTimestamp()))
        }
        tx.update(ref, mapOf(
            "status" to c.state, "decisionBy" to owner, "decisionAt" to FieldValue.serverTimestamp(),
            "decisionReason" to c.reason.trim(), "responseChannel" to INTERNAL_CHANNEL,
            "lastOperation" to id, "updatedAt" to FieldValue.serverTimestamp()))
    }

    private fun manualMovement(tx: Transaction, id: String, owner: String, c: BusinessCommand) {
        BusinessRules.manualMovement(c.type, c.reason)
        val p = tx.get(doc(C.PRODUCTS, c.target))
        require(p.exists()) { "Producto no encontrado." }
        writeMovement(tx, id, movement(id, p.id, p.getString("nombre").orEmpty(), c.type,
            p.getLong("stock")!!, c.quantity, c.expectedStock, c.reason.trim(), owner, source = ""))
    }

    // --- HU10: despachos ---

    private fun dispatchData(saleId: String, operation: String, client: String, ruc: String,
                             lines: List<BusinessLine>): Map<String, Any> = mapOf(
        "ventaId" to saleId, "cliente" to client, "ruc" to ruc,
        "lines" to lines.map { mapOf("name" to it.name, "quantity" to it.quantity) },
        "status" to DispatchRules.PENDING, "comprobanteTipo" to "", "lastOperation" to operation,
        "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp())

    private fun prepareDispatch(tx: Transaction, id: String, c: BusinessCommand) {
        DispatchRules.target(c.target)
        val ref = doc(C.DISPATCHES, c.target)
        val sale = tx.get(doc(C.SALES, c.target))
        require(sale.exists() && sale.getString("status") == RecordStatus.CONFIRMED) {
            "Solo se prepara el despacho de una venta confirmada." }
        require(!tx.get(ref).exists()) { "Esta venta ya tiene un despacho." }
        tx.set(ref, dispatchData(c.target, id, sale.getString("client").orEmpty(),
            sale.getString("ruc").orEmpty(), decodeLines(sale)))
    }

    /** Salida (PENDIENTE → EN_RUTA) o entrega (EN_RUTA → ENTREGADO) con su punto GPS. */
    private fun moveDispatch(tx: Transaction, id: String, owner: String, c: BusinessCommand) {
        DispatchRules.target(c.target)
        val ref = doc(C.DISPATCHES, c.target)
        val d = tx.get(ref)
        require(d.exists()) { "Despacho no encontrado. Actualiza el listado." }
        val status = d.getString("status").orEmpty()
        DispatchRules.location(c.latitude, c.longitude, c.accuracyMeters, c.capturedAt)
        val point: Map<String, Any> = mapOf(
            "lat" to c.latitude, "lng" to c.longitude, "accuracy" to c.accuracyMeters,
            "capturedAt" to Timestamp(Date(c.capturedAt)), "by" to owner)
        val change: Map<String, Any> = if (c.action == CommandAction.DISPATCH_START) {
            DispatchRules.start(status, d.getString("comprobanteTipo").orEmpty())
            mapOf("status" to DispatchRules.EN_ROUTE, "salida" to point)
        } else {
            DispatchRules.deliver(status)
            val receiver = DispatchRules.receiver(c.receiver)
            DispatchRules.evidenceKind(c.evidence)
            mapOf("status" to DispatchRules.DELIVERED,
                "entrega" to (point + mapOf("receptor" to receiver, "evidencia" to c.evidence)))
        }
        tx.update(ref, change + mapOf("lastOperation" to id, "updatedAt" to FieldValue.serverTimestamp()))
    }

    // --- helpers ---

    // --- HU11: asistencia e incidencias ---

    /** Un documento por persona y día; la hora es la del teléfono al marcar (aunque se sincronice después). */
    private fun markAttendance(tx: Transaction, id: String, owner: String, c: BusinessCommand) {
        AttendanceRules.time(c.capturedAt)
        val date = AttendanceRules.date(c.capturedAt)
        val recordId = AttendanceRules.recordId(owner, date)
        require(c.target == recordId) { "La marcación no corresponde a este día." }
        val ref = doc(C.ATTENDANCE, recordId)
        val d = tx.get(ref)
        val at = Timestamp(Date(c.capturedAt))
        if (c.action == CommandAction.ATTENDANCE_IN) {
            AttendanceRules.checkIn(d.exists())
            tx.set(ref, mapOf(
                "uid" to owner, "nombre" to c.employeeName.trim().take(80), "fecha" to date, "ingreso" to at,
                "estado" to AttendanceRules.status(c.capturedAt), "minutosTarde" to AttendanceRules.lateMinutes(c.capturedAt),
                "lastOperation" to id, "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp()))
        } else {
            AttendanceRules.checkOut(d.getTimestamp("ingreso")?.toDate()?.time ?: 0,
                d.getTimestamp("salida")?.toDate()?.time ?: 0, c.capturedAt)
            tx.update(ref, mapOf("salida" to at, "lastOperation" to id, "updatedAt" to FieldValue.serverTimestamp()))
        }
    }

    /** Solo RRHH o ADMIN; target es el uid de la persona y la evidencia es texto opcional. */
    private fun createIncident(tx: Transaction, id: String, owner: String, c: BusinessCommand) {
        require(tx.get(doc(C.USERS, owner)).getString("rol") in listOf(UserRole.ADMIN, "RRHH")) {
            "Solo RRHH o administración registran incidencias." }
        AttendanceRules.employee(c.target)
        val employee = tx.get(doc(C.USERS, c.target))
        require(employee.exists()) { "La persona no existe. Actualiza el listado." }
        AttendanceRules.incidentType(c.type)
        tx.set(doc(C.INCIDENTS, id), mapOf(
            "empleadoUid" to c.target,
            "empleadoNombre" to employee.getString("nombre").orEmpty().ifBlank { c.employeeName.trim() }.take(80),
            "fecha" to AttendanceRules.day(c.date), "tipo" to c.type,
            "descripcion" to AttendanceRules.description(c.reason), "evidencia" to AttendanceRules.evidence(c.evidence),
            "registradoPor" to owner, "lastOperation" to id, "createdAt" to FieldValue.serverTimestamp()))
    }

    private fun doc(collection: String, id: String): DocumentReference = db.collection(collection).document(id)

    private fun requireAdmin(tx: Transaction, owner: String, message: String) {
        require(tx.get(doc(C.USERS, owner)).getString("rol") == UserRole.ADMIN) { message }
    }

    private fun budgetRefOf(purchase: DocumentSnapshot, missingMessage: String): DocumentReference =
        doc(C.BUDGETS, purchase.getString("budgetPeriod") ?: error(missingMessage))

    private fun product(d: DocumentSnapshot) = Product(d.id,
        d.getString("nombre").orEmpty(), d.getString("categoria").orEmpty(),
        d.getLong("precioCentimos") ?: 0, d.getLong("stock") ?: 0, d.getLong("stockMinimo") ?: 0)

    private fun movement(id: String, productId: String, name: String, type: String, before: Long, quantity: Long,
                         expected: Long, reason: String, owner: String, source: String): Map<String, Any> = mapOf(
        "productId" to productId, "productName" to name, "type" to type, "quantity" to quantity,
        "beforeStock" to before, "afterStock" to BusinessRules.stock(type, before, quantity, expected),
        "reason" to reason, "actor" to owner, "source" to source,
        "operationId" to id, "createdAt" to FieldValue.serverTimestamp())

    private fun writeMovement(tx: Transaction, id: String, m: Map<String, Any>) {
        val key = id + "_" + m["productId"]
        tx.set(doc(C.MOVEMENTS, key), m)
        tx.update(doc(C.PRODUCTS, m["productId"] as String), mapOf(
            "stock" to m["afterStock"], "lastMovement" to key, "updatedAt" to FieldValue.serverTimestamp()))
    }

    private fun decodeLines(d: DocumentSnapshot): List<BusinessLine> =
        gson.fromJson(gson.toJson(d.get("lines")), object : TypeToken<List<BusinessLine>>() {}.type)

    private fun lineMap(l: BusinessLine) = mapOf(
        "productId" to l.productId, "name" to l.name, "quantity" to l.quantity, "unitCents" to l.unitCents,
        "discountPercent" to l.discountPercent, "grossCents" to l.grossCents, "netCents" to l.netCents)
}
