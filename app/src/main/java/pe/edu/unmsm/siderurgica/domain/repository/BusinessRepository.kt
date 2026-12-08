package pe.edu.unmsm.siderurgica.domain.repository
import pe.edu.unmsm.siderurgica.domain.model.*
interface BusinessRepository {
    suspend fun records(kind: String): List<BusinessRecord>
    suspend fun clients(): List<BusinessClient>
    suspend fun purchaseBudget(period: String): PurchaseBudget
    suspend fun currentRole(): String
    suspend fun movements(): List<StockMovement>
    suspend fun dispatches(): List<Dispatch>
    /** HU11. all = true para RRHH/ADMIN (últimos 31 días de todo el personal); si no, solo las propias. */
    suspend fun attendance(all: Boolean): List<Attendance>
    suspend fun incidents(all: Boolean): List<Incident>
    suspend fun employees(): List<Employee>
    suspend fun execute(id: String, owner: String, command: BusinessCommand)
}
