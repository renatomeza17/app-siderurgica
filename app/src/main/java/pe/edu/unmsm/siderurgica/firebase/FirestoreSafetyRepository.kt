package pe.edu.unmsm.siderurgica.firebase

import android.content.Context
import android.net.Uri
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.google.gson.reflect.TypeToken
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import pe.edu.unmsm.siderurgica.data.local.DeviceCache
import pe.edu.unmsm.siderurgica.data.local.networkFailure
import pe.edu.unmsm.siderurgica.domain.model.EppChecklist
import pe.edu.unmsm.siderurgica.domain.model.SafetyDraft
import pe.edu.unmsm.siderurgica.domain.model.SafetyEvent
import pe.edu.unmsm.siderurgica.domain.model.SafetyInspection
import pe.edu.unmsm.siderurgica.domain.repository.SafetyRepository
import pe.edu.unmsm.siderurgica.domain.rules.SafetyRules

/**
 * Persistencia de la HU de seguridad.
 *
 * Una inspección se guarda junto con un evento inmutable inicial. Las actualizaciones de
 * estado agregan otro evento, por lo que la ficha conserva el estado actual y su historial.
 */
class FirestoreSafetyRepository(
    private val context: Context,
    private val services: FirebaseServices,
    private val cache: DeviceCache
) : SafetyRepository {

    private fun owner(): String = services.auth.currentUser?.uid ?: error("Inicia sesión para gestionar seguridad.")

    override suspend fun list(): List<SafetyInspection> {
        val uid = owner()
        val type = object : TypeToken<List<SafetyInspection>>() {}.type
        if (!cache.online) return cache.read(uid, "safety-inspections", type) ?: emptyList()

        return try {
            services.database.collection(COLLECTION).get(Source.SERVER).await().documents
                .map(::inspection)
                .sortedByDescending { it.createdAt }
                .also { cache.save(uid, "safety-inspections", it) }
        } catch (error: Exception) {
            if (error is CancellationException || !networkFailure(error)) throw error
            cache.read(uid, "safety-inspections", type) ?: throw error
        }
    }

    override suspend fun events(inspectionId: String): List<SafetyEvent> {
        owner()
        return services.database.collection(COLLECTION).document(inspectionId)
            .collection(EVENTS).get(Source.SERVER).await().documents
            .map(::event)
            .sortedByDescending { it.createdAt }
    }

    override suspend fun create(
        draft: SafetyDraft,
        inspectorName: String,
        evidenceLocalPath: String
    ): SafetyInspection {
        val uid = owner()
        val clean = SafetyRules.validate(draft)
        val inspector = SafetyRules.workerName(inspectorName)
        val id = UUID.randomUUID().toString()
        val result = SafetyRules.result(clean)
        val caseStatus = SafetyRules.initialCaseStatus(result)
        val evidencePath = uploadEvidence(uid, id, evidenceLocalPath)
        check(owner() == uid) { "La sesión cambió. Vuelve a registrar la inspección." }

        val reference = services.database.collection(COLLECTION).document(id)
        val eventReference = reference.collection(EVENTS).document()
        val data = mapOf(
            "ownerUid" to uid,
            "inspectorName" to inspector,
            "workerName" to clean.workerName,
            "workerCode" to clean.workerCode,
            "area" to clean.area,
            "helmet" to clean.checklist.helmet,
            "glasses" to clean.checklist.glasses,
            "gloves" to clean.checklist.gloves,
            "boots" to clean.checklist.boots,
            "vest" to clean.checklist.vest,
            "requiresHarness" to clean.checklist.requiresHarness,
            "harness" to clean.checklist.harness,
            "result" to result,
            "caseStatus" to caseStatus,
            "riskLevel" to clean.riskLevel,
            "observation" to clean.observation,
            "correctiveAction" to clean.correctiveAction,
            "evidencePath" to evidencePath,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "resolvedAt" to if (caseStatus == SafetyRules.CLOSED) FieldValue.serverTimestamp() else null
        )
        val createdEvent = mapOf(
            "type" to "CREADA",
            "actorUid" to uid,
            "actorName" to inspector,
            "fromStatus" to "",
            "toStatus" to caseStatus,
            "note" to if (result == SafetyRules.COMPLIANT) "Checklist conforme." else clean.observation,
            "createdAt" to FieldValue.serverTimestamp()
        )

        try {
            services.database.batch().apply {
                set(reference, data)
                set(eventReference, createdEvent)
            }.commit().await()
        } catch (error: Exception) {
            // Si la escritura falla, se intenta quitar una evidencia que todavía no tiene ficha.
            if (evidencePath.isNotBlank()) FirebaseStorage.getInstance().reference.child(evidencePath).delete().await()
            throw error
        }
        return inspection(reference.get(Source.SERVER).await())
    }

    override suspend fun updateCase(
        inspection: SafetyInspection,
        nextStatus: String,
        correctiveAction: String,
        actorName: String
    ): SafetyInspection {
        val uid = owner()
        require(SafetyRules.canMove(inspection.caseStatus, nextStatus)) { "Ese cambio de estado no está permitido." }
        val note = SafetyRules.correctiveAction(correctiveAction)
        val actor = SafetyRules.workerName(actorName)
        val reference = services.database.collection(COLLECTION).document(inspection.id)
        val eventReference = reference.collection(EVENTS).document()
        val update = buildMap<String, Any> {
            put("caseStatus", nextStatus)
            put("correctiveAction", note)
            put("updatedAt", FieldValue.serverTimestamp())
            if (nextStatus == SafetyRules.RESOLVED) put("resolvedAt", FieldValue.serverTimestamp())
        }
        val event = mapOf(
            "type" to "ESTADO_ACTUALIZADO",
            "actorUid" to uid,
            "actorName" to actor,
            "fromStatus" to inspection.caseStatus,
            "toStatus" to nextStatus,
            "note" to note,
            "createdAt" to FieldValue.serverTimestamp()
        )
        services.database.batch().apply {
            update(reference, update)
            set(eventReference, event)
        }.commit().await()
        return inspection(reference.get(Source.SERVER).await())
    }

    override suspend fun downloadEvidence(inspection: SafetyInspection): File {
        val uid = owner()
        require(inspection.evidencePath.isNotBlank()) { "Esta inspección no tiene evidencia fotográfica." }
        val expected = Regex("seguridad/$uid/inspecciones/[a-f0-9-]{36}[.]jpg")
        require(inspection.evidencePath.matches(expected)) { "La ruta de evidencia no es válida." }
        val directory = File(context.cacheDir, "seguridad/$uid").apply { mkdirs() }
        val result = File(directory, "${inspection.id}.jpg")
        if (result.isFile) return result
        val temporary = File(directory, "${inspection.id}.tmp")
        try {
            FirebaseStorage.getInstance().reference.child(inspection.evidencePath).getFile(temporary).await()
            require(temporary.length() in 1 until MAX_IMAGE_SIZE) { "La evidencia descargada no es válida." }
            check(owner() == uid) { "La sesión cambió." }
            temporary.copyTo(result, overwrite = true)
        } finally {
            temporary.delete()
        }
        return result
    }

    private suspend fun uploadEvidence(uid: String, inspectionId: String, localPath: String): String {
        if (localPath.isBlank()) return ""
        val file = File(localPath).canonicalFile
        val allowedDirectory = File(context.filesDir, "documentos").canonicalFile
        require(file.toPath().startsWith(allowedDirectory.toPath()) && file.isFile && file.length() in 1 until MAX_IMAGE_SIZE) {
            "La foto no está disponible o supera 10 MB. Tómala nuevamente."
        }
        val path = "seguridad/$uid/inspecciones/$inspectionId.jpg"
        FirebaseStorage.getInstance().apply {
            maxUploadRetryTimeMillis = 60_000
            maxOperationRetryTimeMillis = 30_000
        }.reference.child(path).putFile(
            Uri.fromFile(file),
            StorageMetadata.Builder().setContentType("image/jpeg").build()
        ).await()
        return path
    }

    private fun inspection(document: DocumentSnapshot) = SafetyInspection(
        id = document.id,
        ownerUid = document.getString("ownerUid").orEmpty(),
        inspectorName = document.getString("inspectorName").orEmpty(),
        workerName = document.getString("workerName").orEmpty(),
        workerCode = document.getString("workerCode").orEmpty(),
        area = document.getString("area").orEmpty(),
        checklist = EppChecklist(
            helmet = document.getBoolean("helmet") ?: false,
            glasses = document.getBoolean("glasses") ?: false,
            gloves = document.getBoolean("gloves") ?: false,
            boots = document.getBoolean("boots") ?: false,
            vest = document.getBoolean("vest") ?: false,
            requiresHarness = document.getBoolean("requiresHarness") ?: false,
            harness = document.getBoolean("harness") ?: false
        ),
        result = document.getString("result").orEmpty(),
        caseStatus = document.getString("caseStatus").orEmpty(),
        riskLevel = document.getString("riskLevel").orEmpty(),
        observation = document.getString("observation").orEmpty(),
        correctiveAction = document.getString("correctiveAction").orEmpty(),
        evidencePath = document.getString("evidencePath").orEmpty(),
        createdAt = document.getTimestamp("createdAt")?.toDate()?.time ?: 0,
        updatedAt = document.getTimestamp("updatedAt")?.toDate()?.time ?: 0,
        resolvedAt = document.getTimestamp("resolvedAt")?.toDate()?.time ?: 0
    )

    private fun event(document: DocumentSnapshot) = SafetyEvent(
        id = document.id,
        type = document.getString("type").orEmpty(),
        actorUid = document.getString("actorUid").orEmpty(),
        actorName = document.getString("actorName").orEmpty(),
        fromStatus = document.getString("fromStatus").orEmpty(),
        toStatus = document.getString("toStatus").orEmpty(),
        note = document.getString("note").orEmpty(),
        createdAt = document.getTimestamp("createdAt")?.toDate()?.time ?: 0
    )

    private companion object {
        const val COLLECTION = "inspecciones_epp"
        const val EVENTS = "eventos"
        const val MAX_IMAGE_SIZE = 10 * 1024 * 1024L
    }
}
