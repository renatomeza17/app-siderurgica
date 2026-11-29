package pe.edu.unmsm.siderurgica.firebase

import android.content.Context
import android.net.Uri
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.tasks.await
import pe.edu.unmsm.siderurgica.data.local.LocalDao
import pe.edu.unmsm.siderurgica.domain.model.DispatchPhoto
import pe.edu.unmsm.siderurgica.domain.rules.DispatchRules
import java.io.File

/** Sube la foto o firma de una entrega como operación separada y dependiente (patrón de PurchaseEvidenceRepository). */
class DispatchEvidenceRepository(private val context: Context, private val services: FirebaseServices, private val dao: LocalDao) {
    suspend fun upload(id: String, owner: String, c: DispatchPhoto) {
        require(services.auth.currentUser?.uid == owner) { "Inicia sesión con la cuenta que registró la entrega." }
        DispatchRules.target(c.saleId)
        DispatchRules.evidenceKind(c.kind)
        val dependency = dao.operation(c.deliveryOperation, owner)
        when {
            dependency == null || dependency.status == "ENVIADO" -> Unit
            dependency.status == "ERROR" -> error("La entrega falló. Corrige la entrega primero; la evidencia no se envía sola.")
            // Transitorio: WorkManager reintenta cuando la entrega ya esté confirmada.
            else -> throw java.io.IOException("Esperando la confirmación de la entrega.")
        }
        val dispatch = services.database.collection("despachos_v2").document(c.saleId)
        val snapshot = dispatch.get(Source.SERVER).await()
        require(snapshot.getString("status") == DispatchRules.DELIVERED && snapshot.getString("entrega.by") == owner
            && snapshot.getString("lastOperation") == c.deliveryOperation) { "La evidencia no corresponde a esta entrega." }
        val meta = dispatch.collection("adjuntos").document(id)
        if (meta.get(Source.SERVER).await().exists()) return
        val file = File(c.imagePath).canonicalFile
        val directory = File(context.filesDir, "documentos").canonicalFile
        require(file.toPath().startsWith(directory.toPath()) && file.isFile && file.length() in 1 until 10 * 1024 * 1024) {
            "La imagen no está disponible o supera 10 MB. La entrega conserva su registro." }
        val path = "despachos/${c.saleId}/$id.jpg"
        val storage = FirebaseStorage.getInstance().apply { maxUploadRetryTimeMillis = 60_000; maxOperationRetryTimeMillis = 30_000 }
        storage.reference.child(path).putFile(Uri.fromFile(file), StorageMetadata.Builder().setContentType("image/jpeg").build()).await()
        check(services.auth.currentUser?.uid == owner) { "La sesión cambió. Reintenta la evidencia con la cuenta original." }
        services.database.runTransaction { tx ->
            if (!tx.get(meta).exists()) tx.set(meta, mapOf("owner" to owner, "storagePath" to path,
                "deliveryOperation" to c.deliveryOperation, "kind" to c.kind, "createdAt" to FieldValue.serverTimestamp()))
        }.await()
    }

    suspend fun download(saleId: String): File {
        val uid = services.auth.currentUser?.uid ?: error("Inicia sesión.")
        DispatchRules.target(saleId)
        val dir = File(context.cacheDir, "despachos/$uid").apply { mkdirs() }
        val file = File(dir, "$saleId.jpg")
        if (file.isFile) return file
        val records = services.database.collection("despachos_v2").document(saleId).collection("adjuntos").limit(1).get(Source.SERVER).await()
        val path = records.documents.firstOrNull()?.getString("storagePath")
            ?: error("No hay evidencia confirmada. Si la adjuntaste, revisa su envío en Borradores.")
        require(path.matches(Regex("despachos/$saleId/[a-f0-9-]{36}[.]jpg")))
        val temp = File(dir, "$saleId.tmp")
        try {
            FirebaseStorage.getInstance().reference.child(path).getFile(temp).await()
            require(temp.length() in 1 until 10 * 1024 * 1024)
            check(services.auth.currentUser?.uid == uid) { "La sesión cambió." }
            temp.copyTo(file, overwrite = true)
        } finally { temp.delete() }
        return file
    }
}
