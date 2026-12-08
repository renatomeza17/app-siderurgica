package pe.edu.unmsm.siderurgica.domain.model

/** HU11 · asistencias_v2/{uid}_{AAAA-MM-DD}: una marcación de ingreso y salida por persona y día. */
data class Attendance(val id: String = "", val uid: String = "", val name: String = "", val date: String = "",
    val checkIn: Long = 0, val checkOut: Long = 0, val status: String = "", val lateMinutes: Long = 0)

/** HU11 · incidencias_v2/{id}: tardanza, falta, permiso u otra, registrada por RRHH o ADMIN. */
data class Incident(val id: String = "", val employeeUid: String = "", val employeeName: String = "", val date: String = "",
    val type: String = "", val description: String = "", val evidence: String = "", val registeredBy: String = "",
    val createdAt: Long = 0)

/** Persona con rol empresarial activo, para que RRHH elija a quién registrar una incidencia. */
data class Employee(val uid: String = "", val name: String = "", val role: String = "")
