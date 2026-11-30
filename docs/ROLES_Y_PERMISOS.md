# Roles y permisos — Siderúrgica Perú (v0.6.0)

Documento de referencia para HU13 (asistente IA y recomendaciones). Describe qué roles existen, dónde se definen y dónde se hacen cumplir en el código, y qué puede ver o hacer cada uno. Las rutas son relativas a `app-siderurgica/`.

> Paquete base: `app/src/main/java/pe/edu/unmsm/siderurgica/` (abreviado como `…/`).

---

## 1. Roles existentes

| Rol | Significado | Cómo se obtiene |
|---|---|---|
| `PENDIENTE` | Cuenta recién registrada, sin rol empresarial. No accede a datos de negocio. | Automático al registrarse |
| `VENTAS` | Área comercial: clientes, cotizaciones, pedidos, ventas, comprobantes. | Lo asigna un ADMIN |
| `ALMACEN` | Inventario y abastecimiento: stock, movimientos, proveedores, compras, recepción, documentos OCR. | Lo asigna un ADMIN |
| `RRHH` | Recursos humanos. **Hoy no tiene ningún permiso** (pensado para HU11 asistencia). | Lo asigna un ADMIN |
| `ADMIN` | Acceso total. Único que aprueba/cancela compras y configura presupuesto. | Lo asigna otro ADMIN |

Además del rol, la cuenta debe tener `activo == true` y el correo verificado. Si `activo` es `false`, todos los permisos se pierden aunque el rol sea ADMIN.

### Dónde se definen

| Capa | Archivo | Línea aprox. | Qué hay |
|---|---|---|---|
| Dominio (app) | `…/domain/model/UserProfile.kt` | 3 | `enum class Role { PENDIENTE, VENTAS, ALMACEN, RRHH, ADMIN }` |
| Dominio (app) | `…/domain/model/UserProfile.kt` | 12–14 | Permisos derivados: `canReadProducts`, `canManageProducts`, `canSell` |
| Datos (Firestore) | colección `usuarios/{uid}` | — | Campos `rol` (texto) y `activo` (bool) |
| Reglas Firestore | `firestore.rules` | 4–7, 12 | `verified()`, `profile()`, `roleIn(roles)`, `admin()`; lista válida de roles |

### Cómo se asigna un rol

1. Al registrarse, `FirestoreProfileRepository.loadRemote()` (`…/firebase/FirestoreProfileRepository.kt`, ~línea 24–41) crea `usuarios/{uid}` con `rol = "PENDIENTE"` y `activo = true`. Las reglas (`firestore.rules` 18–21) **solo** permiten crear el perfil con PENDIENTE.
2. Un ADMIN cambia `rol`/`activo` del documento (`firestore.rules` 22–27: el ADMIN puede tocar `nombre`, `rol`, `activo`; el usuario solo su `nombre`). No encontré una pantalla de administración de usuarios en la app: se hace desde la consola de Firebase.
3. El perfil se lee siempre del servidor (`Source.SERVER`) para no autorizar con un rol cacheado viejo (`FirestoreProfileRepository.kt` ~línea 34–37). Si el rol no está en el enum, se muestra error.

---

## 2. Permisos derivados en la app

Definidos en `…/domain/model/UserProfile.kt`:

| Propiedad | Roles | Uso |
|---|---|---|
| `canReadProducts` | ADMIN, VENTAS, ALMACEN | Ver catálogo/stock |
| `canManageProducts` | ADMIN, ALMACEN | Inventario, compras, proveedores, documentos, movimientos, notificaciones de stock |
| `canSell` | ADMIN, VENTAS | Cotizaciones, pedidos, ventas, histórico |

Todos exigen `active == true`.

---

## 3. Dónde se hace cumplir (3 niveles)

### 3.1 Interfaz (oculta opciones)

| Archivo | Línea aprox. | Control |
|---|---|---|
| `…/navigation/AppNavigation.kt` | 70–71 | Pestañas inferiores: "Ventas" si `canSell`, "Stock" si `canReadProducts` |
| `…/navigation/AppNavigation.kt` | 98–120 | Cada ruta del `NavHost` comprueba el permiso; si no, muestra `AccessUnavailable` |
| `…/ui/screens/home/HomeScreen.kt` | 24, 28–50 | Aviso para PENDIENTE; tarjetas según permiso |
| `…/ui/screens/home/HomeViewModel.kt` | 22–24 | Solo carga productos/cotizaciones si el rol lo permite |
| `…/ui/screens/home/MoreScreen.kt` | 35–47 | Menú "Más" según permiso; notificaciones solo para `canManageProducts` |
| `…/ui/screens/business/PurchaseScreen.kt` | 57, 78 | Aprobar/cancelar compras y editar presupuesto solo si `role == "ADMIN"` |
| `…/ui/screens/business/BusinessViewModel.kt` | 26 | Lee el rol actual con `repo.currentRole()` |

Rutas y permiso que exigen:

| Ruta | Pantalla | Permiso |
|---|---|---|
| `home`, `more`, `drafts` | Inicio, Más, Borradores | Cualquier usuario autenticado |
| `products` | Inventario | `canReadProducts` (edición si `canManageProducts`) |
| `quotes`, `orders`, `sales` | Gestión comercial | `canSell` |
| `legacy`, `legacyOrders`, `legacySales` | Histórico etapa anterior | `canSell` |
| `suppliers`, `documents`, `purchases`, `movements` | Proveedores, OCR, Compras, Movimientos | `canManageProducts` |

### 3.2 Repositorios / lógica (validación en transacción)

| Archivo | Línea aprox. | Control |
|---|---|---|
| `…/firebase/FirestoreBusinessRepository.kt` | 35 | `currentRole()` lee `usuarios/{uid}.rol` |
| `…/firebase/FirestoreBusinessRepository.kt` | 169 | `BUDGET_SET`: "Solo ADMIN configura el presupuesto." |
| `…/firebase/FirestoreBusinessRepository.kt` | 179 | `PURCHASE_STATE`: "Solo ADMIN autoriza o cancela compras." |
| `…/firebase/FirestoreBusinessRepository.kt` | `execute()` | Toda operación verifica que el `owner` sea el usuario actual |
| `…/worker/InventoryReviewWorker.kt` | 26 | Revisión de stock y token FCM solo para ADMIN/ALMACEN activos |
| `…/notifications/InventoryMessagingService.kt` | 13 | No muestra push si se cerró sesión o se revocó el rol |

### 3.3 Reglas de Firebase (la barrera real)

Aunque alguien salte la interfaz, Firestore y Storage rechazan la operación (`PERMISSION_DENIED`, mensaje en `…/ui/common/ErrorMessages.kt` línea 28).

**Lectura por colección (`firestore.rules`)**

| Colección | Línea | ADMIN | VENTAS | ALMACEN | RRHH / PENDIENTE |
|---|---|:-:|:-:|:-:|:-:|
| `usuarios/{uid}` (propio) | 16 | ✅ (todos) | ✅ propio | ✅ propio | ✅ propio |
| `productos` | 31 | ✅ | ✅ | ✅ | ❌ |
| `cotizaciones`, `pedidos`, `ventas` (v1) | 63, 134, 140 | ✅ | ✅ | ❌ | ❌ |
| `clientes_v2` | 231 | ✅ | ✅ | ❌ | ❌ |
| `cotizaciones_v2`, `pedidos_v2`, `ventas_v2` | 249, 271, 288 | ✅ | ✅ | ❌ | ❌ |
| `comprobantes_v2/{uid}` (propios) | 440 | ✅ | ✅ | ❌ | ❌ |
| `proveedores` | 146 | ✅ | ❌ | ✅ | ❌ |
| `compras_v2`, `presupuestos_compras` | 324, 349 | ✅ | ❌ | ✅ | ❌ |
| `recepciones_v2` (+ adjuntos) | 365, 378 | ✅ | ❌ | ✅ | ❌ |
| `movimientos_v2` | 405 | ✅ | ❌ | ✅ | ❌ |
| `documentos/{uid}` (OCR propios) | 161 | ✅ | ❌ | ✅ | ❌ |
| `operaciones_v2` (auditoría propia) | 240 | ✅ | ✅ | ✅ | ❌ |
| Cualquier otra ruta | 451 | ❌ | ❌ | ❌ | ❌ |

**Escrituras destacadas**

| Acción | Quién | Dónde |
|---|---|---|
| Crear producto | ADMIN, ALMACEN | `firestore.rules` 32 |
| Cambiar stock | Solo mediante un movimiento válido en la misma transacción (`v2Stock`, 425–431) | 41 |
| Movimiento ENTRADA/SALIDA/AJUSTE | ADMIN, ALMACEN | ~393 |
| Movimiento VENTA | ADMIN, VENTAS | ~394 |
| Movimiento COMPRA | ADMIN, ALMACEN | ~398 |
| Cotizaciones/pedidos/ventas/clientes | ADMIN, VENTAS | 232, 250–259, 272–280, 289 |
| Crear orden de compra, registrar recepción | ADMIN, ALMACEN | 325, 366 |
| Aprobar/rechazar/cancelar compra | Solo ADMIN | ~333–337 |
| Crear presupuesto del mes | Solo ADMIN | ~358 |

**Storage (`storage.rules`)**

| Ruta | Quién |
|---|---|
| `usuarios/{uid}/documentos/*.jpg` (OCR) | ADMIN, ALMACEN, solo su carpeta |
| `usuarios/{uid}/comprobantes/*.pdf` | ADMIN, VENTAS, solo su carpeta |
| `compras/{orderId}/*.jpg` | ADMIN, ALMACEN (sube solo quien recibió) |

---

## 4. Resumen por rol

| Rol | Puede | No puede |
|---|---|---|
| **ADMIN** | Todo lo de VENTAS y ALMACEN; aprobar/cancelar compras; configurar presupuesto; cambiar rol/activo de usuarios | — |
| **VENTAS** | Ver productos y stock; clientes; cotizaciones, pedidos, ventas, comprobantes; registrar movimiento VENTA al confirmar venta | Ver movimientos de stock, compras, proveedores, presupuesto, documentos OCR |
| **ALMACEN** | Inventario y movimientos; proveedores; crear órdenes de compra y registrar recepción; OCR; alertas push de stock | Ver clientes, cotizaciones, pedidos, ventas; aprobar compras; presupuesto (solo lectura) |
| **RRHH** | Solo su perfil (pendiente HU11) | Cualquier dato de negocio |
| **PENDIENTE** | Solo su perfil y el aviso de espera | Cualquier dato de negocio |

---

## 5. Impacto en HU13 (chat IA y recomendaciones)

1. **El chat consulta los datos con los mismos repositorios de la app**, con la sesión del usuario. Así las reglas de Firestore limitan lo que el asistente puede leer: un VENTAS no podrá traer compras aunque lo pida.
2. **Herramientas del chat por rol** (lo que se le ofrece al modelo):

   | Herramienta | ADMIN | VENTAS | ALMACEN | RRHH | PENDIENTE |
   |---|:-:|:-:|:-:|:-:|:-:|
   | Consultar stock / productos | ✅ | ✅ | ✅ | ❌ | ❌ |
   | Consultar cotizaciones, pedidos, ventas | ✅ | ✅ | ❌ | ❌ | ❌ |
   | Consultar compras, proveedores, movimientos | ✅ | ❌ | ✅ | ❌ | ❌ |
   | Procedimientos de la empresa | ✅ | ✅ (comerciales) | ✅ (almacén) | ✅ (generales) | ❌ |
   | Recomendaciones de reposición (IA 3) | ✅ | ❌ | ✅ | ❌ | ❌ |

3. **Recomendaciones de reposición**: necesitan `movimientos_v2` (historial de salidas por venta), que solo leen ADMIN y ALMACEN. Encaja bien: quien repone es almacén. Crear la orden de compra sugerida reutiliza `PURCHASE_CREATE` y solo ocurre si el usuario confirma.
4. **Historial del chat** (criterio "protegido por usuario y rol"): colección nueva, por ejemplo `asistente/{uid}/consultas/{id}`, con reglas nuevas: leer y crear solo el dueño y con rol activo distinto de PENDIENTE; sin update/delete. Hay que agregar ese `match` antes de la regla final de la línea 451.
5. **Permiso nuevo sugerido** en `UserProfile.kt`: `canUseAssistant` (ADMIN, VENTAS, ALMACEN, RRHH activos) para mostrar la entrada al chat en Inicio/Más.
