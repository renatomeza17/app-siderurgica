package pe.edu.unmsm.siderurgica.domain.rules

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Reglas puras de la asistencia (HU11): día, tardanza, orden ingreso → salida e incidencias. */
object AttendanceRules {
    const val ON_TIME = "PUNTUAL"
    const val LATE = "TARDANZA"
    val zone: ZoneId = ZoneId.of("America/Lima")
    /** Hora de ingreso. Desde 08:16 es tardanza. */
    val startTime: LocalTime = LocalTime.of(8, 15)
    val incidentTypes = listOf("TARDANZA", "FALTA", "PERMISO", "OTRO")
    private const val CLOCK_SKEW_MS = 5 * 60 * 1000L
    /** Una marcación hecha sin internet puede sincronizarse hasta 7 días después. */
    private const val MAX_DELAY_MS = 7 * 24 * 60 * 60 * 1000L

    /** Día de la marcación en hora de Perú, AAAA-MM-DD. */
    fun date(time: Long): String = Instant.ofEpochMilli(time).atZone(zone).toLocalDate().toString()

    fun recordId(uid: String, date: String) = "${uid}_$date"

    fun lateMinutes(time: Long): Long {
        val local = Instant.ofEpochMilli(time).atZone(zone).toLocalTime().truncatedTo(ChronoUnit.MINUTES)
        return if (local.isAfter(startTime)) Duration.between(startTime, local).toMinutes() else 0
    }

    fun status(time: Long) = if (lateMinutes(time) > 0) LATE else ON_TIME

    /** La hora la pone el teléfono al marcar; no puede venir del futuro ni ser demasiado antigua. */
    fun time(capturedAt: Long, now: Long = System.currentTimeMillis()) {
        require(capturedAt in (now - MAX_DELAY_MS)..(now + CLOCK_SKEW_MS)) { "La hora de la marcación no es válida. Revisa la fecha y hora del teléfono." }
    }

    fun checkIn(alreadyMarked: Boolean) {
        require(!alreadyMarked) { "Ya marcaste tu ingreso de hoy." }
    }

    /** checkIn y checkOut en milisegundos; 0 significa que aún no se marcó. */
    fun checkOut(checkIn: Long, checkOut: Long, at: Long) {
        require(checkIn > 0) { "Primero marca tu ingreso de hoy." }
        require(checkOut == 0L) { "Ya marcaste tu salida de hoy." }
        require(at >= checkIn) { "La salida no puede ser anterior al ingreso." }
    }

    fun day(value: String, today: LocalDate = LocalDate.now(zone)): String {
        val clean = value.trim()
        val parsed = if (clean.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) runCatching { LocalDate.parse(clean) }.getOrNull() else null
        require(parsed != null) { "Escribe la fecha como AAAA-MM-DD." }
        require(!parsed.isAfter(today)) { "La incidencia no puede tener fecha futura." }
        return clean
    }

    fun incidentType(type: String) {
        require(type in incidentTypes) { "Elige el tipo de incidencia." }
    }

    fun description(text: String): String {
        val clean = text.trim()
        require(clean.length in 5..500) { "Describe la incidencia (5 a 500 caracteres). Puedes dictarla con el micrófono." }
        return clean
    }

    /** Evidencia opcional en texto: n.º de certificado, papeleta, documento, etc. */
    fun evidence(text: String): String {
        val clean = text.trim()
        require(clean.length <= 300) { "La evidencia admite hasta 300 caracteres." }
        return clean
    }

    fun employee(uid: String) {
        require(uid.isNotBlank()) { "Selecciona a la persona." }
    }
}
