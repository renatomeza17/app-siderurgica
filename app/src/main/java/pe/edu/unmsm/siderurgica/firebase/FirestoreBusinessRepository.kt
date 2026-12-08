package pe.edu.unmsm.siderurgica.firebase

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import pe.edu.unmsm.siderurgica.data.local.DeviceCache
import pe.edu.unmsm.siderurgica.data.local.networkFailure
import pe.edu.unmsm.siderurgica.domain.model.*
import pe.edu.unmsm.siderurgica.domain.repository.BusinessRepository
import pe.edu.unmsm.siderurgica.domain.rules.AttendanceRules
import pe.edu.unmsm.siderurgica.domain.rules.PurchaseRules
import pe.edu.unmsm.siderurgica.firebase.FirestoreCollections as C

class FirestoreBusinessRepository(
    private val services: FirebaseServices,
    private val cache: DeviceCache,
) : BusinessRepository {
    private val db get() = services.database
    private val gson = Gson()
    private val processor by lazy { BusinessCommandProcessor(db, gson) }

    private fun owner() = services.auth.currentUser?.uid ?: error("Inicia sesión.")

    /** Lee del servidor y guarda en caché; sin red (o si falla la red) devuelve la última copia local. */
    private suspend inline fun <reified T> cached(key: String, crossinline load: suspend () -> List<T>): List<T> {
        val uid = owner()
        val type = object : TypeToken<List<T>>() {}.type
        if (!cache.online) return cache.read<List<T>>(uid, key, type) ?: emptyList()
        return try {
            load().also { cache.save(uid, key, it) }
        } catch (e: Exception) {
            if (e is CancellationException || !networkFailure(e)) throw e
            cache.read<List<T>>(uid, key, type) ?: throw e
        }
    }

    override suspend fun records(kind: String): List<BusinessRecord> = cached("v2-$kind") {
        serverDocuments(C.forKind(kind)).map { d ->
            decode<BusinessRecord>(d, "createdAt", "updatedAt", "decisionAt", "receivedAt")
                .copy(id = d.id, createdAt = d.millis("createdAt"), decisionAt = d.millis("decisionAt"),
                    receivedAt = d.millis("receivedAt"))
        }.sortedByDescending { it.createdAt }
    }

    override suspend fun clients(): List<BusinessClient> = cached("v2-clients") {
        serverDocuments(C.CLIENTS)
            .map { BusinessClient(it.id, it.getString("name").orEmpty(), it.getString("ruc").orEmpty()) }
            .sortedBy { it.name }
    }

    override suspend fun currentRole(): String =
        db.collection(C.USERS).document(owner()).get().await().getString("rol").orEmpty()

    override suspend fun purchaseBudget(period: String): PurchaseBudget {
        PurchaseRules.period(period)
        return cached<PurchaseBudget>("purchase-budget-$period") {
            val d = db.collection(C.BUDGETS).document(period).get(Source.SERVER).await()
            listOf(PurchaseBudget(period, d.getLong("totalCents") ?: 0, d.getLong("reservedCents") ?: 0,
                d.getLong("spentCents") ?: 0))
        }.firstOrNull() ?: PurchaseBudget(period)
    }

    override suspend fun movements(): List<StockMovement> = cached("v2-movements") {
        serverDocuments(C.MOVEMENTS).map { d ->
            decode<StockMovement>(d, "createdAt").copy(id = d.id, createdAt = d.millis("createdAt"))
        }.sortedByDescending { it.createdAt }
    }

    override suspend fun dispatches(): List<Dispatch> = cached("v2-dispatches") {
        serverDocuments(C.DISPATCHES).map(::dispatch).sortedByDescending { it.createdAt }
    }

    // --- HU11: asistencia. RRHH/ADMIN ven los últimos 31 días de todo el personal; el resto, solo lo suyo. ---

    override suspend fun attendance(all: Boolean): List<Attendance> = cached(if (all) "v2-attendance-all" else "v2-attendance") {
        val records = db.collection(C.ATTENDANCE)
        val query = if (all) records.whereGreaterThanOrEqualTo("fecha", since()) else records.whereEqualTo("uid", owner())
        query.get(Source.SERVER).await().documents.map(::attendanceRecord).sortedByDescending { it.checkIn }
    }

    override suspend fun incidents(all: Boolean): List<Incident> = cached(if (all) "v2-incidents-all" else "v2-incidents") {
        val records = db.collection(C.INCIDENTS)
        val query = if (all) records.whereGreaterThanOrEqualTo("fecha", since()) else records.whereEqualTo("empleadoUid", owner())
        query.get(Source.SERVER).await().documents.map(::incidentRecord)
            .sortedWith(compareByDescending<Incident> { it.date }.thenByDescending { it.createdAt })
    }

    override suspend fun employees(): List<Employee> = cached("v2-employees") {
        serverDocuments(C.USERS)
            .filter { it.getBoolean("activo") == true && it.getString("rol").orEmpty() in listOf("ADMIN", "VENTAS", "ALMACEN", "RRHH") }
            .map { Employee(it.id, it.getString("nombre").orEmpty().ifBlank { it.getString("email").orEmpty() }, it.getString("rol").orEmpty()) }
            .sortedBy { it.name.lowercase() }
    }

    /**
     * Ejecuta el comando de forma idempotente: el documento de auditoría `operaciones_v2/{id}`
     * garantiza que reintentar la misma operación (mismo id y payload) no la aplique dos veces.
     */
    override suspend fun execute(id: String, owner: String, command: BusinessCommand) {
        require(owner() == owner) { "La operación pertenece a otra cuenta." }
        val audit = db.collection(C.OPERATIONS).document(id)
        val fingerprint = gson.toJson(command)
        db.runTransaction { tx ->
            val done = tx.get(audit)
            if (done.exists()) {
                val samePayload = gson.fromJson(done.getString("payload"), BusinessCommand::class.java) == command
                require(done.getString("owner") == owner && samePayload) { "Identificador de operación reutilizado." }
            } else {
                processor.apply(tx, id, owner, command)
                tx.set(audit, mapOf(
                    "owner" to owner, "action" to command.action, "target" to command.target,
                    "payload" to fingerprint, "createdAt" to FieldValue.serverTimestamp()))
            }
        }.await()
    }

    private suspend fun serverDocuments(collection: String) =
        db.collection(collection).get(Source.SERVER).await().documents

    /** Convierte el documento a [T] excluyendo los Timestamp, que Gson no sabe mapear a Long. */
    private inline fun <reified T> decode(d: DocumentSnapshot, vararg timestamps: String): T =
        gson.fromJson(gson.toJson(d.data.orEmpty().filterKeys { it !in timestamps }), T::class.java)

    private fun DocumentSnapshot.millis(field: String): Long = getTimestamp(field)?.toDate()?.time ?: 0

    private fun since() = AttendanceRules.date(System.currentTimeMillis() - 31L * 24 * 60 * 60 * 1000)

    private fun attendanceRecord(d: DocumentSnapshot) = Attendance(d.id, d.getString("uid").orEmpty(),
        d.getString("nombre").orEmpty(), d.getString("fecha").orEmpty(), d.millis("ingreso"), d.millis("salida"),
        d.getString("estado").orEmpty(), d.getLong("minutosTarde") ?: 0)

    private fun incidentRecord(d: DocumentSnapshot) = Incident(d.id, d.getString("empleadoUid").orEmpty(),
        d.getString("empleadoNombre").orEmpty(), d.getString("fecha").orEmpty(), d.getString("tipo").orEmpty(),
        d.getString("descripcion").orEmpty(), d.getString("evidencia").orEmpty(), d.getString("registradoPor").orEmpty(),
        d.millis("createdAt"))

    // --- HU10: despachos ---

    private fun geo(value: Any?): GeoStamp? = (value as? Map<*, *>)?.let { m ->
        GeoStamp(
            (m["lat"] as? Number)?.toDouble() ?: 0.0,
            (m["lng"] as? Number)?.toDouble() ?: 0.0,
            (m["accuracy"] as? Number)?.toDouble() ?: 0.0,
            (m["capturedAt"] as? Timestamp)?.toDate()?.time ?: 0,
            m["by"] as? String ?: "")
    }

    private fun dispatch(d: DocumentSnapshot): Dispatch {
        val delivery = d.get("entrega") as? Map<*, *>
        val lines = (d.get("lines") as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
            .map { DispatchLine(it["name"] as? String ?: "", (it["quantity"] as? Number)?.toLong() ?: 0) }
        return Dispatch(d.id, d.getString("cliente").orEmpty(), d.getString("ruc").orEmpty(), lines,
            d.getString("status").orEmpty(), d.getString("comprobanteTipo").orEmpty(),
            geo(d.get("salida")), geo(delivery),
            delivery?.get("receptor") as? String ?: "", delivery?.get("evidencia") as? String ?: "",
            d.millis("createdAt"), d.millis("updatedAt"))
    }
}
