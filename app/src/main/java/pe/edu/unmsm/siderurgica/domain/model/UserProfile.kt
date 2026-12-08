package pe.edu.unmsm.siderurgica.domain.model

enum class Role { PENDIENTE, VENTAS, ALMACEN, RRHH, ADMIN }
data class UserProfile(
    val uid: String,
    val email: String,
    val displayName: String,
    val role: Role,
    val active: Boolean,
    val cached: Boolean = false
) {
    val canReadProducts get() = active && role in setOf(Role.ADMIN, Role.VENTAS, Role.ALMACEN)
    val canManageProducts get() = active && role in setOf(Role.ADMIN, Role.ALMACEN)
    val canSell get() = active && role in setOf(Role.ADMIN, Role.VENTAS)
    /** Registra salida y entrega. VENTAS solo prepara el despacho y adjunta el comprobante. */
    
    val canDispatch get() = active && role in setOf(Role.ADMIN, Role.ALMACEN)
    /** ADMIN, RRHH y ALMACÉN pueden registrar y dar seguimiento a inspecciones de EPP. */
    val canManageSafety get() = active && role in setOf(Role.ADMIN, Role.RRHH, Role.ALMACEN)
    val canViewDispatch get() = canDispatch || canSell
    /** HU11: todo el personal con rol empresarial marca su propia asistencia. */
    val canMarkAttendance get() = active && role in setOf(Role.ADMIN, Role.VENTAS, Role.ALMACEN, Role.RRHH)
    /** HU11: RRHH y ADMIN ven la asistencia de todos y registran faltas e incidencias. */
    val canManageAttendance get() = active && role in setOf(Role.ADMIN, Role.RRHH)
}
data class AuthAccount(val uid: String, val email: String, val verified: Boolean)
