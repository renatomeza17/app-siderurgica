# HU13 · Asistente IA con Gemini (IA 2) y recomendaciones de reposición (IA 3)

Este documento explica qué se implementó para HU13, cómo funciona y qué hace cada archivo. Las rutas son relativas a `app-siderurgica/` y el paquete base es `app/src/main/java/pe/edu/unmsm/siderurgica/` (abreviado `…/`).

Criterios de aceptación cubiertos:

| Criterio (backlog) | Cómo se cumple |
|---|---|
| Chat con LLM para consultar stock, pedidos y procedimientos (IA 2) | Globo **IA** con chat; Gemini consulta datos reales mediante *function calling*. |
| Recomendaciones de reposición basadas en stock, demanda e historial (IA 3) | `RestockAdvisor` calcula con fórmula; el chat las explica y las muestra en tarjetas. |
| Las respuestas indican su fuente interna y no ejecutan cambios sin confirmación | Cada respuesta muestra "Fuente: …" (registrada por la app, no inventada por el modelo). Todas las herramientas son de solo lectura; para comprar se abre la pantalla Compras, donde el usuario confirma. |
| Historial de consultas protegido por usuario y rol | Las herramientas se filtran por rol y Firestore vuelve a validar. El historial se guarda en memoria por sesión y se borra al cambiar de usuario. *(Persistencia en Firestore: pendiente.)* |

---

## 1. Cómo funciona (flujo)

```
Usuario escribe ──► AssistantViewModel ──► GeminiAssistant.ask()
                                              │
                                              ├─ 1. Envía pregunta + historial + herramientas permitidas al rol
                                              │      (Firebase AI Logic → Gemini; App Check adjunta un token)
                                              │
                                              ├─ 2. Gemini responde con una "llamada a función"
                                              │      ej. consultar_stock(filtro = "BAJO")
                                              │
                                              ├─ 3. AssistantDataSource ejecuta esa consulta con los
                                              │      repositorios existentes y la sesión del usuario
                                              │      (Firestore aplica sus reglas por rol)
                                              │
                                              ├─ 4. Se devuelve el resultado (JSON) a Gemini  (máx. 4 rondas)
                                              │
                                              └─ 5. Gemini redacta la respuesta final en español
                                                     + la app añade las fuentes y las tarjetas de reposición
```

Puntos clave:

- **Gemini nunca accede a Firestore directamente.** Solo ve lo que la app le entrega al ejecutar una herramienta.
- **Doble control de rol:** `AssistantPolicy` decide qué herramientas se le ofrecen a Gemini, y las reglas de Firestore bloquean cualquier lectura no permitida.
- **Las cantidades de reposición no las inventa el LLM:** las calcula `RestockAdvisor` y Gemini solo las explica.

---

## 2. Archivos nuevos

### Dominio (`…/domain/assistant/`): reglas puras, sin Android ni Firebase

| Archivo | Función |
|---|---|
| `AssistantPolicy.kt` | Define las 7 herramientas del asistente (`AssistantTool`: stock, comercial, compras, proveedores, movimientos, procedimientos, reposición), con su nombre de función para Gemini y su texto de fuente. Contiene la **matriz de acceso por rol** (`toolsFor`), si un usuario puede usar el asistente (`canUse`: rol activo distinto de PENDIENTE) y las preguntas sugeridas por rol. |
| `Procedures.kt` | `ProcedureTopic`: 12 procedimientos internos (cotización, pedido, venta, orden de compra, recepción, movimientos, proveedores, OCR, sincronización, roles…) redactados a partir de las reglas reales del código (`BusinessRules`, `PurchaseRules`, `SalesRules`). Cada uno indica qué roles pueden verlo. |
| `RestockAdvisor.kt` | **IA 3.** Calcula qué reponer y cuánto. Fórmula: demanda diaria = (VENTA + SALIDA de los últimos 30 días) / 30; disponible = stock − comprometido en pedidos APROBADOS + compras APROBADAS en camino; punto de reorden = demanda × 7 días de entrega + stock mínimo; si disponible ≤ punto de reorden, sugiere comprar hasta cubrir 7 + 15 días + mínimo. Asigna prioridad ALTA/MEDIA/BAJA y un motivo legible. |

### Datos (`…/data/assistant/`): conexión con Gemini y con los repositorios

| Archivo | Función |
|---|---|
| `GeminiAssistant.kt` | **La conexión con la IA.** Crea el modelo con `Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(...)` usando `BuildConfig.GEMINI_MODEL`, las instrucciones del sistema (responder en español, usar solo datos de herramientas, no ejecutar cambios) y las declaraciones de función (`FunctionDeclaration`) permitidas para el rol. Ejecuta el ciclo pregunta → llamada a función → resultado → respuesta (máximo 4 rondas) y devuelve `AssistantReply` (texto, fuentes, recomendaciones e historial). Guarda un modelo por usuario/rol para no recrearlo en cada mensaje. |
| `AssistantDataSource.kt` | Ejecuta las herramientas que pide Gemini. Verifica el rol, consulta con `CommerceRepository`, `BusinessRepository` y `FirestoreSupplierRepository` y arma un JSON compacto (máximo 30 registros, montos en soles). **Solo lectura.** Si una consulta falla, devuelve `{"error": …}` para que Gemini lo explique sin romper el chat. Para ALMACEN calcula la reposición sin pedidos, porque las reglas no le permiten leer `pedidos_v2`. |

### Interfaz (`…/ui/assistant/`)

| Archivo | Función |
|---|---|
| `AssistantViewModel.kt` | Estado del chat (mensajes, ocupado). Envía preguntas a `GeminiAssistant`, conserva el historial de la conversación, lo borra al cambiar de usuario o al tocar "Nueva conversación" y traduce los errores (App Check, cuota, bloqueo, etc.) a mensajes comprensibles. Registra el error completo en Logcat con la etiqueta `AsistenteIA`. |
| `AssistantBubble.kt` | Globo flotante **IA** (abajo a la derecha, sobre "Más"); solo aparece si el rol puede usar el asistente. Al tocarlo abre un panel inferior con el chat: burbujas, preguntas sugeridas, indicador "Consultando datos…", línea de **Fuente** bajo cada respuesta, tarjetas de reposición con prioridad y botón **Revisar en Compras**. |

### Pruebas y documentación

| Archivo | Función |
|---|---|
| `app/src/test/java/pe/edu/unmsm/siderurgica/AssistantRulesTest.kt` | 7 pruebas unitarias: acceso por rol, procedimientos por rol y cálculo de reposición (demanda, compras en camino, pedidos comprometidos, agotados, movimientos antiguos). |
| `docs/ROLES_Y_PERMISOS.md` | Mapa de roles y permisos del proyecto, con la tabla de herramientas del asistente por rol. |
| `docs/IA_GEMINI.md` | Este documento. |

---

## 3. Archivos modificados

| Archivo | Cambio | Por qué |
|---|---|---|
| `app/build.gradle.kts` | `GEMINI_MODEL` (leído de `local.properties`, por defecto `gemini-2.5-flash`) → `BuildConfig.GEMINI_MODEL`. Dependencias: `firebase-ai:18.2.0`, `kotlinx-serialization-json:1.9.0`, `firebase-appcheck`, `firebase-appcheck-debug` y `firebase-appcheck-playintegrity` (20.1.0). | SDK de Gemini, el JSON que usa su API de funciones y App Check, que AI Logic exige. |
| `…/SiderurgicaApp.kt` | `installAppCheck()`: proveedor de **depuración** en builds debug y **Play Integrity** en release. | Sin token válido, AI Logic responde "Firebase App Check token is invalid". |
| `…/di/AppModule.kt` | 3 registros Koin: `AssistantDataSource`, `GeminiAssistant`, `AssistantViewModel`. | Inyección de dependencias. |
| `…/navigation/AppNavigation.kt` | `floatingActionButton = { AssistantBubble(profile, ::navigate) }` en el `Scaffold` principal. | Muestra el globo en todas las pantallas del usuario autenticado. |

No se eliminó ningún archivo ni se cambió lógica existente de ventas, inventario o compras.

---

## 4. Herramientas que puede usar Gemini

| Función | Qué devuelve | ADMIN | VENTAS | ALMACEN | RRHH |
|---|---|:-:|:-:|:-:|:-:|
| `consultar_stock` | Productos, stock, mínimo, estado (NORMAL/BAJO/AGOTADO) | ✅ | ✅ | ✅ | ❌ |
| `consultar_comercial` | Cotizaciones, pedidos o ventas por estado/cliente | ✅ | ✅ | ❌ | ❌ |
| `consultar_compras` | Órdenes de compra y presupuesto del mes | ✅ | ❌ | ✅ | ❌ |
| `consultar_proveedores` | Proveedores registrados | ✅ | ❌ | ✅ | ❌ |
| `consultar_movimientos` | Historial de movimientos y totales por tipo | ✅ | ❌ | ✅ | ❌ |
| `consultar_procedimiento` | Pasos de un procedimiento permitido al rol | ✅ | ✅ | ✅ | ✅ |
| `recomendar_reposicion` | Recomendaciones de `RestockAdvisor` | ✅ | ❌ | ✅ | ❌ |

PENDIENTE o cuentas inactivas: sin asistente (no ven el globo).

---

## 5. Configuración necesaria (una vez por proyecto / por equipo)

1. **Firebase Console > AI Logic:** habilitar **Gemini Developer API**.
2. **App Check (pruebas):** ejecutar la app en debug, copiar de Logcat el valor de `Firebase App Check debug token: …` y registrarlo en **App Check > Apps > ⋮ > Administrar tokens de depuración**. Cada emulador o PC de cada compañero tiene su propio token.
3. **App Check (Play Store, HU14):** registrar la huella SHA-256 de la firma de release y activar **Play Integrity**.
4. **Facturación de Gemini:** el proyecto está en plan Blaze, por lo que Gemini usa el nivel de pago. Cargar créditos prepagados en https://ai.studio/projects (proyecto `siderurgica-movil`). Se recomienda fijar un límite de gasto.
5. *(Opcional)* `GEMINI_MODEL=<modelo>` en `local.properties` para cambiar de modelo sin tocar código.

---

## 6. Errores frecuentes

| Mensaje | Causa | Solución |
|---|---|---|
| `Firebase App Check token is invalid` / Logcat `403 App attestation failed` | Token de depuración no registrado | Paso 2 de la sección 5 |
| `Your prepayment credits are depleted` | Sin saldo en Gemini API | Paso 4 |
| "El asistente no está habilitado…" | AI Logic o la API no están activos | Paso 1 |
| Error de modelo no encontrado | El modelo ya no está disponible | Cambiar `GEMINI_MODEL` |

---

## 7. Consideraciones

- Los datos consultados (nombres de clientes, RUC, montos) se envían a Gemini para redactar la respuesta. En este proyecto académico las empresas son ficticias.
- El historial del chat vive en memoria mientras la app está abierta. Guardarlo en Firestore (`asistente/{uid}/consultas`) con reglas propias es el siguiente paso.
