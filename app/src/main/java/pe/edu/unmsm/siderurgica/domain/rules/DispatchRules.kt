package pe.edu.unmsm.siderurgica.domain.rules

/** Reglas puras del despacho: máquina de estados, coordenadas, receptor y evidencia. */
object DispatchRules {
    const val PENDING = "PENDIENTE"
    const val EN_ROUTE = "EN_RUTA"
    const val DELIVERED = "ENTREGADO"
    val receiptTypes = listOf("BOLETA", "FACTURA")
    val evidenceKinds = listOf("FOTO", "FIRMA")
    private const val CLOCK_SKEW_MS = 5 * 60 * 1000L

    /** PENDIENTE → EN_RUTA → ENTREGADO. Sin saltos ni retrocesos. */
    fun canMove(from: String, to: String) =
        (from == PENDING && to == EN_ROUTE) || (from == EN_ROUTE && to == DELIVERED)

    fun target(saleId: String) {
        require(saleId.matches(Regex("[a-f0-9-]{36}"))) { "Despacho inválido." }
    }

    fun location(latitude: Double, longitude: Double, accuracyMeters: Double, capturedAt: Long,
                 now: Long = System.currentTimeMillis()) {
        require(latitude.isFinite() && longitude.isFinite() && accuracyMeters.isFinite()) { "Ubicación inválida. Vuelve a intentar." }
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Las coordenadas están fuera de rango." }
        require(!(latitude == 0.0 && longitude == 0.0)) { "No se obtuvo una ubicación real. Activa el GPS e intenta de nuevo." }
        require(accuracyMeters in 0.0..100_000.0) { "La precisión de la ubicación no es válida." }
        require(capturedAt in 1..(now + CLOCK_SKEW_MS)) { "La hora de captura de la ubicación no es válida." }
    }

    fun receiver(name: String): String {
        val clean = name.trim()
        require(clean.length in 2..120) { "Escribe el nombre del receptor (2 a 120 caracteres)." }
        return clean
    }

    fun evidenceKind(kind: String) {
        require(kind in evidenceKinds) { "Indica si la evidencia es foto o firma." }
    }

    /** Al menos una evidencia (foto o firma) y archivo disponible. */
    fun evidence(kind: String, hasFile: Boolean) {
        evidenceKind(kind)
        require(hasFile) { "Adjunta la foto o dibuja la firma del receptor." }
    }

    fun start(status: String, receiptType: String) {
        require(status == PENDING) { "El despacho ya salió o cambió de estado. Actualiza el listado." }
        require(receiptType in receiptTypes) { "Falta validar el comprobante. Ventas debe subirlo antes de registrar la salida." }
    }

    fun deliver(status: String) {
        require(status == EN_ROUTE) { "Primero registra la salida. Solo un despacho en ruta puede entregarse." }
    }
}
