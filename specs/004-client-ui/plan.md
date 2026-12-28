# Plan técnico 004 — Interfaz web de gestión de recursos y reservas

> Implementa `specs/004-client-ui/spec.md` (RF-1 a RF-13, RNF-1 a RNF-12). Alcance: **solo frontend `client/`** (React + TypeScript + Vite). No se modifica `server/` ni el esquema de base de datos, y no se duplica lógica de negocio en el cliente. **Sin dependencias Maven nuevas** y **sin dependencias npm nuevas salvo aprobación explícita** de las indicadas en §0 y §9. Todo lo que sigue respeta `docs/constitution.md` (UTC, `409 Conflict` en colisiones, contratos estables, pruebas obligatorias, mínimo alcance y sin secretos) y `AGENTS.md`.
> No hay cambios de esquema ni migración SQL Server. Las dependencias npm propuestas (`react-router-dom`, `vitest`, `@testing-library/react`, `@testing-library/dom`, `@testing-library/user-event`, `@testing-library/jest-dom`, `jsdom`) requieren aprobación explícita antes de implementar.

## 0. Alcance, supuestos y decisiones previas

- Cubre **RF-1 a RF-13** y **RNF-1 a RNF-12** de `specs/004-client-ui/spec.md`:
  - Gestión de recursos (listado con filtro activos/inactivos/todos, detalle, alta y desactivación).
  - Disponibilidad por recurso y rango en hora local, sin datos del ocupante, y creación de reserva temporal `PENDING` con cuenta regresiva.
  - Manejo de `409` (turno ocupado con `suggestedSlot` y precarga, límite de pendiente por email y otros conflictos), `400` con errores de campo y `404`.
  - Confirmar, cancelar y reprogramar con confirmación visual, prevención de duplicados e idempotencia.
  - Listado de reservas por recurso y rango, detalle individual con distinción entre contexto de recurso y acceso directo, e historial cronológico sin datos personales.
  - Estados de carga, vacío, error de red y reintento transversales; diseño responsivo y accesible.
- **Alcance técnico:** solo `client/` y, si aplica en una fase posterior de tareas, actualización de `MEMORY.md` al cerrar tareas. `server/`, `server/pom.xml`, scripts SQL y `client/package-lock.json` fuera de las dependencias aprobadas no se tocan. El backend existente se valida sin cambios con `cd server && ./mvnw test`.
- **Supuestos:**
  - Entorno controlado sin autenticación, roles ni multiusuario en la interfaz, coherente con las specs 001–003.
  - La API se sirve en `/api/v1` por defecto; en desarrollo Vite redirige `/api` a `http://localhost:8080` y permite configurar `VITE_API_BASE_URL` sin credenciales ni secretos.
  - El navegador se considera con reloj razonablemente sincronizado para la cuenta regresiva, que se basa siempre en `expiresAt` del servidor.
  - El acceso directo a `/bookings/:id` y `/bookings/:id/history` no dispone de `resourceId` en el contrato actual; se muestra en UTC explícito y sin reprogramación. Al navegar desde `/resources/:resourceId/...`, la interfaz conoce el recurso y habilita hora local y reprogramación.
  - Los filtros de recursos inactivos/todos se resuelven con la API existente (`includeInactive=true`) y filtrado de presentación en cliente para la opción «Inactivos»; no se añade contrato backend.
  - La UI muestra etiquetas de estado en español y conserva el código original como apoyo cuando aporta claridad, sin mostrar mensajes técnicos crudos.
- **Dependencias npm propuestas (requieren aprobación explícita antes de instalar):**
  - Producción: `react-router-dom` para rutas enlazables y contexto de recurso/detalle directo.
  - Desarrollo: `vitest`, `jsdom`, `@testing-library/react`, `@testing-library/dom`, `@testing-library/user-event`, `@testing-library/jest-dom` para pruebas unitarias y de componentes sin red real.
  - Se descartan librerías de UI/CSS, gestión de estado global, fechas, HTTP y mock de red para mantener el alcance mínimo.
- **Esquema/migración:** sin cambios de esquema, sin migración SQL Server y sin persistencia local de reservas.

## 1. Arquitectura y archivos

Arquitectura por features (`src/features/<modulo>`) y `src/shared/`, con llamadas HTTP aisladas en `api/` por feature, componentes funcionales tipados y estado local/URL, sin lógica de negocio duplicada.

### 1.1 Archivos modificados

| Archivo | Cambio | Cubre |
| --- | --- | --- |
| `client/package.json` | Añadir scripts `test`/`test:watch` y dependencias npm propuestas (pendiente de aprobación). | RNF-7, RNF-8 |
| `client/package-lock.json` | Actualizar lockfile tras `npm install` de las dependencias aprobadas. | RNF-8 |
| `client/vite.config.ts` | Configurar proxy de desarrollo `/api` → `http://localhost:8080` y configuración de pruebas Vitest (`jsdom`, `setupFiles`). | RNF-7, RNF-8, RNF-10 |
| `client/tsconfig.app.json` | Incluir tipos de Vitest/jest-dom si se usan globals o matchers en `src`. | RNF-7, RNF-8 |
| `client/eslint.config.js` | Permitir archivos de test/helpers sin falsos positivos de `react-refresh` y mantener lint en verde. | RNF-8, RNF-11 |
| `client/index.html` | Cambiar `lang` a `es`, título, meta descripción y metadatos básicos de la aplicación. | RNF-9, RNF-12 |
| `client/src/main.tsx` | Envolver `App` en `BrowserRouter` y mantener `StrictMode`. | RF-1–RF-13, RNF-11 |
| `client/src/App.tsx` | Definir rutas de recursos, disponibilidad, reservas, detalle contextual/directo e historial, y pantalla 404. | RF-1–RF-13, RNF-9, RNF-11 |
| `client/src/index.css` | Sistema visual global: tokens, reset, tipografía, layout responsivo, foco accesible y utilidades compartidas, eliminando estilos de plantilla. | RNF-9, RNF-10 |
| `client/README.md` | Documentar comandos de desarrollo/test/build, proxy y variable `VITE_API_BASE_URL` sin secretos. | RNF-8, RNF-11 |
| `client/src/App.css` | Eliminar estilos de la plantilla inicial (sustituidos por `index.css` y CSS por feature). | RNF-9 |
| `client/src/assets/hero.png`, `client/src/assets/react.svg`, `client/src/assets/vite.svg`, `client/public/icons.svg` | Eliminar recursos visuales de la plantilla no usados. | RNF-9 |

### 1.2 Archivos nuevos — `shared/`, `resources/` y `bookings/`

| Archivo | Responsabilidad | Cubre |
| --- | --- | --- |
| `client/src/shared/api/types.ts` | Tipos TypeScript espejo de los DTOs REST existentes: recursos, disponibilidad, reservas, eventos, peticiones y `ApiError`. | RF-1–RF-13, RNF-1 |
| `client/src/shared/api/apiClient.ts` | Wrapper tipado sobre `fetch` con base URL configurable, JSON, `AbortSignal`, parseo de respuestas y clasificación de fallos de red/servidor. Sin lógica de negocio. | RF-3–RF-13, RNF-1, RNF-5, RNF-10 |
| `client/src/shared/api/errors.ts` | `ApiRequestError` normalizado, catálogo de mensajes de usuario por código/HTTP y utilidades para asociar `errors[]` a campos. | RF-7, RF-8, RF-11, RNF-5 |
| `client/src/shared/hooks/useApiQuery.ts` | Hook de consulta con estados `loading/data/error`, cancelación/descarte de respuestas obsoletas, `reload` y reintento. | RF-1–RF-13, RNF-10 |
| `client/src/shared/hooks/useCountdown.ts` | Hook de cuenta regresiva basado en `expiresAt` del servidor, con reloj inyectable para pruebas, limpieza de intervalo y estado vencido. | RF-6, RF-10, RNF-2, RNF-7 |
| `client/src/shared/utils/dateTime.ts` | Formateo de instantes UTC a zona horaria IANA del recurso o a UTC explícito, horas de horario, fechas de rango local y texto de cuenta regresiva. | RF-2, RF-5, RF-6, RF-9–RF-12, RNF-2, RNF-3 |
| `client/src/shared/utils/labels.ts` | Etiquetas en español para tipos de recurso, días, estados de reserva, tipos de evento y mensajes de error de dominio. | RF-1–RF-13, RNF-12 |
| `client/src/shared/components/AppLayout.tsx` | Cabecera, navegación principal responsiva, marca y contenedor de rutas. | RF-1–RF-13, RNF-9 |
| `client/src/shared/components/StateFeedback.tsx` | Componentes reutilizables `LoadingState`, `EmptyState`, `ErrorState` con reintento y `NotFoundState`. | RF-1–RF-13, RNF-5, RNF-9 |
| `client/src/shared/components/FeedbackBanner.tsx` | Avisos accesibles de éxito/error/información con `role`/`aria-live` y cierre cuando aplique. | RF-3, RF-4, RF-6–RF-11, RF-13, RNF-9 |
| `client/src/shared/components/StatusBadge.tsx` | Insignia visual de estado de recurso y de reserva/evento con etiqueta en español y diferenciación semántica. | RF-1, RF-2, RF-9–RF-12, RNF-9, RNF-12 |
| `client/src/shared/components/ConfirmDialog.tsx` | Diálogo accesible de confirmación para desactivar recurso y cancelar reserva, con foco gestionado y cierre seguro. | RF-4, RF-11, RNF-9 |
| `client/src/shared/components/FormField.tsx` | Envoltorio accesible de campo con etiqueta, ayuda, error de campo y atributos `aria-invalid`/`aria-describedby`. | RF-3, RF-6, RF-8, RF-11, RNF-9 |
| `client/src/features/resources/resources.css` | Estilos responsivos de listado, detalle, tarjetas, horario y formulario de recursos. | RF-1–RF-4, RNF-9 |
| `client/src/features/resources/api/resourcesApi.ts` | Llamadas tipadas a listar (`includeInactive`), obtener, crear y desactivar recursos; sin reglas de negocio. | RF-1–RF-4, RNF-1, RNF-11 |
| `client/src/features/resources/pages/ResourcesListPage.tsx` | Listado de recursos con filtro activos/inactivos/todos, estados de carga/vacío/error y acceso a detalle/alta. | RF-1, RF-13 |
| `client/src/features/resources/pages/ResourceDetailPage.tsx` | Detalle completo, horario semanal en español, zona horaria explícita, acciones según estado y desactivación con confirmación. | RF-2, RF-4, RF-7, RF-8, RF-13 |
| `client/src/features/resources/pages/CreateResourcePage.tsx` | Formulario de alta con horario semanal, validación básica, mapeo de errores `400`/`409`, conservación de datos y confirmación. | RF-3, RF-7, RF-8, RF-13 |
| `client/src/features/resources/components/ResourceCard.tsx` | Tarjeta/fila de recurso con nombre, tipo, capacidad, estado y enlace a detalle. | RF-1, RNF-9 |
| `client/src/features/resources/components/ResourceSchedule.tsx` | Tabla/lista de horario semanal con días cerrados/abiertos, horas y etiqueta de zona horaria del recurso. | RF-2, RNF-3, RNF-12 |
| `client/src/features/resources/components/ResourceForm.tsx` | Formulario controlado de recurso y horario por día, con errores de campo, envío deshabilitado en curso y valores preservados. | RF-3, RF-8, RNF-6 |
| `client/src/features/bookings/bookings.css` | Estilos responsivos de disponibilidad, formulario de reserva, detalle, acciones, historial y timeline. | RF-5–RF-13, RNF-9 |
| `client/src/features/bookings/api/bookingsApi.ts` | Llamadas tipadas a disponibilidad, crear reserva, listar por recurso, detalle, historial, confirmar, cancelar y reprogramar. | RF-5–RF-12, RNF-1, RNF-11 |
| `client/src/features/bookings/pages/ResourceAvailabilityPage.tsx` | Rango de fechas, carga de recurso/disponibilidad, agrupación por día local, selección de turno libre y creación de reserva `PENDING`. | RF-5, RF-6, RF-7, RF-8, RF-13 |
| `client/src/features/bookings/pages/ResourceBookingsPage.tsx` | Listado de reservas del recurso por rango en hora local, con estados, contacto, enlaces a detalle/historial y manejo de inactivo. | RF-9, RF-13 |
| `client/src/features/bookings/pages/BookingDetailPage.tsx` | Detalle por id con modo contextual (hora local + reprogramación) o directo (UTC, sin reprogramación), acciones y cuenta regresiva. | RF-10, RF-11, RF-13 |
| `client/src/features/bookings/pages/BookingHistoryPage.tsx` | Historial cronológico por id con modo contextual o directo en UTC, estados de carga/vacío/error y sin datos personales. | RF-12, RF-13 |
| `client/src/features/bookings/components/DateRangeForm.tsx` | Formulario reutilizable de rango `from`/`to` con valores iniciales locales, validación básica y envío de consulta. | RF-5, RF-9, RNF-9 |
| `client/src/features/bookings/components/AvailabilitySlotGrid.tsx` | Presentación de turnos libres/ocupados agrupados por día local; solo los libres son seleccionables y los ocupados no exponen datos. | RF-5, RF-6, RNF-4 |
| `client/src/features/bookings/components/BookingCreateForm.tsx` | Formulario de reserva con datos del turno, campos de cliente, errores de campo, conservación de datos y precarga de `suggestedSlot`. | RF-6, RF-7, RF-8, RNF-6 |
| `client/src/features/bookings/components/BookingCountdown.tsx` | Presentación visible de cuenta regresiva y aviso de vencimiento sin inventar estado `EXPIRED`; expone estado vencido a la vista. | RF-6, RF-10, RNF-2, RNF-7 |
| `client/src/features/bookings/components/ConflictNotice.tsx` | Aviso de conflicto con mensaje específico y turno sugerido en hora local, con acción de selección/precarga sin autoenvío. | RF-7, RF-11, RNF-4 |
| `client/src/features/bookings/components/BookingDetails.tsx` | Bloque de detalle de reserva: estado, turno, contacto, fechas de gestión, expiración y turno anterior, con zona horaria explícita. | RF-10, RNF-3, RNF-12 |
| `client/src/features/bookings/components/BookingActions.tsx` | Flujos de confirmar, cancelar con diálogo y reprogramar; email requerido, estado en curso, confirmación visual, idempotencia y errores. | RF-11, RF-7, RF-8, RNF-6 |
| `client/src/features/bookings/components/ReschedulePanel.tsx` | Selección de turno destino libre del mismo recurso, comparación turno original/nuevo, conflicto con `suggestedSlot` y conservación del original. | RF-11, RF-7, RF-13 |
| `client/src/features/bookings/components/BookingHistoryTimeline.tsx` | Timeline cronológica con etiquetas/estilos por tipo de evento, transiciones, turnos anterior/nuevo y render exclusivo de metadatos sin PII. | RF-12, RNF-4, RNF-9, RNF-12 |

### 1.3 Pruebas nuevas/modificadas

Todas las pruebas de cliente usan Vitest + Testing Library, sin llamadas reales de red ni esperas reales, con `fetch` o módulos `api/` simulados y temporizadores/reloj controlados.

| Archivo | Escenario principal | Cubre |
| --- | --- | --- |
| `client/src/test/setup.ts` | Configuración global de matchers, limpieza de DOM y stubs base sin red. | RNF-7 |
| `client/src/test/fixtures.ts` | Factories de recursos, horarios, disponibilidad, reservas, eventos y errores `400/404/409/500`. | RNF-7 |
| `client/src/test/renderApp.tsx` | Helper de renderizado con `MemoryRouter`, rutas y estado inicial para pruebas de páginas/rutas. | RNF-7 |
| `client/src/shared/api/apiClient.test.ts` | Parseo de éxitos, `400` con `errors[]`, `404`, `409` con `suggestedSlot`, red caída, `5xx`, JSON inesperado y cancelación. | RF-7, RF-8, RF-13, RNF-5 |
| `client/src/shared/utils/dateTime.test.ts` | Conversión UTC→zona del recurso, UTC explícito, horario local, rangos de fecha, DST y formato de cuenta regresiva. | RF-2, RF-5, RF-6, RF-9–RF-12, RNF-2, RNF-3 |
| `client/src/shared/utils/labels.test.ts` | Traducción de estados, tipos de recurso, días y eventos; mensajes claros por código de error. | RNF-5, RNF-12 |
| `client/src/shared/hooks/useApiQuery.test.tsx` | Carga, éxito, error, `reload`, abort/descarte de respuesta obsoleta al cambiar dependencias. | RF-13, RNF-10 |
| `client/src/shared/hooks/useCountdown.test.ts` | Cuenta regresiva con reloj inyectado y fake timers: segundos restantes, llegada a cero y limpieza de intervalo. | RF-6, RF-10, RNF-2, RNF-7 |
| `client/src/shared/components/ConfirmDialog.test.tsx` | Apertura/cierre, confirmación, cancelación, foco y semántica accesible. | RF-4, RF-11, RNF-9 |
| `client/src/features/resources/api/resourcesApi.test.ts` | Parámetros de listado/filtro, alta, detalle y desactivación contra `fetch` simulado. | RF-1–RF-4, RNF-1 |
| `client/src/features/resources/pages/ResourcesListPage.test.tsx` | Carga, filtros activos/inactivos/todos, estado vacío, error y reintento, tarjetas y enlaces. | RF-1, RF-13 |
| `client/src/features/resources/pages/ResourceDetailPage.test.tsx` | Datos, horario/zona horaria, recurso inactivo, `404`, desactivación con confirmación, éxito, `409` y red. | RF-2, RF-4, RF-7, RF-8, RF-13 |
| `client/src/features/resources/pages/CreateResourcePage.test.tsx` | Formulario completo, días abiertos/cerrados, envío único, éxito, `400` por campo conservando valores, `409` duplicado y red. | RF-3, RF-8, RF-13, RNF-6 |
| `client/src/features/bookings/api/bookingsApi.test.ts` | Disponibilidad, creación, listado, detalle, historial, confirmar, cancelar y reprogramar con cuerpos/URLs correctos. | RF-5–RF-12, RNF-1 |
| `client/src/features/bookings/pages/ResourceAvailabilityPage.test.tsx` | Horarios locales, libres/ocupados sin ocupante, selección, rango inválido/inactivo/`404`, vacío, error/reintento y respuestas obsoletas. | RF-5, RF-7, RF-8, RF-13, RNF-4, RNF-10 |
| `client/src/features/bookings/pages/ResourceAvailabilityPage.create.test.tsx` | Creación `PENDING`, confirmación con cuenta regresiva, `409` con/sin `suggestedSlot` y precarga sin autoenvío, límite por email, `400`, red y doble clic. | RF-6, RF-7, RF-8, RNF-2, RNF-6 |
| `client/src/features/bookings/components/BookingCountdown.test.tsx` | Visualización de tiempo restante, cambio a aviso de vencimiento y no presentación de éxito garantizado. | RF-6, RF-10, RNF-2 |
| `client/src/features/bookings/pages/ResourceBookingsPage.test.tsx` | Listado por rango en hora local, estados, contacto, enlaces contextuales, recurso inactivo, vacío, `400`/`404`/red. | RF-9, RF-13, RNF-3 |
| `client/src/features/bookings/pages/BookingDetailPage.test.tsx` | Modo contextual local vs directo UTC sin reprogramación, carga/`404`/red, confirmar/cancelar idempotentes y `400`, reprogramación con `suggestedSlot` y conservación del original, recurso inactivo. | RF-10, RF-11, RF-7, RF-8, RF-13, RNF-6 |
| `client/src/features/bookings/pages/BookingHistoryPage.test.tsx` | Orden cronológico estable, todos los tipos de evento, `RESCHEDULED` anterior/nuevo, contexto local vs UTC directo, vacío, `404`, red y ausencia de PII incluso con campos inesperados. | RF-12, RF-13, RNF-4, RNF-3 |
| `client/src/features/bookings/components/BookingHistoryTimeline.test.tsx` | Render aislado de transiciones, turnos anterior/nuevo, etiquetas españolas y omisión de datos personales. | RF-12, RNF-4, RNF-12 |
| `client/src/App.test.tsx` | Navegación/layout, rutas de recursos y reservas, rutas contextuales vs directas y 404. | RF-1–RF-13, RNF-11 |

## 2. Modelo de datos y restricciones (SQL Server + H2)

**Sin cambios de esquema.** La funcionalidad vive exclusivamente en `client/` y consume los DTOs y endpoints ya existentes. No se añaden tablas, columnas, índices, restricciones ni migraciones; no se almacena estado en el navegador (más allá del estado efímero de formularios/vistas) ni se persisten reservas localmente.

### 2.1 Tabla `<nombre>`

No aplica. No se crea ni modifica ninguna tabla en SQL Server ni en H2. Las entidades `Resource`, `Booking` y `BookingEvent` y sus restricciones de integridad de las specs 001–003 permanecen intactas.

### 2.2 Migración SQL Server

No aplica. No se crea script de migración ni se ejecuta ninguno. Los scripts manuales existentes de las specs 002 y 003 no se modifican.

### 2.3 Entidad y transiciones de estado

No se crean entidades JPA ni se modifican transiciones del backend. El cliente modela únicamente tipos de contrato (`ResourceType`, `BookingStatus`, `BookingEventType`) para presentación y navegación, sin decidir transiciones ni expiraciones. Las reglas de estados (`PENDING`, `CONFIRMED`, `CANCELLED`, `EXPIRED`) y eventos (`CREATED`, `CONFIRMED`, `CANCELLED`, `RESCHEDULED`, `EXPIRED`) siguen siendo responsabilidad exclusiva del servidor. Las reservas nunca se eliminan desde la interfaz.

## 3. Concurrencia, atomicidad y casos de uso

### 3.1 Bloqueos y transacciones

- El cliente no abre transacciones ni adquiere bloqueos de base de datos; la exclusividad de turnos y la atomicidad ya están garantizadas por el backend (specs 002/003) y se reflejan en la UI mediante `409` y respuestas idempotentes.
- **Carreras de UI controladas:**
  - `useApiQuery` asocia cada solicitud a una secuencia y `AbortController`; al cambiar recurso, rango o filtro descarta respuestas de solicitudes anteriores para que no sobrescriban la vista nueva.
  - Cada mutación (crear recurso/reserva, desactivar, confirmar, cancelar, reprogramar) mantiene un indicador de envío en curso y deshabilita el control; una guarda síncrona evita dobles clics antes del re-render.
  - No se aplican actualizaciones optimistas de estado de reserva/recurso: la vista se actualiza con la respuesta del servidor y, tras conflictos que puedan desactualizarla, se refresca el detalle o se ofrece actualizar la disponibilidad.
  - La cuenta regresiva es solo presentación de `expiresAt`; al llegar a cero no cambia el estado persistido ni simula `EXPIRED`.
- **Idempotencia:** si confirmar una reserva `CONFIRMED`, cancelar una `CANCELLED` o reprogramar al mismo turno responde `200`, la UI muestra confirmación y el estado resultante sin duplicar reservas, eventos ni acciones; no vuelve a enviar automáticamente.

### 3.2 Algoritmo por caso de uso

- **Listado de recursos (`GET /resources`):** filtrar activos/inactivos/todos → para activos solicitar `includeInactive=false` (por defecto); para inactivos/todos solicitar `includeInactive=true` y, en inactivos, filtrar `active === false` solo para presentación → mostrar carga/error/lista/vacío. Un cambio de filtro cancela/descarta la consulta anterior.
- **Detalle de recurso (`GET /resources/{id}`):** cargar recurso → mostrar datos, horario semanal localizado al español con `timezone` explícita y estado → habilitar enlaces de disponibilidad (solo activo), reservas y desactivación (solo activo); recurso inactivo se muestra con estado y sin acciones de reserva/desactivación.
- **Alta de recurso (`POST /resources`):** completar formulario y horario semanal (días abiertos con apertura/cierre o cerrados) → validación básica de UX → enviar una vez → `201`: confirmación visual y navegación al detalle con aviso; `400`: conservar valores, mostrar mensaje general y asociar `errors[].field` al campo (campo desconocido/no visible → error general); `409`: mensaje de conflicto (por ejemplo nombre duplicado) conservando formulario; red/`5xx`: conservar datos y permitir reintento.
- **Desactivación (`POST /resources/{id}/deactivate`):** pedir confirmación explícita en diálogo → enviar una vez → `200`: actualizar recurso y confirmar visualmente; `409` (`RESOURCE_HAS_FUTURE_BOOKINGS`): explicar bloqueo y mantener activo; idempotente: mostrar inactivo; red/`5xx`: no asumir inactivo y permitir reintento.
- **Disponibilidad (`GET /resources/{resourceId}/availability?from&to`):** cargar recurso para obtener `timezone` → establecer rango inicial o usar el elegido por el usuario → consultar → agrupar turnos por fecha local del recurso y mostrar hora local inicio/fin y libre/ocupado → solo libres seleccionables; ocupados sin datos del ocupante; `400`/`404`/`409` y red con mensajes específicos; vacío sin error.
- **Creación de reserva (`POST /bookings`):** seleccionar turno libre → formulario con datos de recurso/turno en hora local y campos de cliente → enviar una vez → `201`: navegar al detalle contextual con confirmación visual, estado `PENDING` y cuenta regresiva basada en `expiresAt`; `409` con `suggestedSlot`: mostrar conflicto y sugerencia en hora local, conservar datos y, al pulsar la sugerencia, precargar ese turno en el formulario sin autoenvío; `409` límite pendiente: mensaje específico; `400`: errores por campo conservando datos; red/`5xx`: no asumir creación y permitir reintento.
- **Cuenta regresiva:** `BookingCountdown` usa `useCountdown(expiresAt, now)` con actualización al menos cada segundo; al llegar a cero muestra aviso de vencimiento y la vista deja de presentar la confirmación como éxito garantizado. Un intento posterior refleja la respuesta real (`409`/estado actualizado) y nunca inventa `EXPIRED`.
- **Listado de reservas (`GET /resources/{resourceId}/bookings?from&to`):** cargar recurso y rango → mostrar reservas en hora local del recurso con estado, contacto y fechas de gestión, en el orden de la API, con enlaces a detalle/historial contextuales; recurso inactivo permitido con indicación; vacío sin error; error con reintento.
- **Detalle de reserva (`GET /bookings/{bookingId}`):**
  - **Contexto de recurso (`/resources/:resourceId/bookings/:bookingId`):** cargar recurso y reserva → mostrar en hora local del recurso; habilitar acciones según estado y recurso activo; reprogramación disponible solo si `CONFIRMED` y recurso activo.
  - **Acceso directo (`/bookings/:bookingId`):** cargar solo la reserva → mostrar en UTC explícito, sin inventar recurso; ofrecer confirmar/cancelar según estado, pero no reprogramar y mostrar explicación con enlace a recursos para hacerlo desde contexto.
  - `404`: estado no encontrado; red/`5xx`: error con reintento; recarga tras acciones o conflictos.
- **Confirmar/Cancelar (`POST /bookings/{id}/confirm|cancel`):** solicitar email registrado (y confirmación explícita al cancelar) → enviar una vez → `200`: actualizar reserva, aviso de éxito, refrescar; errores `400`/`409`/red según RF-7, RF-8 y RF-11, conservando contexto y sin asumir estado rechazado.
- **Reprogramar (`POST /bookings/{id}/reschedule`):** solo en contexto de recurso y reserva `CONFIRMED` → solicitar email, consultar disponibilidad del mismo recurso y elegir turno libre → mostrar turno original y nuevo en hora local → enviar una vez → `200`: actualizar reserva, confirmación visual y refresco; `409` con `suggestedSlot`: mostrar sugerencia local, conservar turno original y permitir precargarla como destino sin autoenvío; mismo turno: éxito sin presentar cambio; errores de red/estado sin cambio asumido.
- **Historial (`GET /bookings/{bookingId}/history`):** cargar eventos; en contexto de recurso cargar también recurso para zona local; en directo usar UTC explícito → renderizar en el orden recibido (orden cronológico ascendente estable de la API), destacando tipo/transición y `RESCHEDULED` con turno anterior/nuevo; renderizar solo metadatos de evento (ignorar cualquier campo personal inesperado); vacío sin error; `404` y red con reintento.

### 3.3 Precedencia de validaciones e idempotencia

- **Validación:** la UI aplica solo restricciones básicas de formulario (obligatorios, longitudes, formatos simples) para usabilidad; el servidor sigue siendo la autoridad y sus errores `400` se muestran por campo o como error general si el campo no está visible. El cliente no valida reglas de negocio de disponibilidad, ventana de 31 días, DST ni transiciones.
- **Clasificación de errores en orden:** fallo de transporte/timeout/`5xx` → error de red/servicio no destructivo con reintento; `400` → mensaje general + `errors[]` por campo; `404` → estado no encontrado; `409` → mensaje por `code` específico y `suggestedSlot` si existe; respuesta inesperada → mensaje general sin éxito. Nunca se interpreta un error como operación exitosa.
- **Idempotencia:** las respuestas exitosas de operaciones repetidas se aceptan y reflejan sin duplicar elementos ni reenvíos automáticos. Los botones permanecen deshabilitados durante la solicitud en curso y los conflictos que puedan desactualizar la vista disparan/ ofrecen recarga del recurso, reserva o disponibilidad.

### 3.4 Restricciones de BD como respaldo

- No hay cambios de base de datos. Las restricciones únicas y `CHECK` existentes en SQL Server/H2, los bloqueos `@Version`/`PESSIMISTIC_WRITE` y las claves de ocupación del backend siguen siendo la garantía última de exclusividad y límite de pendientes.
- La UI no puede eludir esas restricciones: toda colisión o límite se traduce desde `409` a un mensaje y acción coherente. El filtrado de recursos inactivos es solo de presentación y no altera datos.

### 3.5 Alternativas descartadas

- **Calcular disponibilidad o transiciones en el cliente:** descartado por RNF-2 y por riesgo de divergencia con backend; el cliente solo presenta y envía peticiones.
- **Añadir `resourceId` a las respuestas de reserva/historial:** requeriría cambiar `server/` fuera de alcance; se resuelve con rutas contextuales y modo directo UTC limitado.
- **Mantener todo en un único componente/estado global:** dificulta mantenibilidad y pruebas; se usan features, hooks y rutas enlazables.
- **Actualizaciones optimistas de estado:** pueden mostrar estados falsos ante `409`/red; se prefiere respuesta del servidor y refresco.
- **Filtro de inactivos con nuevo endpoint/parámetro:** requiere backend; se usa `includeInactive` existente y filtrado de presentación.

## 4. Contrato REST, DTOs y errores

No se crean ni modifican endpoints del backend. El cliente consume los contratos existentes; los tipos TypeScript son espejo de los DTOs Java `record` ya validados con `@Valid`.

### 4.1 Endpoints

| Método y ruta | Descripción | Éxito | Errores | RF |
| --- | --- | --- | --- | --- |
| `GET /api/v1/resources?includeInactive={bool}` | Lista recursos activos o todos según filtro; «inactivos» se filtra en presentación. | `200` + `ResourceSummaryResponse[]` | red/`5xx` | RF-1 |
| `GET /api/v1/resources/{id}` | Detalle del recurso. | `200` + `ResourceResponse` | `404`, red/`5xx` | RF-2 |
| `POST /api/v1/resources` | Alta de recurso. | `201` + `ResourceResponse` | `400`, `409`, red/`5xx` | RF-3 |
| `POST /api/v1/resources/{id}/deactivate` | Desactivación de recurso. | `200` + `ResourceResponse` | `404`, `409`, red/`5xx` | RF-4 |
| `GET /api/v1/resources/{resourceId}/availability?from&to` | Disponibilidad por rango de fechas locales del recurso. | `200` + `AvailabilityResponse` | `400`, `404`, `409`, red/`5xx` | RF-5 |
| `POST /api/v1/bookings` | Creación de bloqueo `PENDING`. | `201` + `BookingResponse` | `400`, `404`, `409`, red/`5xx` | RF-6, RF-7, RF-8 |
| `GET /api/v1/resources/{resourceId}/bookings?from&to` | Listado de reservas por recurso y rango. | `200` + `BookingResponse[]` | `400`, `404`, red/`5xx` | RF-9 |
| `GET /api/v1/bookings/{bookingId}` | Detalle individual de reserva. | `200` + `BookingResponse` | `404`, red/`5xx` | RF-10 |
| `POST /api/v1/bookings/{bookingId}/confirm` | Confirmar bloqueo `PENDING`. | `200` + `BookingResponse` | `400`, `404`, `409`, red/`5xx` | RF-11, RF-7, RF-8 |
| `POST /api/v1/bookings/{bookingId}/cancel` | Cancelar bloqueo/reserva. | `200` + `BookingResponse` | `400`, `404`, `409`, red/`5xx` | RF-11, RF-7, RF-8 |
| `POST /api/v1/bookings/{bookingId}/reschedule` | Reprogramar reserva `CONFIRMED`. | `200` + `BookingResponse` | `400`, `404`, `409`, red/`5xx` | RF-11, RF-7, RF-8 |
| `GET /api/v1/bookings/{bookingId}/history` | Historial cronológico de eventos. | `200` + `BookingEventResponse[]` | `404`, red/`5xx` | RF-12 |

No se consume `POST /api/v1/resources/{id}/activate` porque la reactivación está fuera de alcance.

### 4.2 DTOs de entrada y validaciones `@Valid`

Los DTOs Java existentes (`CreateResourceRequest`, `ScheduleWindowRequest`, `CreateBookingRequest`, `ConfirmBookingRequest`, `CancelBookingRequest`, `RescheduleBookingRequest`) se mantienen como `record` inmutables con `@Valid` en controller. En TypeScript se definen tipos espejo y el formulario aplica solo restricciones de UX; la fuente de verdad de validación es el servidor.

| DTO / campo | Validación / normalización esperada | CA |
| --- | --- | --- |
| `CreateResourceRequest` | `name` obligatorio ≤100; `type` en lista cerrada; `capacity` ≥1; `location` ≤150; `description` ≤500; `timezone` IANA válida; `slotDurationMinutes` ≥1; `bufferMinutes` ≥0; `schedule` ≥1 día. | RF-3, CA-3.1–CA-3.3 |
| `ScheduleWindowRequest` | `dayOfWeek` único por día; `openingTime`/`closingTime` `HH:mm`; cierre posterior a apertura; día cerrado sin franja. | RF-3, CA-3.2, CA-2.2 |
| `CreateBookingRequest` | `resourceId` UUID; `startAt` instante UTC; `clientName` obligatorio ≤100; `email` obligatorio válido ≤150; `phone` opcional ≤30; `note` opcional ≤500. | RF-6, CA-6.1–CA-6.2 |
| `ConfirmBookingRequest` / `CancelBookingRequest` | `email` obligatorio válido ≤150; se envía tal como lo introduce el usuario, el servidor normaliza. | RF-11, CA-11.1–CA-11.2 |
| `RescheduleBookingRequest` | `startAt` instante UTC del turno destino; `email` obligatorio válido ≤150. | RF-11, CA-11.3 |

### 4.3 DTOs de salida y mapper

El cliente define interfaces/tipos TypeScript que reflejan exactamente los DTOs de salida inmutables existentes; no hay entidades JPA expuestas ni se añaden campos:

- `ResourceSummaryResponse`: `id`, `name`, `type`, `capacity`, `active`.
- `ResourceResponse`: `id`, `name`, `type`, `capacity`, `location?`, `description?`, `timezone`, `slotDurationMinutes`, `bufferMinutes`, `active`, `schedule[]`, `createdAt`, `updatedAt`, `deactivatedAt?`, `activatedAt?`; cada `ScheduleWindowResponse` con `dayOfWeek`, `openingTime`, `closingTime`.
- `AvailabilityResponse`: `resourceId`, `from`, `to`, `slots[]`; cada `SlotAvailabilityResponse` con `startAt`, `endAt`, `available` (sin datos de ocupante).
- `BookingResponse`: `id`, `startAt`, `endAt`, `status`, `clientName`, `email`, `phone?`, `note?`, `expiresAt?`, `expiredAt?`, `createdAt`, `confirmedAt?`, `cancelledAt?`, `reprogrammedAt?`, `previousStartAt?`, `previousEndAt?`.
- `BookingEventResponse`: `eventType`, `occurredAt`, `fromStatus?`, `toStatus`, `startAt`, `endAt`, `previousStartAt?`, `previousEndAt?`; solo metadatos, sin PII.
- Mapper de presentación: `dateTime` convierte instantes UTC a la zona indicada (recurso o UTC explícito) y `labels` traduce estados/tipos; ningún DTO se muta ni se rellena con datos inventados.

### 4.4 Formato uniforme de error y catálogo

Formato JSON uniforme existente: `timestamp`, `status`, `code`, `message`, `path`, `errors[]` (opcional, `{ field, message }`) y `suggestedSlot` (opcional, `{ startAt, endAt }`). El cliente parsea este contrato; los fallos de transporte se normalizan a un error de cliente diferenciado (`network`) y los `5xx` a error de servidor.

| Excepción / causa | HTTP | `code` | Mensaje / campos / sugerencia en UI | CA |
| --- | --- | --- | --- | --- |
| Datos inválidos, parámetro/rango inválido, turno no elegible, email incorrecto | `400` | `VALIDATION_ERROR`, `MALFORMED_REQUEST`, `INVALID_PARAMETER`, `INVALID_SCHEDULE`, `INVALID_DATE_RANGE`, `INVALID_SLOT`, `EMAIL_MISMATCH` | Mensaje general y errores por campo si existen; conservar formulario; asociar email/turno al campo correspondiente o a error general. | RF-8, CA-8.1–CA-8.3 |
| Recurso o reserva inexistente | `404` | `RESOURCE_NOT_FOUND`, `BOOKING_NOT_FOUND` | Estado de no encontrado con acción de volver al contexto anterior; no mostrar datos de otra entidad. | RF-8, CA-8.4 |
| Turno ocupado | `409` | `SLOT_NOT_AVAILABLE` | «El turno ya no está disponible»; si llega `suggestedSlot`, mostrarlo en hora local como sugerencia no garantizada y permitir precargarlo en el formulario/destino sin autoenvío; nunca mostrar ocupante. | RF-7, CA-7.1–CA-7.4 |
| Límite de pendiente por email | `409` | `PENDING_BOOKING_LIMIT_EXCEEDED` | Explicar que el email ya tiene una reserva `PENDING` vigente y debe confirmarla, cancelarla o esperar expiración. | RF-7, CA-7.5 |
| Recurso inactivo, reserva vencida/iniciada, estado no permitido, recurso ocupado | `409` | `RESOURCE_INACTIVE`, `BOOKING_EXPIRED`, `BOOKING_ALREADY_STARTED`, `INVALID_BOOKING_STATE`, `RESOURCE_BUSY` | Mensaje específico y comprensible; conservar estado visual coherente y ofrecer actualizar/reintentar. | RF-7, CA-7.6–CA-7.7 |
| Nombre de recurso duplicado o desactivación bloqueada | `409` | `DUPLICATE_RESOURCE_NAME`, `RESOURCE_HAS_FUTURE_BOOKINGS` | Mensaje de conflicto específico; conservar formulario o recurso activo según corresponda. | RF-3, RF-4, RF-7 |
| Error interno | `500` | `INTERNAL_ERROR` u otro | Mensaje general de servicio no disponible con reintento; no mostrar trazas ni detalles internos. | RF-13, CA-13.3 |
| Red caída, timeout, respuesta no HTTP/JSON inválido | — | error cliente `NETWORK_ERROR` / `UNEXPECTED_RESPONSE` | Mensaje diferenciado de conexión/servicio con reintento; no asumir éxito ni estado nuevo. | RF-13, CA-13.3–CA-13.5 |

## 5. Reglas de dominio y configuración

- **Presentación temporal:** los instantes de la API son UTC (ISO-8601). `dateTime` usa `Intl.DateTimeFormat('es-ES', { timeZone })` con la zona IANA del recurso cuando existe contexto y `timeZone: 'UTC'` con etiqueta explícita «UTC» en acceso directo. Las horas de horario semanal se muestran como valores locales del recurso (`HH:mm`) junto a su identificador de zona. Los rangos `from`/`to` son fechas locales del recurso y se envían como `YYYY-MM-DD`; el valor inicial por defecto se calcula como hoy en la zona del recurso y seis días posteriores (ventana de 7 días dentro del límite de 31), editable por el usuario. La validación de rango/ventana sigue en el servidor.
- **Sin lógica de negocio duplicada:** no se calculan turnos, solapamientos, sugerencias, expiraciones ni transiciones en cliente; no se reordena el historial (se respeta el orden de la API). Los filtros de estado de recurso son solo de presentación.
- **Configuración:** `VITE_API_BASE_URL` opcional, por defecto `/api/v1`; proxy de desarrollo de Vite `/api` → `http://localhost:8080`; sin credenciales, tokens, secretos ni logs de PII. Sin recarga en caliente de configuración de negocio.
- **Formularios:** horario semanal con los siete días, posibilidad de marcar día cerrado o abierto con apertura/cierre; valores iniciales de conveniencia (lunes a viernes `09:00`–`18:00` y zona del navegador) completamente editables y no vinculantes. Los campos de reserva y acciones conservan valores ante errores; las peticiones en curso bloquean doble envío.
- **Privacidad:** disponibilidad y conflictos solo renderizan campos de turno y `suggestedSlot`; historial solo renderiza metadatos de evento e ignora activamente campos personales inesperados. No se persiste PII en `localStorage`/`sessionStorage` ni se imprime en consola.
- **Accesibilidad y diseño:** HTML semántico, encabezados jerárquicos, etiquetas asociadas, foco visible, navegación por teclado, diálogos con `aria-modal`, mensajes con `aria-live`, objetivos táctiles cómodos y layout fluido desde 320 px sin scroll horizontal no intencionado; el diseño reemplaza la plantilla inicial.
- **Backend:** UTC, `409 Conflict`, `@Transactional` con locks/`@Version`, restricciones únicas, DTOs `record` con `@Valid`, errores uniformes y no borrado físico permanecen sin cambios en `server/`; se verifica que la suite existente sigue en verde.

## 6. Decisiones técnicas (con alternativa descartada)

| ID | Decisión | Alternativa descartada y por qué |
| --- | --- | --- |
| D-1 | Usar `react-router-dom` con rutas contextuales `/resources/:resourceId/...` y rutas directas `/bookings/:bookingId` | Estado local sin URL; perdería enlaces profundos y no resolvería la limitación de `resourceId` del contrato actual. |
| D-2 | Wrapper propio sobre `fetch` con `AbortSignal` y error tipado | Añadir `axios`; `fetch` nativo evita dependencia y permite controlar timeout/aborto y formato de error uniforme. |
| D-3 | Vitest + Testing Library + `jsdom` | Jest; Vitest comparte configuración con Vite/TS, es más simple y evita transformadores extra; Testing Library cubre componentes y accesibilidad básica. |
| D-4 | CSS propio con tokens y media queries, sin framework de UI | Tailwind/MUI/Bootstrap; se evita dependencia y se logra un diseño de portafolio controlado y liviano. |
| D-5 | Estado local, URL y hooks; sin store global | Redux/Zustand; no hay estado compartido complejo que lo justifique y se reduce alcance. |
| D-6 | Modo directo en UTC y sin reprogramación; modo contextual en hora local y con reprogramación | Modificar backend para devolver `resourceId`; fuera de alcance; la ruta contextual mantiene `server/` intacto. |
| D-7 | Catálogo central de errores por `code`/HTTP en `shared/api/errors.ts` | Mensajes dispersos por componente; centralizar garantiza consistencia, privacidad y pruebas únicas. |
| D-8 | Simular `fetch`/módulos `api` en pruebas | Añadir MSW o servidor simulado; no es necesario para unidad/componente y evita dependencia extra. |
| D-9 | Filtro de inactivos con `includeInactive=true` y filtrado de presentación | Nuevo parámetro/endpoint backend; fuera de alcance. |
| D-10 | `Intl.DateTimeFormat` con zona IANA y UTC explícito | Librería de fechas externa o usar zona del navegador; nativo cubre DST y reduce dependencias. |
| D-11 | Refresco tras conflicto y bloqueo de doble envío sin actualizaciones optimistas | Actualización optimista; podría mostrar estados falsos ante carreras/`409` o red caída. |

## 7. Estrategia de pruebas

### 7.1 Pruebas unitarias puras (sin DOM) — `dateTime.test.ts`, `labels.test.ts`

Cubre RF-2, RF-5, RF-6, RF-9–RF-12, RNF-3, RNF-5, RNF-12:

- Conversión UTC a zona local del recurso y a UTC explícito; etiqueta de zona visible.
- Formato de horas de horario, días en español, rango por defecto y fechas `YYYY-MM-DD`.
- Cambios de horario de verano: hora local inexistente/repetida se presentan correctamente desde el instante UTC; no se calculan turnos.
- Formato de cuenta regresiva (minutos/segundos, cero) y traducción de estados/eventos/tipos/errores.

### 7.2 Validación de contratos y API — `apiClient.test.ts`, `resourcesApi.test.ts`, `bookingsApi.test.ts`

Cubre RF-1–RF-12, RF-13, RNF-1, RNF-5:

- Construcción de URLs, query params (`includeInactive`, `from`, `to`) y cuerpos JSON de cada endpoint.
- Parseo de éxitos `200/201`, `400` con `errors[]`, `404`, `409` con y sin `suggestedSlot`, `500`, JSON inválido y error de red/timeout.
- Cancelación con `AbortSignal` y no interpretación de errores como éxito.
- Mapeo de errores a campos y mensajes de usuario sin filtrar trazas.

### 7.3 Hooks y lógica de estado con APIs simuladas — `useApiQuery.test.tsx`, `useCountdown.test.ts`

Cubre RF-6, RF-10, RF-13, RNF-2, RNF-7, RNF-10:

- `useApiQuery`: carga, éxito, error, reintento, limpieza y descarte de respuesta antigua al cambiar dependencias.
- `useCountdown`: reloj inyectado/fake timers, actualización al menos por segundo, llegada a cero, limpieza al desmontar, sin `sleep` real.

### 7.4 Componentes y páginas — `ResourcesListPage.test.tsx`, `ResourceDetailPage.test.tsx`, `CreateResourcePage.test.tsx`, `ResourceAvailabilityPage.test.tsx`, `ResourceAvailabilityPage.create.test.tsx`, `ResourceBookingsPage.test.tsx`, `BookingDetailPage.test.tsx`, `BookingHistoryPage.test.tsx`, `BookingCountdown.test.tsx`, `BookingHistoryTimeline.test.tsx`, `ConfirmDialog.test.tsx`

Cubre RF-1–RF-13, RNF-4–RNF-6, RNF-9, RNF-12:

- Render de estados de carga, vacío, error con reintento y no encontrado en cada vista.
- Recursos: filtro activos/inactivos/todos, detalle/horario/zona, formulario de alta con días abiertos/cerrados, `400` por campo conservando datos, `409` duplicado, desactivación con confirmación y `409` de reservas futuras.
- Disponibilidad: turnos agrupados en hora local, libres/ocupados sin ocupante, turno ocupado no seleccionable, rango inválido/inactivo/`404`, respuestas obsoletas.
- Reserva: creación `PENDING` con confirmación y cuenta regresiva; `409` con `suggestedSlot` mostrado en hora local y precargado al seleccionar sin autoenvío; límite pendiente por email; `400`; red; doble clic.
- Detalle/acciones: contexto local vs directo UTC sin reprogramación, confirmar/cancelar con email y diálogo, idempotencia, `409`/`400`, reprogramación con `suggestedSlot` y turno original conservado, recurso inactivo, red sin asumir estado.
- Historial: orden estable, todos los eventos, `RESCHEDULED` anterior/nuevo, vacío, `404`, red, ausencia de PII incluso con campos inesperados.

### 7.5 Persistencia — no aplica (`H2`/`SQL Server` intactos)

Cubre RNF-1, RNF-8:

- No se añaden `@DataJpaTest`, entidades ni repositorios; no hay cambios de esquema que probar en cliente.
- Las pruebas de persistencia, concurrencia y DST del backend existentes se ejecutan sin modificaciones en `server/` como regresión.

### 7.6 Integración de rutas y flujos — `App.test.tsx` (+ helper `renderApp.tsx`)

Cubre RF-1–RF-13, RNF-6, RNF-11:

- Navegación entre listado, detalle, alta, disponibilidad, listado de reservas, detalle contextual/directo e historial con `MemoryRouter`.
- Verificación de que las rutas contextuales pasan zona horaria/reprogramación y las directas muestran UTC y limitan acciones.
- 404 de ruta y consistencia de enlaces; API simulada sin llamadas reales.

### 7.7 Concurrencia y carreras de UI — `BookingDetailPage.test.tsx`, `ResourceAvailabilityPage*.test.tsx`, `useApiQuery.test.tsx`, `CreateResourcePage.test.tsx`

Cubre RF-6, RF-7, RF-10, RF-11, RF-13, RNF-6, RNF-10:

- Doble clic en crear/confirmar/cancelar/reprogramar/desactivar: una sola petición en curso y un único resultado visual.
- Respuesta antigua de filtro/rango/recurso no sobrescribe la vista nueva.
- Conflicto `409` en acción refresca/permite refrescar y no deja estado optimista falso.
- Idempotencia de confirmar ya confirmado, cancelar ya cancelado y reprogramar al mismo turno sin duplicar UI.
- (La concurrencia real de turnos sigue cubierta por `BookingConcurrencyTest` y `BookingHistoryConcurrencyTest` del backend, sin cambios.)

### 7.8 DST, configuración, rendimiento y migración — `dateTime.test.ts`, `apiClient.test.ts`, `App.test.tsx`, verificación manual

Cubre RNF-1, RNF-3, RNF-8–RNF-10:

- Presentación correcta de instantes UTC en zonas con DST y en UTC directo.
- `VITE_API_BASE_URL`/proxy documentados; fallback `/api/v1`; sin secretos.
- Pruebas sin red real, sin `sleep` y con fake timers; sin polling innecesario más allá de la cuenta regresiva.
- Verificación manual responsiva en anchos representativos (320 px, 768 px, 1280 px), navegación por teclado, foco visible y ausencia de scroll horizontal no intencionado.
- Migración SQL Server: no aplica; se comprueba que no existan archivos de migración nuevos ni cambios en `server/`.

## 8. Matriz de trazabilidad RF → componente/endpoint → prueba

| RF | Componente / endpoint | Prueba(s) exacta(s) | CA / RNF |
| --- | --- | --- | --- |
| RF-1 | `ResourcesListPage`, `ResourceCard`, `resourcesApi.listResources`, `GET /api/v1/resources` | `ResourcesListPage.test.tsx`, `resourcesApi.test.ts`, `App.test.tsx` | CA-1.1–CA-1.6, RNF-9, RNF-10 |
| RF-2 | `ResourceDetailPage`, `ResourceSchedule`, `resourcesApi.getResource`, `GET /api/v1/resources/{id}` | `ResourceDetailPage.test.tsx`, `dateTime.test.ts`, `App.test.tsx` | CA-2.1–CA-2.6, RNF-3, RNF-12 |
| RF-3 | `CreateResourcePage`, `ResourceForm`, `resourcesApi.createResource`, `POST /api/v1/resources` | `CreateResourcePage.test.tsx`, `resourcesApi.test.ts`, `apiClient.test.ts` | CA-3.1–CA-3.8, RNF-6 |
| RF-4 | `ResourceDetailPage`, `ConfirmDialog`, `resourcesApi.deactivateResource`, `POST /api/v1/resources/{id}/deactivate` | `ResourceDetailPage.test.tsx`, `ConfirmDialog.test.tsx`, `resourcesApi.test.ts` | CA-4.1–CA-4.6, RNF-6 |
| RF-5 | `ResourceAvailabilityPage`, `AvailabilitySlotGrid`, `DateRangeForm`, `bookingsApi.getAvailability`, `GET /api/v1/resources/{resourceId}/availability` | `ResourceAvailabilityPage.test.tsx`, `dateTime.test.ts`, `bookingsApi.test.ts` | CA-5.1–CA-5.9, RNF-3, RNF-4 |
| RF-6 | `ResourceAvailabilityPage`, `BookingCreateForm`, `BookingCountdown`, `useCountdown`, `bookingsApi.createBooking`, `POST /api/v1/bookings` | `ResourceAvailabilityPage.create.test.tsx`, `BookingCountdown.test.tsx`, `useCountdown.test.ts` | CA-6.1–CA-6.9, RNF-2, RNF-6 |
| RF-7 | `ApiRequestError`, `errors.ts`, `ConflictNotice`, formularios y acciones de reserva | `apiClient.test.ts`, `labels.test.ts`, `ResourceAvailabilityPage.create.test.tsx`, `BookingDetailPage.test.tsx`, `CreateResourcePage.test.tsx`, `ResourceDetailPage.test.tsx` | CA-7.1–CA-7.8, RNF-5 |
| RF-8 | `errors.ts`, `FormField`, `FeedbackBanner`, `StateFeedback`, páginas de recursos/reservas | `apiClient.test.ts`, `CreateResourcePage.test.tsx`, `ResourceDetailPage.test.tsx`, `ResourceAvailabilityPage.test.tsx`, `BookingDetailPage.test.tsx`, `BookingHistoryPage.test.tsx` | CA-8.1–CA-8.6, RNF-5 |
| RF-9 | `ResourceBookingsPage`, `DateRangeForm`, `bookingsApi.listBookings`, `GET /api/v1/resources/{resourceId}/bookings` | `ResourceBookingsPage.test.tsx`, `bookingsApi.test.ts`, `dateTime.test.ts` | CA-9.1–CA-9.7, RNF-3 |
| RF-10 | `BookingDetailPage`, `BookingDetails`, `BookingCountdown`, `bookingsApi.getBooking`, `GET /api/v1/bookings/{bookingId}` | `BookingDetailPage.test.tsx`, `BookingCountdown.test.tsx`, `App.test.tsx`, `bookingsApi.test.ts` | CA-10.1–CA-10.7, RNF-3, RNF-6 |
| RF-11 | `BookingActions`, `ReschedulePanel`, `ConfirmDialog`, `bookingsApi.confirm/cancel/reschedule`, endpoints de acción | `BookingDetailPage.test.tsx`, `ConfirmDialog.test.tsx`, `bookingsApi.test.ts`, `apiClient.test.ts` | CA-11.1–CA-11.11, RNF-6 |
| RF-12 | `BookingHistoryPage`, `BookingHistoryTimeline`, `bookingsApi.getHistory`, `GET /api/v1/bookings/{bookingId}/history` | `BookingHistoryPage.test.tsx`, `BookingHistoryTimeline.test.tsx`, `bookingsApi.test.ts`, `dateTime.test.ts` | CA-12.1–CA-12.8, RNF-3, RNF-4, RNF-12 |
| RF-13 | `useApiQuery`, `StateFeedback`, `FeedbackBanner`, `apiClient`, todas las páginas | `useApiQuery.test.tsx`, `apiClient.test.ts`, `ResourcesListPage.test.tsx`, `ResourceDetailPage.test.tsx`, `CreateResourcePage.test.tsx`, `ResourceAvailabilityPage.test.tsx`, `ResourceBookingsPage.test.tsx`, `BookingDetailPage.test.tsx`, `BookingHistoryPage.test.tsx` | CA-13.1–CA-13.6, RNF-5, RNF-10 |

### 8.1 Matriz resumida de RNF

| RNF | Implementación / verificación | Prueba(s) |
| --- | --- | --- |
| RNF-1 | Solo `client/`; contratos existentes; `server/` intacto | `resourcesApi.test.ts`, `bookingsApi.test.ts`; `git diff --name-only -- server` vacío + `./mvnw test` |
| RNF-2 | Sin lógica de negocio; cuenta regresiva desde `expiresAt`; formateo de fechas en cliente | `useCountdown.test.ts`, `BookingCountdown.test.tsx`, `dateTime.test.ts` |
| RNF-3 | `Intl.DateTimeFormat` con zona IANA del recurso o UTC explícito | `dateTime.test.ts`, `ResourceDetailPage.test.tsx`, `ResourceAvailabilityPage.test.tsx`, `BookingDetailPage.test.tsx`, `BookingHistoryPage.test.tsx` |
| RNF-4 | Disponibilidad/conflictos sin ocupante; historial sin PII; sin logs sensibles | `ResourceAvailabilityPage.test.tsx`, `BookingHistoryPage.test.tsx`, `BookingHistoryTimeline.test.tsx`, `apiClient.test.ts` |
| RNF-5 | Catálogo central de errores y mapeo `400/404/409`/red | `apiClient.test.ts`, `labels.test.ts`, pruebas de páginas con errores |
| RNF-6 | Bloqueo de doble envío y manejo de idempotencia | `CreateResourcePage.test.tsx`, `ResourceAvailabilityPage.create.test.tsx`, `BookingDetailPage.test.tsx`, `ResourceDetailPage.test.tsx` |
| RNF-7 | Pruebas unitarias/componentes sin red ni esperas reales | Suite `npm test`; `setup.ts`, fixtures y tests listados en §1.3 |
| RNF-8 | Tipado, lint, build y suite backend intacta | `npm run build`, `npm run lint`, `npm test`; `cd server && ./mvnw test` |
| RNF-9 | Tokens CSS, layout responsivo, semántica, foco y `aria` | `ConfirmDialog.test.tsx`, `App.test.tsx`, verificación manual 320/768/1280 px |
| RNF-10 | Abortos/descarte de respuestas obsoletas, estados sin bloqueo | `useApiQuery.test.tsx`, `ResourceAvailabilityPage.test.tsx`, `BookingDetailPage.test.tsx` |
| RNF-11 | Features, `api/` aislado, componentes tipados, `AppLayout` y rutas | `App.test.tsx`, revisión de estructura; `npm run lint` |
| RNF-12 | Etiquetas y mensajes en español; códigos de dominio preservados si aportan | `labels.test.ts`, `ResourceSchedule.test` vía `ResourceDetailPage.test.tsx`, `BookingHistoryTimeline.test.tsx` |

## 9. Orden de implementación, riesgos y verificación

1. **Aprobación de dependencias y andamiaje:** aprobar lista npm; instalar/actualizar `package.json`/`package-lock.json`; configurar Vite/Vitest/tsconfig/ESLint y `src/test/setup.ts`.
2. **Base compartida:** `shared/api` (tipos, `apiClient`, errores), `shared/utils` (fechas/etiquetas), hooks (`useApiQuery`, `useCountdown`) y componentes compartidos; pruebas unitarias/API/hooks.
3. **Shell de aplicación y diseño:** `main.tsx`, `App.tsx`, `AppLayout`, rutas, 404, `index.css`, `index.html`, limpieza de plantilla y `App.test.tsx`.
4. **Feature recursos:** API, listado con filtro, detalle, formulario de alta, desactivación y pruebas de páginas/componentes.
5. **Feature reservas — consulta y creación:** API de reservas, disponibilidad, grid, formulario de reserva, cuenta regresiva, conflictos con `suggestedSlot`/límite y pruebas.
6. **Feature reservas — gestión:** listado contextual, detalle contextual/directo en UTC, acciones confirmar/cancelar/reprogramar, historial sin PII y pruebas.
7. **Cierre y pulido:** revisar responsividad/accesibilidad, README, `MEMORY.md` al cerrar tareas, revisar `git status` (solo `client/`, `specs/004-client-ui/` y memoria) y ejecutar verificación completa incluyendo backend.

### 9.1 Riesgos y mitigaciones

| Riesgo | Mitigación |
| --- | --- |
| Dependencias npm no aprobadas bloquean implementación | No instalar nada hasta aprobación explícita de la lista mínima; sin librerías de UI/estado/fechas. |
| Contrato de detalle/historial sin `resourceId` | Rutas contextuales con `resourceId` para hora local/reprogramación; rutas directas limitadas a UTC sin reprogramación; no tocar backend. |
| Errores de zona horaria/DST o confusión local vs UTC | Usar `Intl` con zona IANA explícita y etiqueta; pruebas con DST y UTC directo; nunca usar `LocalDateTime` en cliente para cálculos. |
| Respuestas asíncronas obsoletas o dobles envíos | Secuencia/`AbortController` en `useApiQuery`; estado/ref de envío en curso; pruebas con promesas controladas y doble clic. |
| Cuenta regresiva inestable o simulada como estado `EXPIRED` | Hook con reloj inyectado y fake timers; UI solo presenta aviso de vencimiento y espera respuesta real del servidor. |
| Mensajes de error inconsistentes o filtraciones de PII | `ApiRequestError` + catálogo central; nunca renderizar ocupante en disponibilidad/conflictos ni PII en historial; pruebas negativas. |
| Alcance desbordado (reactivar recursos, edición, nuevos endpoints) | Mantener fuera de alcance; no consumir activate; revisar diff contra spec/plan. |
| Diseño responsivo/portafolio deficiente o restos de plantilla | Tokens CSS propios, layout móvil/escritorio, eliminar assets/estilos iniciales, revisión manual y `index.html` en español. |
| Regresión del backend | No modificar `server/`; ejecutar suite completa `./mvnw test` y revisar `git diff --name-only -- server` vacío. |

### 9.2 Verificación final

- Durante cada tarea de cliente: `cd client && npm test -- <archivo(s) de prueba>` y `cd client && npm run lint` según aplique.
- Cierre de la spec en cliente: `cd client && npm test`, `cd client && npm run build` y `cd client && npm run lint` en verde, sin pruebas rojas ni omitidas inesperadas.
- Regresión backend sin cambios: `cd server && ./mvnw test` en verde.
- Revisión de alcance: `git diff --name-only -- server` vacío; cambios solo en `client/`, `specs/004-client-ui/` y `MEMORY.md` si corresponde; sin secretos, sin `System.out.println`, sin dependencias no aprobadas.
- Verificación manual responsiva/accesible en 320 px, 768 px y 1280 px, con navegación por teclado y mensajes de carga/vacío/error claros.
