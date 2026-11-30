# HU13 · Explicación del código del Asistente IA (Gemini)

Este documento explica el código de las funcionalidades **IA 2** (chat con Gemini) e **IA 3** (recomendaciones de reposición) en dos partes:

- **Parte 1. El código en sí:** qué hace cada archivo y sus funciones más importantes.
- **Parte 2. Qué hace en conjunto:** el recorrido de una pregunta y cómo se conecta con el resto de la aplicación.

Las rutas son relativas a `app/src/main/java/pe/edu/unmsm/siderurgica/` (abreviado `…/`). Para la configuración en Firebase y AI Studio, ver `docs/IA_GEMINI.md`.

---

## Mapa rápido

```
ui/assistant/                       ← Presentación (Compose + ViewModel)
 ├─ AssistantBubble.kt              globo IA + panel de chat
 └─ AssistantViewModel.kt           estado del chat y manejo de errores
          │ llama a
data/assistant/                     ← Datos (Firebase AI + repositorios)
 ├─ GeminiAssistant.kt              conexión con Gemini (function calling)
 └─ AssistantDataSource.kt          ejecuta las "herramientas" (consultas de solo lectura)
          │ usa
domain/assistant/                   ← Dominio (Kotlin puro, sin Android)
 ├─ AssistantPolicy.kt              qué puede consultar cada rol
 ├─ Procedures.kt                   textos de procedimientos internos
 └─ RestockAdvisor.kt               cálculo de reposición (IA 3)

Integración: SiderurgicaApp.kt (App Check) · di/AppModule.kt (Koin) · navigation/AppNavigation.kt (globo)
```

La estructura respeta la arquitectura MVVM del proyecto: **UI → ViewModel → repositorio/datos → dominio**. El dominio no conoce Android ni Firebase, por eso tiene pruebas unitarias en la JVM.

---

# Parte 1. El código en sí

## 1.1 `domain/assistant/AssistantPolicy.kt`: permisos del asistente

### `enum class AssistantTool(functionName, source)`
Enumera las 7 **herramientas** que Gemini puede pedir. Cada una tiene:
- `functionName`: el nombre exacto que ve Gemini (`consultar_stock`, `consultar_comercial`, `consultar_compras`, `consultar_proveedores`, `consultar_movimientos`, `consultar_procedimiento`, `recomendar_reposicion`).
- `source`: el texto de **fuente** que se muestra bajo la respuesta (por ejemplo, "Inventario · productos").

`byFunction(name)` convierte el nombre que devuelve Gemini en el `AssistantTool` correspondiente, o `null` si no existe.

### `object AssistantPolicy`
| Función | Qué hace |
|---|---|
| `byRole` (mapa privado) | La matriz de acceso: ADMIN tiene todas; VENTAS tiene stock, comercial y procedimientos; ALMACEN tiene stock, compras, proveedores, movimientos, procedimientos y reposición; RRHH solo procedimientos; PENDIENTE ninguna. Coincide con las reglas de Firestore (`docs/ROLES_Y_PERMISOS.md`). |
| `toolsFor(profile)` | Devuelve las herramientas del usuario. Si la cuenta está inactiva devuelve un conjunto vacío. |
| `canUse(profile)` | `true` si tiene al menos una herramienta. Decide si se muestra el globo. |
| `suggestions(profile)` | Preguntas de ejemplo según el rol (por ejemplo, "¿Qué debo reponer esta semana?" solo si tiene reposición). |

## 1.2 `domain/assistant/Procedures.kt`: procedimientos internos

### `enum class ProcedureTopic(title, roles, steps)`
12 procedimientos (cotización, respuesta del cliente, pedido, venta, presupuesto, orden de compra, recepción, movimientos, proveedor, OCR, sincronización, cuenta y roles). Cada uno tiene un título, los roles que pueden verlo y los pasos en texto.

Los pasos se redactaron **a partir de las reglas reales del código**: descuentos de `BusinessRules.automaticDiscount`, IGV de `SalesRules`, estados y sustentos de `FirestoreBusinessRepository` y presupuesto de `PurchaseRules`. Así el asistente explica lo que la app realmente permite.

`forRole(role)` devuelve solo los procedimientos visibles para ese rol.

## 1.3 `domain/assistant/RestockAdvisor.kt`: recomendaciones de reposición (IA 3)

### `data class RestockSuggestion`
El resultado por producto: stock, mínimo, unidades comprometidas, unidades en camino, demanda diaria, días de cobertura, **cantidad sugerida**, **prioridad** y **motivo**.

### `RestockAdvisor.recommend(products, movements, orders, purchases, now, …)`
Es la función principal. Paso a paso:

1. **Demanda:** suma las salidas (`VENTA` y `SALIDA`) de `movimientos_v2` en los últimos `WINDOW_DAYS = 30` días por producto y la divide entre 30 para obtener la demanda diaria.
2. **Comprometido:** suma las líneas de pedidos en estado `APROBADO`. En esta app el stock se descuenta recién al confirmar la venta, así que esas unidades ya están "reservadas".
3. **En camino:** suma las líneas de órdenes de compra `APROBADA` que aún no se reciben.
4. **Disponible proyectado** = `stock − comprometido + en camino`.
5. **Punto de reorden** = `demanda × LEAD_TIME_DAYS (7) + stockMínimo`. Si el disponible es mayor, el producto **no** necesita reposición y se descarta.
6. **Objetivo** = `demanda × (7 + COVERAGE_DAYS 15) + stockMínimo`, y **cantidad sugerida** = `objetivo − disponible` (mínimo 1).
7. **Prioridad:** ALTA si está agotado o el disponible es ≤ 0; MEDIA si el disponible no supera el mínimo o la cobertura es menor al tiempo de entrega; BAJA en otro caso.
8. Ordena por prioridad y luego por menor cobertura.

`reason(...)` arma el texto del motivo, por ejemplo: *"Stock 20 (mínimo 10). Disponible proyectado 20 ≤ punto de reorden 24. Demanda 2.0 u/día, cobertura 10 días."*

> El cálculo es **determinista**: Gemini no inventa cantidades, solo explica este resultado.

## 1.4 `data/assistant/AssistantDataSource.kt`: ejecutor de herramientas

### `data class ToolResult(json, source, restock)`
Lo que devuelve cada herramienta: el JSON que se envía a Gemini, la fuente para el usuario y, si aplica, la lista de reposición para dibujar las tarjetas.

### `suspend fun execute(profile, name, args)`
Es el punto de entrada:
1. Convierte `name` en `AssistantTool` y, si no existe, devuelve un error.
2. **Verifica el rol** con `AssistantPolicy.toolsFor`. Si no tiene permiso, devuelve `{"error": "El rol … no tiene acceso"}` y Gemini se lo explica al usuario.
3. Llama a la función privada correspondiente.
4. Atrapa cualquier excepción, por ejemplo un permiso denegado de Firestore o la falta de conexión, y la devuelve como `{"error": …}` para que el chat no se caiga.

### Funciones privadas (una por herramienta)
| Función | Repositorio que usa | Qué devuelve |
|---|---|---|
| `stock(busqueda, filtro)` | `CommerceRepository.products()` | Productos con precio, stock, mínimo y estado NORMAL/BAJO/AGOTADO |
| `commercial(tipo, estado, cliente)` | `BusinessRepository.records("quotes"/"orders"/"sales")` | Registros con conteo por estado y líneas |
| `purchases(estado, periodo)` | `BusinessRepository.records("purchases")` + `purchaseBudget(periodo)` | Órdenes de compra + presupuesto (total, reservado, gastado, disponible) |
| `supplierTool(busqueda)` | `FirestoreSupplierRepository.list()` | Proveedores (RUC, razón social, contacto) |
| `movements(producto, dias)` | `BusinessRepository.movements()` | Movimientos y totales por tipo |
| `procedure(profile, tema)` | `ProcedureTopic.forRole` | Pasos del tema o la lista de temas disponibles |
| `restock(profile, producto)` | productos + movimientos + pedidos (solo si `canSell`) + compras → `RestockAdvisor.recommend` | Recomendaciones y parámetros usados |

### Auxiliares
- `records(...)`: convierte `BusinessRecord` en JSON compacto (máximo `MAX_ITEMS = 30`).
- `soles(cents)`: pasa de céntimos a soles con 2 decimales.
- `date(ms)`: convierte una marca de tiempo a fecha `AAAA-MM-DD`.
- `text(key)` / `int(key)`: leen los argumentos que envía Gemini de forma segura.

> Todas las funciones son de **solo lectura**: ninguna llama a `execute()` del repositorio de negocio ni escribe en Firestore.

## 1.5 `data/assistant/GeminiAssistant.kt`: conexión con Gemini

### `data class AssistantReply(text, sources, restock, history)`
La respuesta final: texto de Gemini, fuentes consultadas, recomendaciones de reposición y la conversación completa para el siguiente turno.

### `suspend fun ask(profile, history, question)`
Es el corazón del chat. Implementa el ciclo de **function calling**:

```kotlin
contents = historial recortado + pregunta del usuario
repetir (máx. 4 + 1 veces):
    response = model.generateContent(contents)       // 1. Gemini piensa
    contents += respuesta del modelo
    si response.functionCalls está vacío:              // 2a. Ya tiene la respuesta
        devolver AssistantReply(texto, fuentes, …)
    por cada llamada:                                  // 2b. Pide datos
        resultado = data.execute(profile, nombre, args)
        anotar fuente y reposición
    contents += Content("user", FunctionResponsePart…) // 3. Le devuelve los datos
```

Detalles importantes:
- **Validaciones:** el rol debe poder usar el asistente y la pregunta debe tener entre 2 y 1000 caracteres.
- **Historial recortado:** guarda los últimos `MAX_HISTORY = 24` mensajes y empieza siempre en un mensaje de texto del usuario, para no enviar una respuesta de función "huérfana".
- **Fuentes:** las registra la app (`sources += result.source`), no el modelo. Así se cumple que la respuesta indique su fuente interna.

### `private fun model(profile)`
Crea el modelo y lo guarda en un mapa (`models`) por usuario, rol y herramientas, para no recrearlo en cada mensaje:

```kotlin
Firebase.ai(backend = GenerativeBackend.googleAI())   // Gemini Developer API vía Firebase AI Logic
    .generativeModel(
        modelName = BuildConfig.GEMINI_MODEL,            // de local.properties; por defecto gemini-2.5-flash
        tools = listOf(Tool.functionDeclarations(...)), // solo las herramientas del rol
        systemInstruction = ...                          // reglas de comportamiento
    )
```

### `private fun instructions(profile, tools)`
Las **instrucciones del sistema** para Gemini: responder en español y breve, usar solo datos de herramientas, no inventar cifras, no ejecutar cambios (explicar los pasos), aclarar que la reposición es una sugerencia y no responder temas ajenos a la empresa. Incluye nombre, rol y fecha del usuario.

### `private fun declaration(tool)`
Describe cada herramienta a Gemini con `FunctionDeclaration` (nombre, descripción y parámetros con `Schema.string`, `Schema.enumeration` o `Schema.integer`). Con esa descripción, Gemini decide qué herramienta usar y con qué argumentos.

## 1.6 `ui/assistant/AssistantViewModel.kt`: estado del chat

- `ChatMessage`: un mensaje (del usuario o del asistente) con fuentes, reposición y la marca `failed` si es un error.
- `AssistantState`: la lista de mensajes y si está `busy` (consultando).

| Función | Qué hace |
|---|---|
| `send(profile, question)` | Ignora el envío si está vacío u ocupado; si cambió el usuario, limpia la conversación; agrega el mensaje del usuario; llama a `GeminiAssistant.ask` en `viewModelScope`; guarda el nuevo historial y agrega la respuesta. Si falla, registra el error en Logcat (`AsistenteIA`) y muestra un mensaje amigable. |
| `clear()` | Borra mensajes e historial ("Nueva conversación"). |
| `friendly(e)` | Traduce excepciones a mensajes claros: App Check no autorizado, sin saldo en Gemini, API no habilitada, límite de consultas, contenido bloqueado, ubicación no soportada, error genérico. Para errores de Firebase usa el `userMessage` existente del proyecto. La línea técnica "(Detalle: …)" solo aparece en builds **debug**. |

## 1.7 `ui/assistant/AssistantBubble.kt`: interfaz

| Composable | Qué dibuja |
|---|---|
| `AssistantBubble(profile, onNavigate)` | El botón flotante redondo **IA**. No se dibuja si `AssistantPolicy.canUse` es `false`. Al tocarlo abre el panel. |
| `AssistantSheet(...)` | `ModalBottomSheet` al 92 % de la pantalla: encabezado con rol, botones de nueva conversación y cerrar, lista de mensajes (`LazyColumn` con desplazamiento automático al último), indicador "Consultando datos…", aviso de solo lectura y caja de texto con botón Enviar. |
| `Welcome(...)` | Mensaje de bienvenida + chips con las preguntas sugeridas (`SuggestionChip`). |
| `Bubble(message, onNavigate)` | Burbuja con colores según el autor o error, el texto, hasta 5 tarjetas de reposición, el botón **Revisar en Compras** y la línea **Fuente: …**. |
| `RestockRow(r)` | Tarjeta con producto, prioridad, cantidad sugerida y stock/mínimo. |

## 1.8 Archivos existentes que se modificaron

| Archivo | Código agregado | Qué hace |
|---|---|---|
| `…/SiderurgicaApp.kt` | `installAppCheck()` | Al iniciar la app instala el proveedor de App Check: **Debug** si `BuildConfig.DEBUG` (Android Studio/emulador; imprime un token que se registra en la consola) y **Play Integrity** en release (Play Store). Firebase AI Logic rechaza las llamadas sin un token válido. |
| `…/di/AppModule.kt` | 3 líneas Koin | `single { AssistantDataSource(get(), get(), get()) }` (recibe `CommerceRepository`, `BusinessRepository` y `FirestoreSupplierRepository`), `single { GeminiAssistant(get()) }` y `viewModel { AssistantViewModel(get()) }`. |
| `…/navigation/AppNavigation.kt` | `floatingActionButton = { AssistantBubble(profile, ::navigate) }` | Coloca el globo en el `Scaffold` principal (`BusinessShell`), encima de la barra inferior y a la derecha. |
| `app/build.gradle.kts` | `GEMINI_MODEL` y dependencias | `BuildConfig.GEMINI_MODEL`; `firebase-ai`, `kotlinx-serialization-json` (el JSON de las funciones) y las tres librerías de App Check. |

## 1.9 Pruebas: `app/src/test/.../AssistantRulesTest.kt`
7 pruebas JUnit del dominio: PENDIENTE e inactivos sin acceso; matriz de herramientas por rol; procedimientos filtrados por rol; cálculo de cantidad sugerida; compras en camino que evitan sugerir de más; movimientos antiguos ignorados y agotados con prioridad ALTA; pedidos aprobados que reducen el disponible.

---

# Parte 2. Qué hace el código y cómo se relaciona con la aplicación

## 2.1 Qué hace, en una frase
Un usuario autenticado toca el globo **IA**, pregunta en lenguaje natural ("¿qué pedidos están pendientes?", "¿qué debo reponer?") y Gemini responde **usando los datos reales de la empresa** que su rol puede ver, citando la fuente y **sin modificar nada**.

## 2.2 Recorrido completo de una pregunta

Ejemplo: un usuario ALMACEN pregunta *"¿Qué debo reponer esta semana?"*

| # | Dónde | Qué pasa |
|---|---|---|
| 1 | `SiderurgicaApp` (al abrir la app) | Se inicializa Koin y App Check. |
| 2 | `AppNavigation.BusinessShell` | Tras el login, `SessionViewModel` entrega el `UserProfile` (rol ALMACEN). El `Scaffold` dibuja `AssistantBubble(profile)`. |
| 3 | `AssistantBubble` | `AssistantPolicy.canUse` devuelve `true`, así que se ve el globo. El usuario toca una sugerencia. |
| 4 | `AssistantViewModel.send` | Agrega el mensaje, marca `busy` y llama a `GeminiAssistant.ask`. |
| 5 | `GeminiAssistant.model` | Crea el modelo con las 6 herramientas de ALMACEN (sin `consultar_comercial`). |
| 6 | Firebase AI Logic | La petición viaja con el token de **App Check**. Gemini decide llamar `recomendar_reposicion()`. |
| 7 | `AssistantDataSource.restock` | Lee productos (`CommerceRepository`), movimientos y compras (`BusinessRepository`). No lee pedidos porque ALMACEN no tiene `canSell`. |
| 8 | Firestore | Las **reglas** verifican el rol en cada lectura (`movimientos_v2` y `compras_v2` permitidos para ALMACEN). |
| 9 | `RestockAdvisor.recommend` | Calcula prioridades y cantidades. |
| 10 | `GeminiAssistant.ask` | Devuelve el JSON a Gemini, que redacta: "Te recomiendo reponer…". |
| 11 | `AssistantViewModel` → `AssistantBubble` | Muestra la respuesta, las tarjetas, la fuente "IA 3 · recomendación de reposición" y el botón **Revisar en Compras**. |
| 12 | `navigate("purchases")` | Si el usuario quiere comprar, va a la pantalla de Compras existente y **confirma ahí** la orden (`PURCHASE_CREATE`). El asistente nunca la crea. |

## 2.3 Relación con cada parte de la aplicación

| Parte existente | Relación con el asistente |
|---|---|
| **Autenticación y sesión** (`SessionViewModel`, `FirestoreProfileRepository`) | Proveen el `UserProfile` (uid, rol, activo) del que depende todo: si se ve el globo, qué herramientas hay y qué instrucciones recibe Gemini. Al cambiar de usuario, la conversación se borra. |
| **Roles y reglas de Firestore** (`UserProfile`, `firestore.rules`) | `AssistantPolicy` replica la matriz de roles para ofrecer solo lo permitido, y Firestore aplica sus reglas en cada lectura. Es un **doble control**. |
| **Repositorios existentes** (`CommerceRepository`, `BusinessRepository`, `FirestoreSupplierRepository`) | El asistente **reutiliza** los mismos repositorios que las pantallas de Inventario, Ventas y Compras. No duplica consultas y aprovecha la **caché offline** (`DeviceCache`) que ya tienen. |
| **Reglas de negocio** (`BusinessRules`, `PurchaseRules`, `SalesRules`) | Son la base de los textos de `Procedures.kt` y de los estados que entiende el asistente (APROBADO, FACTURADO, RECIBIDA…). |
| **Inventario y movimientos** (`productos`, `movimientos_v2`) | Son la fuente de demanda e historial para IA 3. |
| **Compras** (`compras_v2`, `presupuestos_compras`, `PurchaseScreen`) | Las compras APROBADAS cuentan como stock en camino. El botón "Revisar en Compras" lleva a la pantalla existente para que el usuario cree la orden con confirmación. |
| **Pedidos** (`pedidos_v2`) | Los pedidos APROBADOS cuentan como stock comprometido (solo para roles con `canSell`). |
| **Inyección de dependencias** (`AppModule`, Koin) | Registra las tres clases nuevas, y Koin les entrega los repositorios ya existentes. |
| **Navegación** (`AppNavigation`) | El globo vive en el `Scaffold` principal, así que aparece en todas las pantallas sin tocar cada una. Usa la función `navigate` existente. |
| **Tema y componentes** (`SteelTheme`, `StatusBadge`) | El chat usa los colores Material 3 del tema industrial y el `StatusBadge` común. Funciona en modo claro y oscuro. |
| **Mensajes de error** (`ui/common/ErrorMessages.userMessage`) | Se reutiliza para errores de Firebase y red que no son propios de Gemini. |
| **Firebase** (`google-services.json`, plan Blaze) | AI Logic usa la misma configuración del proyecto `siderurgica-movil`. App Check protege la API y la facturación de Gemini va por AI Studio. |
| **OCR (IA 1, HU09)** | Es independiente: el OCR corre en el dispositivo con ML Kit, mientras que IA 2 y 3 usan Gemini en la nube y los datos de Firestore. Juntas cumplen el requisito de "mínimo 3 funcionalidades con IA". |

## 2.4 Qué **no** hace (límites a propósito)
- No crea, modifica ni elimina registros. Todas las herramientas son de lectura.
- No ve datos que el rol no puede ver: ni se le ofrece la herramienta ni Firestore lo permite.
- No inventa cantidades de reposición, que vienen de `RestockAdvisor`.
- No guarda todavía el historial en Firestore, solo en memoria durante la sesión. Es el siguiente paso de HU13.
