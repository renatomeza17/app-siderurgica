package pe.edu.unmsm.siderurgica.ui.screens.dispatch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pe.edu.unmsm.siderurgica.data.local.QueueRepository
import pe.edu.unmsm.siderurgica.data.location.LocationProvider
import pe.edu.unmsm.siderurgica.domain.model.*
import pe.edu.unmsm.siderurgica.domain.repository.BusinessRepository
import pe.edu.unmsm.siderurgica.domain.rules.DispatchRules
import pe.edu.unmsm.siderurgica.ui.common.userMessage

data class DispatchState(val dispatches: List<Dispatch> = emptyList(), val unprepared: List<BusinessRecord> = emptyList(),
    val busy: Boolean = false, val message: String = "", val saved: Int = 0)

class DispatchViewModel(private val repo: BusinessRepository, private val queue: QueueRepository,
                        private val location: LocationProvider) : ViewModel() {
    private val mutable = MutableStateFlow(DispatchState())
    val state = mutable.asStateFlow()

    /** VENTAS/ADMIN además consultan las ventas confirmadas sin despacho (ALMACEN no puede leer ventas_v2). */
    fun refresh(canSell: Boolean) = action {
        val dispatches = repo.dispatches()
        val unprepared = if (canSell) repo.records("sales").filter { s -> s.status == "CONFIRMADA" && dispatches.none { it.id == s.id } } else emptyList()
        mutable.value = mutable.value.copy(dispatches = dispatches, unprepared = unprepared)
    }
    fun report(message: String) { mutable.value = mutable.value.copy(message = message) }
    fun clearMessage() { mutable.value = mutable.value.copy(message = "") }

    /** "Preparar despacho" para ventas confirmadas antes de HU10. */
    fun prepare(sale: BusinessRecord) = action {
        DispatchRules.target(sale.id)
        queue.save("BUSINESS", "Preparar despacho · ${sale.client}",
            BusinessCommand(action = "DISPATCH_PREPARE", target = sale.id, client = sale.client, ruc = sale.ruc), true)
        done("Preparación en cola. Revisa Borradores y actualiza el listado cuando figure ENVIADO.")
    }

    fun start(dispatch: Dispatch) = action {
        DispatchRules.start(dispatch.status, dispatch.receiptType)
        val fix = location.current()
        DispatchRules.location(fix.latitude, fix.longitude, fix.accuracyMeters, fix.capturedAt)
        queue.save("BUSINESS", "Salida de despacho · ${dispatch.client}", BusinessCommand(action = "DISPATCH_START",
            target = dispatch.id, client = dispatch.client, ruc = dispatch.ruc, latitude = fix.latitude,
            longitude = fix.longitude, accuracyMeters = fix.accuracyMeters, capturedAt = fix.capturedAt), true)
        done("Salida registrada con tu ubicación (±${fix.accuracyMeters.toInt()} m). Se envía en cuanto haya conexión; revisa Borradores.")
    }

    fun deliver(dispatch: Dispatch, receiver: String, evidenceKind: String, imagePath: String) = action {
        DispatchRules.deliver(dispatch.status)
        val name = DispatchRules.receiver(receiver)
        DispatchRules.evidence(evidenceKind, imagePath.isNotBlank())
        val fix = location.current()
        DispatchRules.location(fix.latitude, fix.longitude, fix.accuracyMeters, fix.capturedAt)
        queue.dispatchDelivery(BusinessCommand(action = "DISPATCH_DELIVER", target = dispatch.id, client = dispatch.client,
            ruc = dispatch.ruc, latitude = fix.latitude, longitude = fix.longitude, accuracyMeters = fix.accuracyMeters,
            capturedAt = fix.capturedAt, receiver = name, evidence = evidenceKind), imagePath)
        done("Entrega guardada con tu ubicación y la evidencia. Se sincroniza sin duplicados al reconectar; revisa Borradores.")
    }

    private fun done(message: String) { mutable.value = mutable.value.copy(saved = mutable.value.saved + 1, message = message) }
    private fun action(block: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, message = "")
        viewModelScope.launch {
            try { block() } catch (e: Exception) { if (e is CancellationException) throw e; mutable.value = mutable.value.copy(message = userMessage(e)) }
            finally { mutable.value = mutable.value.copy(busy = false) }
        }
    }
}
