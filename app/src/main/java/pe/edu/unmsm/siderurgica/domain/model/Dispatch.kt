package pe.edu.unmsm.siderurgica.domain.model

/** Línea de despacho: solo nombre y cantidad. Nunca precios ni importes. */
data class DispatchLine(val name: String = "", val quantity: Long = 0)

/** Posición capturada por el teléfono en el momento de la acción (aunque se sincronice después). */
data class GeoStamp(val latitude: Double = 0.0, val longitude: Double = 0.0, val accuracyMeters: Double = 0.0,
    val capturedAt: Long = 0, val by: String = "")

/** despachos_v2/{ventaId}: relación 1 a 1 con la venta. */
data class Dispatch(val id: String = "", val client: String = "", val ruc: String = "",
    val lines: List<DispatchLine> = emptyList(), val status: String = "", val receiptType: String = "",
    val departure: GeoStamp? = null, val delivery: GeoStamp? = null, val receiver: String = "",
    val evidence: String = "", val createdAt: Long = 0, val updatedAt: Long = 0)

/** Foto o firma de la entrega; se sube como operación separada y dependiente de la entrega. */
data class DispatchPhoto(val saleId: String = "", val imagePath: String = "", val kind: String = "FOTO",
    val deliveryOperation: String = "")
