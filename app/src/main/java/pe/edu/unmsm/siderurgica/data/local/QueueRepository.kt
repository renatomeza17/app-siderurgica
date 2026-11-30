package pe.edu.unmsm.siderurgica.data.local

import android.content.Context
import androidx.work.*
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import pe.edu.unmsm.siderurgica.firebase.FirebaseServices
import pe.edu.unmsm.siderurgica.worker.PendingSyncWorker
import java.util.UUID
import java.util.concurrent.TimeUnit

class QueueRepository(
    private val context: Context,
    private val dao: LocalDao,
    private val services: FirebaseServices
) {
    fun owner(): String = services.auth.currentUser?.uid ?: error("Inicia sesión.")


    fun observe(): Flow<List<PendingOperation>> = dao.observe(owner())

    suspend fun save(
        kind: String, title: String, value: Any, send: Boolean,
        id: String = UUID.randomUUID().toString()
    ): String {
        val uid = owner()
        dao.insert(
            PendingOperation(
                id, uid, kind,
                title, Gson().toJson(value), if (send) "PENDIENTE" else "BORRADOR",
                System.currentTimeMillis()
            )
        )
        if (send) schedule(uid)
        return id
    }

    suspend fun purchaseReceipt(
        command: pe.edu.unmsm.siderurgica.domain.model.BusinessCommand,
        imagePath: String
    ) {
        require(command.action == "PURCHASE_RECEIVE")
        val uid = owner();
        val id = UUID.randomUUID().toString();
        val now = System.currentTimeMillis()
        val operations = mutableListOf(
            PendingOperation(
                id,
                uid,
                "BUSINESS",
                "Recepción de compra",
                Gson().toJson(command),
                "PENDIENTE",
                now
            )
        )
        if (imagePath.isNotBlank()) operations.add(
            PendingOperation(
                UUID.randomUUID().toString(),
                uid,
                "PURCHASE_PHOTO",
                "Foto de la entrega",
                Gson().toJson(
                    pe.edu.unmsm.siderurgica.domain.model.PurchasePhoto(
                        command.target,
                        imagePath,
                        id
                    )
                ),
                "PENDIENTE",
                now + 1
            )
        )
        // A Room @Insert of a list is transactional: receipt and optional photo survive together.
        dao.insertOperations(operations)
        schedule(uid)
    }

    /**
     * HU10: entrega + evidencia (foto o firma) en una sola transacción de Room. Si no hay internet, ambas quedan
     * PENDIENTE con la hora y posición reales ya capturadas en el payload; WorkManager las envía en orden.
     */
    suspend fun dispatchDelivery(
        command: pe.edu.unmsm.siderurgica.domain.model.BusinessCommand,
        imagePath: String
    ) {
        require(command.action == "DISPATCH_DELIVER")
        pe.edu.unmsm.siderurgica.domain.rules.DispatchRules.evidence(command.evidence, imagePath.isNotBlank())
        val uid = owner()
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val operations = listOf(
            PendingOperation(
                id, uid, "BUSINESS", "Entrega de despacho · " + command.client.ifBlank { command.target.take(12) },
                Gson().toJson(command), "PENDIENTE", now
            ),
            PendingOperation(
                UUID.randomUUID().toString(), uid, "DISPATCH_PHOTO",
                if (command.evidence == "FIRMA") "Firma del receptor" else "Foto de la entrega",
                Gson().toJson(
                    pe.edu.unmsm.siderurgica.domain.model.DispatchPhoto(
                        command.target, imagePath, command.evidence, id
                    )
                ),
                "PENDIENTE", now + 1
            )
        )
        // Un @Insert de lista es transaccional: la entrega y su evidencia sobreviven juntas.
        dao.insertOperations(operations)
        schedule(uid)
    }

    suspend fun enqueue(id: String) {
        val uid = owner()
        dao.enqueue(id, uid)
        schedule(uid)
    }

    suspend fun delete(id: String) {
        dao.delete(id, owner())
    }

    fun schedule(uid: String = owner()) {
        val work = OneTimeWorkRequestBuilder<PendingSyncWorker>()
            .setInputData(workDataOf("owner" to uid))
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(
                    NetworkType.CONNECTED
                ).build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "firebase-sync-$uid",
            ExistingWorkPolicy.APPEND_OR_REPLACE, work
        )
    }




    fun cancel(uid: String) {
        WorkManager.getInstance(context).cancelUniqueWork("firebase-sync-$uid")
        WorkManager.getInstance(context).cancelUniqueWork("inventory-$uid")
        context.getSharedPreferences("inventory-notifications", Context.MODE_PRIVATE).edit()
            .remove("authorizedOwner").apply()
        context.getSystemService(android.app.NotificationManager::class.java).cancelAll()
    }

    fun inventory(uid: String) {
        pe.edu.unmsm.siderurgica.worker.InventoryReviewWorker.schedule(context, uid)
    }
}
