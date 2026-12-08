package pe.edu.unmsm.siderurgica

import org.junit.Assert.*
import org.junit.Test
import pe.edu.unmsm.siderurgica.domain.model.*
import pe.edu.unmsm.siderurgica.domain.rules.BusinessRules
import pe.edu.unmsm.siderurgica.firebase.FirestoreCollections
import java.io.File

class BusinessCodesTest {
    @Test fun listingKindsMapToV2Collections() {
        assertEquals("cotizaciones_v2", FirestoreCollections.forKind(RecordKind.QUOTES))
        assertEquals("pedidos_v2", FirestoreCollections.forKind(RecordKind.ORDERS))
        assertEquals("ventas_v2", FirestoreCollections.forKind(RecordKind.SALES))
        assertEquals("compras_v2", FirestoreCollections.forKind(RecordKind.PURCHASES))
        assertThrows(IllegalStateException::class.java) { FirestoreCollections.forKind(RecordKind.MOVEMENTS) }
    }

    /**
     * PENDIENTE: despachos_v2 (HU10) aún no tiene `match` en firestore.rules del repositorio.
     * Cuando se agregue la regla, quítalo de esta lista: el test fallará si se olvida.
     */
    private val collectionsWithoutRule = setOf(FirestoreCollections.DISPATCHES)

    /** Toda colección que escribe la app debe tener su `match` en firestore.rules (si no, la regla final la bloquea). */
    @Test fun everyCollectionHasAFirestoreRule() {
        val rules = listOf(File("firestore.rules"), File("../firestore.rules")).first { it.exists() }.readText()
        FirestoreCollections::class.java.declaredFields
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .map { it.get(null) as String }
            .forEach { name ->
                val hasRule = rules.contains("match /$name/")
                if (name in collectionsWithoutRule) assertFalse("$name ya tiene regla: quítalo de collectionsWithoutRule", hasRule)
                else assertTrue("Falta match /$name en firestore.rules", hasRule)
            }
    }

    @Test fun everyActionHasAQueueLabel() {
        CommandAction::class.java.declaredFields
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .map { it.get(null) as String }
            .forEach { assertTrue("Sin etiqueta: $it", it in CommandAction.labels) }
    }

    @Test fun manualMovementRequiresManualTypeAndReason() {
        BusinessRules.manualMovement(MovementType.IN, "Inventario físico")
        assertThrows(IllegalArgumentException::class.java) { BusinessRules.manualMovement(MovementType.SALE, "Inventario físico") }
        assertThrows(IllegalArgumentException::class.java) { BusinessRules.manualMovement(MovementType.OUT, "abc") }
    }
}
