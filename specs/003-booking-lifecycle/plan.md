# Plan técnico 003 — Historial de reservas y notificaciones desacopladas

> Implementa `specs/003-booking-lifecycle/spec.md` (RF-1 a RF-4, RNF-1 a RNF-8). Alcance: **solo backend (`server/`)**. **Sin dependencias Maven/npm nuevas**. Todo lo que sigue respeta `docs/constitution.md` (UTC, `409 Conflict`, DTOs `record` con `@Valid`, errores uniformes, tests obligatorios, mínimo alcance y sin secretos) y `AGENTS.md`.
> **Cambio de esquema sujeto a aprobación explícita:** este plan propone una tabla nueva `booking_events` y su migración manual `sqlserver-migration.sql` (§2). No debe implementarse hasta que el usuario apruebe el plan y el esquema.

## 0. Alcance, supuestos y decisiones previas

- Cubre **RF-1 a RF-4** y **RNF-1 a RNF-8**: historial append-only del ciclo de vida, consulta de detalle e historial de una reserva, notificaciones simuladas desacopladas tras el commit y compatibilidad total con la spec 002.
- **No se duplican ni reimplementan** `availability`, `create`, `confirm`, `cancel`, `reschedule`, `listByResource`, `PendingBookingExpirationService` ni la desactivación de recursos: solo se instrumenta el registro de eventos en los puntos de transición ya existentes y se añaden dos consultas REST de solo lectura. Los estados `PENDING`, `CONFIRMED`, `CANCELLED` y `EXPIRED`, sus transiciones y contratos de error no cambian.
- **Respuestas de clarificación incorporadas a la spec:** `CREATED` también notifica; detalle e historial son estrictamente de solo lectura (no ejecutan expiración perezosa ni generan eventos/notificaciones); sin backfill retroactivo (una reserva anterior sin eventos devuelve historial vacío); `RESCHEDULED` incluye turno anterior y nuevo en UTC; la notificación se invoca de forma síncrona justo después del commit (AFTER_COMMIT), sin asincronía ni colas; la notificación incluye `resourceId`, turno en UTC y, en `RESCHEDULED`, el turno anterior y el nuevo, nunca datos personales (nombre, email, teléfono ni nota).
- **Supuestos existentes que se conservan:** base de datos H2 en tests (`MODE=MSSQLServer`, `LOCK_TIMEOUT`, `jdbc.time_zone=UTC`), SQL Server en producción con `ddl-auto: update` y migración manual para BD existentes; `Clock` inyectable de `TimeConfig`; locks pesimistas recurso → reserva; `REQUIRES_NEW` para expiración perezosa; sin autenticación ni roles.
- **Dependencias/esquema:** ninguna dependencia Maven/npm nueva. Se añade la tabla `booking_events` con índices, FK y `CHECK` compatibles con H2 y SQL Server; no se modifica la tabla `bookings`. El script de migración es manual e idempotente y no lo ejecuta la aplicación.

## 1. Arquitectura y archivos

### 1.1 Archivos modificados

| Archivo | Cambio | Cubre |
| --- | --- | --- |
| `server/src/main/java/com/reservations/api/booking/service/BookingService.java` | Inyecta `BookingHistoryRecorder` por constructor; registra eventos en las transiciones efectivas de `create`, `confirm`, `cancel` y `reschedule` sin alterar validaciones, orden de locks, respuestas ni idempotencia. | RF-1, RF-4, RNF-1, RNF-3 |
| `server/src/main/java/com/reservations/api/booking/service/PendingBookingExpirationService.java` | Inyecta `BookingHistoryRecorder`; por cada `PENDING` vencido que pasa a `EXPIRED` registra el evento dentro de la misma transacción `REQUIRES_NEW`. | RF-1 (CA-1.5, CA-1.6, CA-1.7), RF-3 (CA-3.3), RNF-3 |
| `server/src/main/java/com/reservations/api/booking/api/BookingController.java` | Añade `GET /api/v1/bookings/{bookingId}` y `GET /api/v1/bookings/{bookingId}/history` delegando en `BookingHistoryService`; conserva los 6 endpoints existentes. | RF-2, RF-4 |
| `server/src/main/resources/application.yaml` | Activa formato estructurado de consola para los logs de notificación (`logging.structured.format.console: logstash`), sin secretos ni propiedades nuevas de negocio. | RF-3 (CA-3.5, CA-3.8), RNF-5, RNF-8 |
| `server/src/test/java/com/reservations/api/booking/service/BookingServiceTest.java` | Adapta constructor con `BookingHistoryRecorder` mock; verifica eventos solo en transiciones efectivas y ausencia en idempotentes/rechazos. | RF-1, RNF-3, RNF-6 |
| `server/src/test/java/com/reservations/api/booking/service/PendingBookingExpirationServiceTest.java` | Verifica eventos `EXPIRED` persistidos por expiración perezosa y su conservación cuando la transacción llamante hace rollback. | RF-1, RF-3, RNF-3, RNF-6 |
| `server/src/test/java/com/reservations/api/booking/api/BookingControllerTest.java` | Añade pruebas de los dos endpoints nuevos (códigos, forma JSON, 404/400, historial vacío, sin datos personales); mantiene las pruebas existentes. | RF-2, RF-4, RNF-7 |
| `server/src/test/java/com/reservations/api/booking/api/BookingLifecycleIntegrationTest.java` y demás tests con limpieza de BD | Eliminan eventos antes de reservas en `@BeforeEach` para respetar la FK; sin cambios de comportamiento. | RF-4, RNF-7 |
| `server/src/test/java/com/reservations/api/booking/service/BookingConcurrencyTest.java` | Limpieza de eventos y verificación de no duplicados en escenarios concurrentes existentes si aplica. | RF-1 (CA-1.10), RNF-3 |
| `server/src/test/java/com/reservations/api/booking/service/BookingPerformanceTest.java` | Limpieza de eventos antes de reservas; conserva sus umbrales y consultas de rendimiento. | RF-4, RNF-7 |

### 1.2 Archivos nuevos — dominio, persistencia y servicio `booking/`

| Archivo | Responsabilidad | Cubre |
| --- | --- | --- |
| `server/src/main/java/com/reservations/api/booking/domain/BookingEventType.java` | Enum `CREATED`, `CONFIRMED`, `CANCELLED`, `RESCHEDULED`, `EXPIRED`. | RF-1 (CA-1.1–CA-1.5) |
| `server/src/main/java/com/reservations/api/booking/domain/BookingEvent.java` | Entidad inmutable `@Immutable` de solo inserción para `booking_events`: id numérico, reserva, `resourceId`, tipo, `occurredAt`, estados origen/destino y snapshots de turno anterior/nuevo en UTC; sin setters ni operaciones de borrado. | RF-1 (CA-1.1–CA-1.12), RNF-1, RNF-2 |
| `server/src/main/java/com/reservations/api/booking/repository/BookingEventRepository.java` | Repositorio Spring Data que extiende `Repository<BookingEvent, Long>` (no `JpaRepository`) y expone solo `save` y búsqueda ordenada por reserva; sin métodos `delete` ni actualización. | RF-1 (CA-1.11), RF-2 (CA-2.2), RNF-1 |
| `server/src/main/java/com/reservations/api/booking/service/BookingHistoryRecorder.java` | Construye y persiste el evento desde el estado actual de la reserva, y registra un `TransactionSynchronization` que invoca el puerto de notificación en `afterCommit`; captura fallos sin propagarlos ni filtrar datos personales. | RF-1 (CA-1.6, CA-1.12), RF-3 (CA-3.1–CA-3.10), RNF-3, RNF-4, RNF-5 |
| `server/src/main/java/com/reservations/api/booking/service/BookingHistoryService.java` | Servicio `@Transactional(readOnly = true)` para detalle individual (`BookingResponse`) e historial ordenado (`List<BookingEventResponse>`); no ejecuta expiración perezosa ni invoca notificaciones. | RF-2 (CA-2.1–CA-2.8), RNF-1 |

### 1.3 Archivos nuevos — notificaciones desacopladas `booking/notification/`

| Archivo | Responsabilidad | Cubre |
| --- | --- | --- |
| `server/src/main/java/com/reservations/api/booking/notification/BookingNotification.java` | `record` inmutable con `eventType`, `bookingId`, `resourceId`, `fromStatus`, `toStatus`, `occurredAt`, `startAt`, `endAt`, `previousStartAt`, `previousEndAt`; solo metadatos, nunca datos personales. | RF-3 (CA-3.4, CA-3.5), RNF-5 |
| `server/src/main/java/com/reservations/api/booking/notification/BookingNotificationPort.java` | Puerto de salida desacoplado (`void notify(BookingNotification notification)`) del que depende el ciclo de vida. | RF-3 (CA-3.9), RNF-4 |
| `server/src/main/java/com/reservations/api/booking/notification/LoggingBookingNotificationAdapter.java` | Implementación simulada `@Component` que registra la notificación con SLF4J key-value (`addKeyValue`) en log estructurado, sin datos personales. | RF-3 (CA-3.5, CA-3.8), RNF-5, RNF-8 |

### 1.4 Archivos nuevos — capa HTTP `booking/api/dto/`

| Archivo | Responsabilidad | Cubre |
| --- | --- | --- |
| `server/src/main/java/com/reservations/api/booking/api/dto/BookingEventResponse.java` | `record` inmutable de salida del historial: `eventType`, `occurredAt`, `fromStatus`, `toStatus`, `startAt`, `endAt`, `previousStartAt`, `previousEndAt` (estos dos solo en `RESCHEDULED`; nulos en el resto). | RF-2 (CA-2.2–CA-2.4), RNF-5 |
| `server/src/main/java/com/reservations/api/booking/api/dto/BookingEventMapper.java` | Mapper estático entidad `BookingEvent` → `BookingEventResponse`; nunca expone entidades JPA. | RF-2, RF-4 (CA-4.4), RNF-5 |

### 1.5 Documento/sql auxiliar y pruebas nuevas

| Archivo | Responsabilidad | Cubre |
| --- | --- | --- |
| `specs/003-booking-lifecycle/sqlserver-migration.sql` | Migración manual e idempotente para crear `dbo.booking_events`, su FK, `CHECK` e índice; no crea backfill. | RF-1, RF-2, RNF-7 |
| `server/src/test/java/com/reservations/api/support/TestDatabaseCleaner.java` | Helper de tests que borra `booking_events` antes de `bookings` (sin exponer borrado en la aplicación). | RF-1 (CA-1.11), RNF-6 |
| `server/src/test/java/com/reservations/api/booking/notification/LoggingBookingNotificationAdapterTest.java` | Verifica log estructurado con campos de la notificación y ausencia de datos personales. | RF-3, RNF-5, RNF-8 |
| `server/src/test/java/com/reservations/api/booking/service/BookingHistoryRecorderTest.java` | Verifica persistencia del evento, registro de `afterCommit`, invocación única al puerto y aislamiento de fallos sin datos personales. | RF-1, RF-3, RNF-3, RNF-4, RNF-5 |
| `server/src/test/java/com/reservations/api/booking/service/BookingHistoryServiceTest.java` | Verifica consultas de solo lectura, 404, mapeo y orden sin interacción con expiración ni notificaciones. | RF-2, RNF-1 |
| `server/src/test/java/com/reservations/api/booking/api/dto/BookingEventMapperTest.java` | Verifica campos exactos, origen nulo de `CREATED`, turnos anterior/nuevo de `RESCHEDULED` y ausencia de datos personales. | RF-2, RF-3 (CA-3.5) |
| `server/src/test/java/com/reservations/api/booking/repository/BookingEventRepositoryTest.java` | Pruebas `@DataJpaTest` de identidad, orden estable, FK, `CHECK` e inmutabilidad. | RF-1, RF-2, RNF-1, RNF-6 |
| `server/src/test/java/com/reservations/api/booking/api/BookingHistoryIntegrationTest.java` | Integración completa del historial, notificaciones tras commit, rollback, expiración perezosa, lecturas de solo lectura y fallo del notificador. | RF-1, RF-2, RF-3, RF-4, RNF-1–RNF-6 |
| `server/src/test/java/com/reservations/api/booking/service/BookingHistoryConcurrencyTest.java` | Concurrencia de transiciones con verificación de un único evento/notificación por transición efectiva. | RF-1 (CA-1.10), RF-3 (CA-3.6), RNF-3, RNF-6 |

## 2. Modelo de datos y restricciones (SQL Server + H2)

### 2.1 Tabla `booking_events`

| Columna | Tipo | Restricción | Origen |
| --- | --- | --- | --- |
| `id` | `BIGINT IDENTITY(1,1)` | PK, generado por BD; ordena eventos con igual `occurred_at` | RF-1 (CA-1.1–CA-1.5), RF-2 (CA-2.2) |
| `booking_id` | `UNIQUEIDENTIFIER` | NOT NULL, FK a `bookings(id)` con `ON DELETE NO ACTION` | RF-1, RF-2 |
| `resource_id` | `UNIQUEIDENTIFIER` | NOT NULL; snapshot del recurso para la notificación sin recargar la reserva | RF-3 (CA-3.4) |
| `event_type` | `NVARCHAR(20)` | NOT NULL; `CHECK` en `CREATED, CONFIRMED, CANCELLED, RESCHEDULED, EXPIRED` | RF-1 |
| `occurred_at` | `DATETIMEOFFSET(6)` | NOT NULL; instante UTC del reloj inyectado | RF-1 (CA-1.12), RNF-2 |
| `from_status` | `NVARCHAR(20)` | NULL solo en `CREATED`; si no, en `PENDING, CONFIRMED, CANCELLED, EXPIRED` | RF-1 (CA-1.1–CA-1.5), RF-2 (CA-2.3) |
| `to_status` | `NVARCHAR(20)` | NOT NULL; en `PENDING, CONFIRMED, CANCELLED, EXPIRED` | RF-1, RF-2 |
| `start_at` | `DATETIMEOFFSET(6)` | NOT NULL; turno vigente tras el evento (nuevo turno si `RESCHEDULED`) | RF-3 (CA-3.4), RF-2 (CA-2.3) |
| `end_at` | `DATETIMEOFFSET(6)` | NOT NULL; `end_at > start_at` | RF-3 (CA-3.4), RF-2 (CA-2.3) |
| `previous_start_at` | `DATETIMEOFFSET(6)` | NULL; solo en `RESCHEDULED` | RF-1 (CA-1.4), RF-2 (CA-2.3) |
| `previous_end_at` | `DATETIMEOFFSET(6)` | NULL; solo en `RESCHEDULED` y `previous_end_at > previous_start_at` | RF-1 (CA-1.4), RF-2 (CA-2.3) |

Índices: `ix_booking_events_booking_occurred (booking_id, occurred_at, id)` → soporta la consulta del historial ordenada por `occurred_at asc, id asc`.

Restricciones de integridad:

- `fk_booking_events_booking`: FK a `bookings(id)` sin cascada; una reserva nunca se elimina físicamente y un evento no puede quedar huérfano.
- `ck_booking_events_event_type`, `ck_booking_events_from_status`, `ck_booking_events_to_status`: valores permitidos.
- `ck_booking_events_transition`: forma exacta por tipo: `CREATED` (`NULL` → `PENDING`), `CONFIRMED` (`PENDING` → `CONFIRMED`), `CANCELLED` (`PENDING`/`CONFIRMED` → `CANCELLED`), `RESCHEDULED` (`CONFIRMED` → `CONFIRMED`), `EXPIRED` (`PENDING` → `EXPIRED`).
- `ck_booking_events_reschedule_slots`: `RESCHEDULED` exige ambos `previous_*` no nulos con `previous_end_at > previous_start_at`; los demás tipos los exigen nulos.
- `ck_booking_events_slot_order`: `end_at > start_at`.
- No se usan triggers, columnas calculadas ni índices filtrados (incompatibles con H2 o no portables vía JPA). La ausencia de duplicados se garantiza por los locks pesimistas existentes y por la idempotencia de las transiciones; las restricciones `CHECK` validan la coherencia de cada fila.
- En JPA, `BookingEvent` lleva `@Immutable`, `@Table` con el índice y `@Check` con los mismos nombres/reglas; las columnas son `updatable = false` y no hay setters. `@GeneratedValue(strategy = GenerationType.IDENTITY)` en H2 `MODE=MSSQLServer` y SQL Server.
- Compatibilidad H2: `Instant` se mapea con `jdbc.time_zone=UTC`; los `CHECK` estándar y la FK se generan con `ddl-auto: create-drop` en tests. Al comparar marcas persistidas se admite tolerancia ≤ 1 µs, como en 001/002.

### 2.2 Migración SQL Server

- Se añade `specs/003-booking-lifecycle/sqlserver-migration.sql`, manual e idempotente: crea `dbo.booking_events` solo si no existe (`IF OBJECT_ID(N'dbo.booking_events', N'U') IS NULL`), con PK identity, FK, `CHECK` e índice `IF NOT EXISTS` sobre `sys.indexes`/`sys.check_constraints`. No se ejecuta automáticamente por la aplicación ni por tests; H2 crea el esquema desde anotaciones JPA.
- No se backfillean eventos para reservas existentes (decisión aprobada): las reservas previas conservan historial vacío y su detalle sigue funcionando.
- Tipos temporales: `DATETIMEOFFSET(6)` en SQL Server; si el dialecto JPA no lo emitiera así en primer arranque, se fija `columnDefinition` coherente con la migración sin cambiar el contrato.
- La tabla `bookings` no cambia; la spec 002 y sus scripts de migración permanecen intactos.

### 2.3 Entidad y transiciones de estado

- `Booking` y `BookingStatus` **no cambian**: siguen existiendo los cuatro estados y las mismas transiciones válidas de 002 (`PENDING` → `CONFIRMED`/`CANCELLED`/`EXPIRED`; `CONFIRMED` → `CANCELLED` y reprogramación `CONFIRMED` → `CONFIRMED`; `CANCELLED`/`EXPIRED` terminales). No se añaden estados ni operaciones de cambio de estado (CA-4.1).
- `BookingEvent` es una entidad independiente y append-only; `Booking` no gana colecciones ni relaciones nuevas. Cada transición efectiva escribe exactamente un evento con `occurredAt = now` (instante UTC del reloj inyectado), `fromStatus`/`toStatus` capturados antes/después de la mutación y snapshots de turno:
  - `CREATED`: `fromStatus = null`, `toStatus = PENDING`, `previous* = null`, `startAt/endAt` = turno creado.
  - `CONFIRMED`: `PENDING` → `CONFIRMED`, `previous* = null`.
  - `CANCELLED`: `PENDING` o `CONFIRMED` → `CANCELLED`, `previous* = null`.
  - `RESCHEDULED`: `CONFIRMED` → `CONFIRMED`, `previousStartAt/previousEndAt` = turno anterior y `startAt/endAt` = turno nuevo, todos en UTC.
  - `EXPIRED`: `PENDING` → `EXPIRED`, `previous* = null`, `startAt/endAt` = turno del bloqueo vencido.
- Invariante auditable (RNF-1): para cada reserva, el `toStatus` de cada evento coincide con el `fromStatus` del siguiente y el último `toStatus` coincide con el estado actual de `Booking`. El historial no se modifica ni se elimina; reservas canceladas o expiradas conservan todos sus eventos.
- Las reservas nunca se eliminan físicamente y `booking_events` tampoco se borra desde la aplicación: el repositorio de eventos no declara `delete`/`deleteAll` y no existe endpoint de borrado.

## 3. Concurrencia, atomicidad y casos de uso

### 3.1 Bloqueos y transacciones

- Se mantiene el modelo de 002: toda mutación (`create`, `confirm`, `cancel`, `reschedule`) es `@Transactional`, adquiere primero `ResourceRepository.findByIdForUpdate(resourceId)` y después `BookingRepository.findByIdForUpdate(bookingId)` cuando aplica; la expiración perezosa corre en `REQUIRES_NEW` sin lock de recurso. No se añaden locks ni se cambia el orden global recurso → reserva.
- El evento se guarda en la **misma transacción** que el cambio de estado de la reserva: si la transacción hace rollback (validación, conflicto, violación de constraint, error de persistencia), el evento también se revierte (CA-1.6, CA-1.8, RNF-3). Si el cambio se confirma, el evento existe exactamente una vez.
- `BookingHistoryRecorder.record(...)` exige una sincronización transaccional activa (`TransactionSynchronizationManager.isSynchronizationActive()`); si no la hay, falla rápido con `IllegalStateException` para impedir escrituras de eventos fuera de una transacción controlada. Registra un `TransactionSynchronization` cuyo `afterCommit()` invoca el puerto de notificación.
- En la expiración perezosa (`PendingBookingExpirationService`, `REQUIRES_NEW`), el evento `EXPIRED` se guarda dentro de la transacción hija; su `afterCommit` se dispara cuando la transacción hija confirma, aunque la transacción llamante luego falle o haga rollback (CA-1.7, CA-3.3). Si una misma operación llama a `expireForResource` y `expireForEmail`, el primer lock/cambio deja la reserva en `EXPIRED` y la segunda consulta ya no la selecciona: un solo evento por reserva.
- Las notificaciones se invocan de forma síncrona en `afterCommit` (ya confirmada la transacción; sin transacción de BD abierta para el notificador) y una sola vez por evento persistido. Un fallo del puerto se captura en el callback, se registra sin datos personales y no se relanza; nunca revierte la reserva ni cambia la respuesta (CA-3.7, CA-3.8, CA-3.10, RNF-4).
- Las consultas de detalle e historial usan `@Transactional(readOnly = true)`, no adquieren locks, no llaman a `PendingBookingExpirationService` y no registran eventos ni notificaciones (CA-2.8).
- Las violaciones de integridad de `bookings` siguen traduciéndose igual que en 002 (únicas → 409); una violación inesperada en `booking_events` revierte toda la transacción y termina en 500 `INTERNAL_ERROR` sin filtrar SQL. No se introducen nuevos conflictos de negocio.

### 3.2 Algoritmo por caso de uso

- **`create(request)`:** se conserva exactamente el algoritmo de 002 (validación, locks recurso, expiraciones perezosas, comprobaciones de turno/límite, `saveAndFlush` con traducción de constraints). Solo si `saveAndFlush` tiene éxito se llama a `recorder.record(savedBooking, CREATED, null, now, null, null)`; después se mapea la respuesta `201`. Cualquier rechazo previo o violación de constraint no deja evento ni notificación. Al commit, la sincronización emite la notificación `CREATED` con `resourceId` y turno.
- **`confirm(bookingId, email)`:** se conserva el orden de 002 (proyección `resourceId`, lock recurso, expiración perezosa, lock reserva, email, recurso activo, estado). Si el estado es `CONFIRMED` se devuelve 200 idempotente sin evento; `CANCELLED`/`EXPIRED` y demás rechazos no registran evento. En la rama `PENDING` válida se captura el origen `PENDING`, se ejecuta `booking.confirm(now)` y se llama a `recorder.record(booking, CONFIRMED, PENDING, now, null, null)` antes de devolver 200. La rama defensiva de expiración al confirmar no persiste un evento en la transacción que será revertida: la expiración efectiva ya la hizo `PendingBookingExpirationService` en `REQUIRES_NEW` con su evento y notificación (CA-1.5, CA-1.7).
- **`cancel(bookingId, email)`:** se conserva el orden de 002 (incluido permitir recurso inactivo y la idempotencia de `CANCELLED`). En `PENDING` o `CONFIRMED` válidos se captura el estado origen antes de `booking.cancel(now)` y se registra `CANCELLED` con ese origen (`PENDING` o `CONFIRMED`), `now` y snapshots del turno; los rechazos por vencimiento, turno iniciado o estado `EXPIRED` no añaden eventos, y la idempotencia `CANCELLED` no registra nada.
- **`reschedule(bookingId, startAt, email)`:** se conserva el orden de 002 y la idempotencia cuando `startAt` coincide con el actual (200 sin evento). Si el destino es válido y distinto, se capturan `previousStartAt = booking.getStartAt()` y `previousEndAt = booking.getEndAt()` antes de `booking.reschedule(newStart, newEnd, now)`; tras `saveAndFlush` sin violación se registra `RESCHEDULED` (`CONFIRMED` → `CONFIRMED`, `now`, turno anterior y nuevo). Si la constraint de ocupación falla, la transacción se revierte y no queda evento; la reserva original permanece intacta.
- **Expiración perezosa (`expireForResource`/`expireForEmail`):** por cada `PENDING` vencido bloqueado, `booking.expire(now)` y `recorder.record(booking, EXPIRED, PENDING, now, null, null)` dentro de la misma transacción `REQUIRES_NEW`. Al confirmar la hija se dispara la notificación del evento `EXPIRED`; si la operación llamante luego lanza 409/400, el estado `EXPIRED`, el evento y la notificación se conservan (CA-1.7, CA-3.3). Los bloqueos no vencidos y las reservas `CONFIRMED`/`CANCELLED` no generan eventos.
- **Detalle individual (`GET /bookings/{bookingId}`):** `BookingHistoryService.getBooking` busca la reserva por id; si no existe lanza `BookingNotFoundException` (404); si existe mapea a `BookingResponse` con `BookingMapper.toResponse`. No ejecuta expiración ni notificaciones; funciona para cualquier estado y recurso inactivo.
- **Historial (`GET /bookings/{bookingId}/history`):** `BookingHistoryService.getHistory` verifica existencia de la reserva (404 si no existe), consulta `BookingEventRepository` ordenando por `occurredAt asc, id asc`, mapea cada evento con `BookingEventMapper.toResponse` y devuelve la lista (vacía si la reserva existe sin eventos). No incluye datos personales ni expone entidades JPA.
- **Notificación simulada (`LoggingBookingNotificationAdapter`):** `recorder` construye `BookingNotification` con los snapshots del evento (sin consultar la reserva ni el recurso después del commit) e invoca `BookingNotificationPort`. El adaptador registra una línea estructurada con `notificationType=BOOKING_LIFECYCLE`, `eventType`, `bookingId`, `resourceId`, `fromStatus`, `toStatus`, `occurredAt`, `startAt`, `endAt` y, si aplica, `previousStartAt`/`previousEndAt`. Si el puerto lanza `RuntimeException`, `BookingHistoryRecorder` registra un log de error con los mismos metadatos y `exceptionType` (sin `exception.getMessage()` ni stacktrace con contenido arbitrario) y no relanza.

### 3.3 Precedencia de validaciones e idempotencia

- Las mutaciones mantienen sin cambios la precedencia e idempotencia de §3.6 del plan 002. El registro del evento ocurre **después** de superar todas las validaciones y de persistir el cambio de estado; nunca antes de un rechazo.
- **Idempotencia:** `confirm` sobre `CONFIRMED`, `cancel` sobre `CANCELLED` y `reschedule` al mismo turno devuelven 200 sin mutar estado, sin insertar evento y sin notificar (CA-1.9, CA-3.6). `create` sigue sin ser idempotente; un conflicto devuelve 409 sin evento.
- **Consultas:** UUID de path inválido → 400 `INVALID_PARAMETER` (ya cubierto por `MethodArgumentTypeMismatchException`); reserva inexistente → 404 `BOOKING_NOT_FOUND`; reserva existente sin eventos → 200 `[]`; reserva existente en cualquier estado o con recurso inactivo → 200 (CA-2.5–CA-2.7).
- **Expiración perezosa previa:** en confirmar/cancelar/reprogramar, la expiración hija puede persistir `EXPIRED` + evento + notificación aunque la operación principal responda 409 por email incorrecto, recurso inactivo o estado no permitido; es la única excepción permitida por CA-1.8/CA-3.3.

### 3.4 Restricciones de BD como respaldo

- `fk_booking_events_booking` impide eventos para reservas inexistentes; el evento se guarda siempre después de que la reserva existe (en creación, tras `saveAndFlush`).
- Los `CHECK` de tipo/transición/campos de reprogramación y orden de turnos rechazan cualquier fila incoherente incluso si se insertara fuera del servicio. Al construirse los eventos solo desde transiciones válidas del servicio, una violación indicaría un bug y revierte la transacción completa (la reserva no cambia y no se notifica).
- Las restricciones únicas existentes de `bookings` (`ux_bookings_occupancy_key`, `ux_bookings_pending_email_key`) siguen siendo la garantía última de exclusividad y su traducción a 409 no cambia. No se añaden restricciones únicas sobre `booking_events` porque `RESCHEDULED` puede repetirse y las transiciones de único evento ya están serializadas por los locks y la idempotencia.

### 3.5 Alternativas descartadas

- **Guardar eventos en columnas/JSON de `bookings` o usar Hibernate Envers:** un historial variable no cabe en columnas fijas; Envers añade dependencia/tablas propias y complica el control de snapshots y de logs; se prefiere tabla explícita `booking_events` y entidad `@Immutable` sin dependencias.
- **Invocar la notificación dentro de la transacción o con `@Async`/cola:** dentro de la transacción un fallo revertiría la reserva y una demora mantendría abierta la transacción; `@Async`/cola contradicen la decisión aprobada de invocación síncrona justo tras commit y añaden infraestructura no pedida. Se usa `TransactionSynchronization.afterCommit` síncrono y aislado.
- **Llamar al logger directamente desde `BookingService`:** acopla el ciclo de vida a la implementación de log e impide sustituirla; se usa el puerto `BookingNotificationPort` + adaptador.
- **Repositorio de eventos como `JpaRepository`:** expondría `delete`/`deleteAll`/actualizaciones incompatibles con la inmutabilidad; se extiende `Repository` con solo `save` y consulta ordenada.
- **PK UUID para eventos:** no preserva el orden de registro para eventos con el mismo instante UTC; se usa `BIGINT IDENTITY` como desempate estable además de `occurredAt`.
- **Reconstruir el historial con `Booking` y sus marcas:** la entidad solo conserva la última reprogramación y no registra si un evento ocurrió por expiración/confirmación; no permite auditoría completa ni detección de duplicados.
- **Ejecutar expiración perezosa en detalle/historial:** facilitaría un estado más “fresco”, pero contradice la decisión aprobada de solo lectura y generaría eventos/notificaciones en una consulta; se separa en `BookingHistoryService` con `readOnly = true`.
- **Backfill retroactivo de eventos:** no hay información histórica fiable de cada transición y la decisión aprobada es no inventarla; las reservas previas devuelven historial vacío.

## 4. Contrato REST, DTOs y errores

### 4.1 Endpoints

Todos bajo `/api/v1`; se conservan sin cambios los 6 endpoints de 002. Los nuevos son de solo lectura, sin cuerpo de solicitud y sin autenticación (fuera de alcance).

| Método y ruta | Descripción | Éxito | Errores | RF |
| --- | --- | --- | --- | --- |
| `GET /api/v1/bookings/{bookingId}` | Detalle individual de la reserva existente; devuelve el mismo contrato que el listado de 002. | `200` + `BookingResponse` | `400` `INVALID_PARAMETER` (UUID mal formado), `404` `BOOKING_NOT_FOUND` | RF-2, RF-4 |
| `GET /api/v1/bookings/{bookingId}/history` | Historial cronológico de eventos de la reserva en UTC. | `200` + `List<BookingEventResponse>` (array; `[]` si no hay eventos) | `400` `INVALID_PARAMETER`, `404` `BOOKING_NOT_FOUND` | RF-2, RF-4 |

- El detalle y el historial devuelven los mismos códigos y formato uniforme que el resto de la API; no hay endpoint de escritura de historial ni de notificaciones.

### 4.2 DTOs de entrada y validaciones `@Valid`

- No se añaden DTOs de entrada ni cuerpos JSON nuevos. El único parámetro es `bookingId` (`UUID`) en el path; Spring MVC convierte el tipo y `GlobalExceptionHandler` ya traduce un UUID inválido a 400 `INVALID_PARAMETER` con `errors[].field = "bookingId"`. No se requiere `@Valid` en los nuevos métodos.
- Los DTOs de entrada existentes de 002 (`CreateBookingRequest`, `ConfirmBookingRequest`, `CancelBookingRequest`, `RescheduleBookingRequest`) no cambian ni exigen campos nuevos (CA-4.2, CA-4.3).

### 4.3 DTOs de salida y mapper

- **Detalle individual:** reutiliza `BookingResponse` y `BookingMapper.toResponse` sin modificar campos (`id`, `startAt`, `endAt`, `status`, `clientName`, `email`, `phone`, `note`, `expiresAt`, `expiredAt`, `createdAt`, `confirmedAt`, `cancelledAt`, `reprogrammedAt`, `previousStartAt`, `previousEndAt`). Es exactamente el contrato del listado de 002 (CA-2.1); no incluye `resourceId` ni `updatedAt` y sí incluye datos de contacto porque el detalle es administrativo (RNF-5).
- **Historial:** `BookingEventResponse` con campos exactos:
  - `eventType` (`BookingEventType`: `CREATED`, `CONFIRMED`, `CANCELLED`, `RESCHEDULED` o `EXPIRED`),
  - `occurredAt` (`Instant` UTC),
  - `fromStatus` (`BookingStatus`, `null` solo en `CREATED`),
  - `toStatus` (`BookingStatus`),
  - `startAt`, `endAt` (`Instant` UTC del turno vigente tras el evento; en `RESCHEDULED`, el turno nuevo),
  - `previousStartAt`, `previousEndAt` (`Instant` UTC, no nulos solo en `RESCHEDULED`).
- El historial no incluye `bookingId`, `resourceId`, datos de contacto ni campos internos de persistencia; nunca serializa `BookingEvent` ni `Booking`. Los campos nulos se serializan como `null` de forma uniforme, coherente con los DTOs existentes.
- `BookingEventMapper` es estático y puro; `BookingHistoryService` construye listas inmutables (`List.copyOf` o `toList()`).

### 4.4 Formato uniforme de error y catálogo

Formato JSON uniforme existente: `timestamp`, `status`, `code`, `message`, `path` y, cuando aplique, `errors`/`suggestedSlot`. No se añaden códigos nuevos en `ErrorCode` ni se cambian mensajes existentes.

| Excepción / causa | HTTP | `code` | Mensaje / campos | CA |
| --- | --- | --- | --- | --- |
| `BookingNotFoundException` en detalle/historial | `404` | `BOOKING_NOT_FOUND` | Mensaje uniforme de 002; sin datos de la reserva ni del ocupante | CA-2.5, CA-4.4 |
| `MethodArgumentTypeMismatchException` para `bookingId` no UUID | `400` | `INVALID_PARAMETER` | `errors[].field = "bookingId"` (“El valor del parámetro no es válido.”) | CA-4.4, RNF-7 |
| `PessimisticLockingFailureException` (mutaciones existentes) | `409` | `RESOURCE_BUSY` | Sin cambios; la notificación no bloquea locks | CA-4.2 |
| `DataIntegrityViolationException` no traducida (incluye `booking_events` inesperada) | `500` | `INTERNAL_ERROR` | Mensaje genérico; log sin SQL ni datos personales | CA-3.8, RNF-5 |

- Los errores de las consultas nuevas usan el mismo `ApiError` que el resto de la API; no revelan si una reserva existe cuando el UUID no es válido (400) y para UUID válido inexistente responden 404 uniforme.

## 5. Reglas de dominio y configuración

- **Tipos de evento y transiciones:** `CREATED` (`null` → `PENDING`), `CONFIRMED` (`PENDING` → `CONFIRMED`), `CANCELLED` (`PENDING`/`CONFIRMED` → `CANCELLED`), `RESCHEDULED` (`CONFIRMED` → `CONFIRMED` con turnos anterior y nuevo) y `EXPIRED` (`PENDING` → `EXPIRED`). No se añaden estados ni transiciones nuevas.
- **Tiempo:** todo `occurredAt` y todos los snapshots de turno son `Instant` UTC tomados del `now` calculado con `Clock` inyectado en cada operación; no se usa `Instant.now()` directo ni `LocalDateTime` para el historial. La zona del recurso no interviene en el timestamp del evento (CA-1.12, RNF-2).
- **Orden y consistencia:** el historial se ordena por `occurredAt asc, id asc`; el `id` identity desempata eventos con igual instante. Un evento solo se crea en la misma transacción que el cambio de estado efectivo; las operaciones idempotentes/rechazadas no crean eventos; las transiciones concurrentes quedan serializadas por recurso+reserva y una única transición efectiva deja un único evento.
- **Inmutabilidad:** `BookingEvent` sin setters, `@Immutable`, columnas `updatable = false`; `BookingEventRepository` sin `delete`; no hay endpoints de edición/borrado; no se define cascada de borrado desde `bookings`.
- **Solo lectura de consultas:** detalle e historial no ejecutan expiración perezosa; una reserva `PENDING` vencida sigue `PENDING` hasta que una operación de ciclo de vida (disponibilidad, creación, confirmación, cancelación, reprogramación, listado o desactivación) ejecute la expiración existente.
- **Notificaciones:** puerto desacoplado con implementación simulada por logs; síncrona tras commit; máximo un intento por evento persistido (sin reintentos); fallo capturado y registrado sin datos personales; contenido solo con metadatos de evento, `resourceId`, turno(s) y timestamps UTC; nunca nombre, email, teléfono, nota ni cuerpo de solicitud (CA-3.4–CA-3.10, RNF-5).
- **Logs estructurados:** `logging.structured.format.console: logstash` en `application.yaml` y SLF4J key-value (`log.atInfo().addKeyValue(...)`) en el adaptador. Al no requerir dependencias nuevas se usa el soporte nativo de Spring Boot 4.2; si en alguna prueba sin contexto no se aplica formato JSON, el test unitario inspecciona los key-values del evento Logback y la integración verifica el log estructurado en contexto.
- **Configuración:** no se añaden propiedades de aplicación; `bookings.pending-expiration` y `TimeConfig` permanecen igual.

## 6. Decisiones técnicas (con alternativa descartada)

| ID | Decisión | Alternativa descartada y por qué |
| --- | --- | --- |
| D-1 | Tabla y entidad propias `booking_events` append-only con FK a `bookings` e índice `(booking_id, occurred_at, id)`. | Envers/columnas JSON en `bookings`; Envers añade dependencia y tablas automáticas difíciles de controlar, y JSON impide ordenar/consultar con garantías. |
| D-2 | `BookingEvent` con PK `BIGINT IDENTITY` y orden `occurredAt asc, id asc`. | PK UUID; no garantiza orden estable para eventos del mismo instante UTC. |
| D-3 | `BookingHistoryRecorder` guarda el evento en la tx del cambio y registra un `TransactionSynchronization.afterCommit` que invoca el puerto. | Notificar antes del commit; un fallo o rollback emitiría notificaciones falsas o revertiría la reserva. `@Async`/outbox; contradicen la invocación síncrona tras commit aprobada y añaden complejidad. |
| D-4 | Puerto `BookingNotificationPort` + adaptador `LoggingBookingNotificationAdapter` con SLF4J key-value. | Logger directo en `BookingService`; acopla reglas con infraestructura y dificulta sustituir la implementación (CA-3.9). |
| D-5 | `BookingEventRepository extends Repository` con solo `save` y consulta ordenada; `@Immutable` y sin setters. | `JpaRepository`; expone borrado/actualización contrario a la inmutabilidad del historial (CA-1.11). |
| D-6 | `BookingHistoryService` separado con `@Transactional(readOnly = true)` para detalle e historial. | Reutilizar `BookingService`; arrastra la lógica de expiración perezosa y locks de mutación y facilita que una lectura modifique estado. |
| D-7 | Guardar `resourceId` y snapshots `startAt/endAt/previous*` en el evento; notificación construida desde el evento, sin recargar entidades después del commit. | Consultar la reserva/recurso en `afterCommit`; podría requerir transacción/sesión ya cerrada o datos mutados posteriormente, y no preserva el turno anterior de cada reprogramación. |
| D-8 | Reutilizar `BookingResponse` para el detalle y crear `BookingEventResponse` para el historial; el historial se devuelve como array JSON. | Nuevo DTO de detalle duplicado o wrapper extra; el listado de 002 ya usa array y `BookingResponse` es el contrato administrativo existente (CA-2.1, CA-4.2). |
| D-9 | Sin backfill de eventos; reservas legacy devuelven historial vacío. | Reconstruir eventos desde marcas de `Booking`; inventaría transiciones no observadas y mezclaría datos dudosos con auditoría fiable (decisión aprobada). |
| D-10 | Escribir nombre de constraint y datos de evento en el log de fallo de notificación, pero solo `exceptionType` de la excepción (no mensaje ni stacktrace). | Loguear la excepción completa; un mensaje de un adaptador podría arrastrar datos personales a los logs, violando RNF-5/CA-3.8. |

## 7. Estrategia de pruebas

Todas las pruebas de tiempo usan `Clock` inyectado (`MutableClock` o `Clock.fixed` según el caso) y nunca `Thread.sleep` ni esperas reales. Las pruebas de integración limpian `booking_events` antes de `bookings` y `resources`; los tests de concurrencia no llevan `@Transactional` en la clase y verifican invariantes en transacciones frescas de solo lectura. Las pruebas existentes de 002 se mantienen en verde adaptando solo la limpieza/constructor cuando corresponda.

### 7.1 Pruebas unitarias puras (sin Spring) — `BookingEventMapperTest`, `LoggingBookingNotificationAdapterTest`

Cubre RF-2, RF-3, RNF-2, RNF-5, RNF-8:

- `BookingEventMapperTest`: mapea cada tipo de evento con `fromStatus`/`toStatus`, `occurredAt` UTC, snapshots de turno; `CREATED` con `fromStatus` nulo y `previous*` nulos; `RESCHEDULED` con turno anterior y nuevo distintos; ausencia de campos de datos personales en el DTO.
- `LoggingBookingNotificationAdapterTest`: captura el `ILoggingEvent` con un `ListAppender` de Logback y verifica los key-values (`eventType`, `bookingId`, `resourceId`, `fromStatus`, `toStatus`, `occurredAt`, `startAt`, `endAt`, `previous*`); comprueba que el mensaje/formateo no contiene nombre, email, teléfono ni nota; verifica que `CREATED` registra `fromStatus` nulo y que el adaptador no lanza.

### 7.2 Validación de DTO / contratos

No hay DTOs de entrada ni validadores nuevos; los tests existentes de validación de solicitudes de 002 (`CreateBookingRequestValidationTest`, `ConfirmBookingRequestValidationTest`, `CancelBookingRequestValidationTest`, `RescheduleBookingRequestValidationTest`) permanecen sin cambios y en verde. La forma exacta de las respuestas de detalle/historial y la ausencia de datos personales en el historial se verifican en `BookingControllerTest` y `BookingEventMapperTest`.

### 7.3 Servicio con Mockito — `BookingServiceTest`, `BookingHistoryServiceTest`, `BookingHistoryRecorderTest`

Cubre RF-1, RF-2, RF-3, RF-4, RNF-1–RNF-5:

- `BookingServiceTest` (actualizado con `@Mock BookingHistoryRecorder`):
  - `create` exitoso registra `CREATED` (`from = null`, `to = PENDING`, `now`, `previous* = null`) después de `saveAndFlush`; creación rechazada o con `DataIntegrityViolationException` no registra evento.
  - `confirm` válido registra `CONFIRMED` (`PENDING → CONFIRMED`); confirmación idempotente sobre `CONFIRMED`, reserva `CANCELLED`/`EXPIRED` o error de email/recurso no registran evento.
  - `cancel` de `PENDING` registra origen `PENDING`; de `CONFIRMED` registra origen `CONFIRMED`; cancelación idempotente `CANCELLED`, rechazos por inicio/vencimiento/email no registran evento.
  - `reschedule` a turno distinto registra `RESCHEDULED` (`CONFIRMED → CONFIRMED`) con turno anterior y nuevo y `now`; al mismo turno, conflicto o constraint fallida no registra evento.
  - `availability` y `listByResource` no interactúan con el recorder; el resto de las 72 pruebas existentes de precedencia/idempotencia se conservan.
- `BookingHistoryServiceTest`: detalle de reserva existente devuelve `BookingResponse`; reserva inexistente lanza `BookingNotFoundException`; historial verifica existencia antes de consultar y devuelve eventos ordenados del repositorio; reserva sin eventos devuelve lista vacía; no se invoca `PendingBookingExpirationService` ni ningún puerto de notificación; no se exponen datos personales en el historial.
- `BookingHistoryRecorderTest`: construye `BookingEvent` con los datos actuales de la reserva y snapshots de reprogramación; guarda con `BookingEventRepository`; exige sincronización activa; registra la sincronización sin invocar el puerto antes de `afterCommit`; al ejecutar `afterCommit` invoca `BookingNotificationPort` una sola vez con el payload esperado; si el puerto lanza `RuntimeException`, no propaga, registra el fallo sin datos personales (se verifica con captura de logs y una excepción cuyo mensaje contiene un email ficticio que no aparece en el log).

### 7.4 Controlador — `BookingControllerTest` (`@WebMvcTest` + `@MockitoBean`)

Cubre RF-2, RF-4, RNF-5, RNF-7:

- Añade `@MockitoBean BookingHistoryService` (sin alterar los mocks existentes) y pruebas de `GET /api/v1/bookings/{id}` y `GET /api/v1/bookings/{id}/history`:
  - detalle `200` con la forma exacta de `BookingResponse` (16 campos, sin `resourceId`/`updatedAt`);
  - historial `200` con array de `BookingEventResponse` en orden, `fromStatus` nulo en `CREATED`, turnos anterior/nuevo en `RESCHEDULED`, sin claves de datos personales;
  - historial vacío `200` con `[]`;
  - `404 BOOKING_NOT_FOUND` uniforme con `errors` vacío y sin datos de la reserva;
  - `400 INVALID_PARAMETER` para UUID mal formado en ambos endpoints;
  - se conservan todas las pruebas previas de los 6 endpoints de 002 y la compatibilidad de `ApiError` de 001.

### 7.5 Persistencia — `BookingEventRepositoryTest` (`@DataJpaTest` + H2)

Cubre RF-1, RF-2, RNF-1, RNF-2, RNF-6:

- Inserción asigna `id` identity creciente y persiste `occurredAt`/turnos como UTC.
- Búsqueda por reserva devuelve orden `occurredAt asc, id asc`, incluso con dos eventos de la misma marca de tiempo (desempate por id) y no mezcla eventos de otras reservas.
- FK `fk_booking_events_booking` rechaza un evento con `booking_id` inexistente.
- `CHECK` rechaza tipo inválido, `CREATED` con `fromStatus` no nulo, transición incoherente (`CANCELLED` con destino incorrecto), `fromStatus` inválido en `CREATED`, `RESCHEDULED` sin `previous_*` o con `previous_end_at <= previous_start_at`, `end_at <= start_at` y `previous_*` presentes en eventos no reprogramados.
- `@Immutable`/sin setters: verificar que un intento de actualización/borrado no está expuesto por el repositorio (solo `save`/consulta) y que los eventos persisten tras transiciones de la reserva; la limpieza de tests usa SQL/`TestDatabaseCleaner` fuera de la aplicación.
- Compatibilidad H2 con `MODE=MSSQLServer` y `jdbc.time_zone=UTC`; tolerancia ≤ 1 µs al comparar `Instant`.

### 7.6 Integración — `BookingHistoryIntegrationTest` (`@SpringBootTest` + `@AutoConfigureMockMvc`) y `PendingBookingExpirationServiceTest` ampliado

Cubre RF-1, RF-2, RF-3, RF-4, RNF-1–RNF-6:

- **Ciclo completo por HTTP:** crear (201) → detalle `PENDING` y historial `[CREATED]` con `occurredAt = now` del reloj mutable; confirmar → `[CREATED, CONFIRMED]` (`PENDING → CONFIRMED`); reprogramar a otro turno → `RESCHEDULED` con turnos anterior/nuevo UTC; cancelar → `CANCELLED` con origen esperado; verificar cadena de estados y último destino = estado actual.
- **Orden estable UTC:** crear y confirmar con el mismo instante del reloj mutable → dos eventos con igual `occurredAt` devueltos en orden `CREATED` antes de `CONFIRMED`.
- **Idempotencia y rechazos:** confirmar de nuevo `CONFIRMED`, cancelar de nuevo `CANCELLED`, reprogramar al mismo turno → 200 sin nuevos eventos ni notificaciones (verificar conteos y capturas del puerto); operaciones rechazadas por validación, email incorrecto, turno ocupado, recurso inactivo, límite o estado inválido → sin eventos ni notificaciones (salvo expiración perezosa ya persistida).
- **Notificaciones tras commit:** con `@MockitoBean BookingNotificationPort` (o fake de test con captura) verificar que cada evento persistido genera exactamente una llamada con `eventType`, `bookingId`, `resourceId`, estados, `occurredAt` y turnos en UTC, sin datos personales; `CREATED` también notifica; un `RESCHEDULED` lleva turnos anterior y nuevo.
- **Rollback real:** dentro de `TransactionTemplate` con `setRollbackOnly`, invocar una operación de escritura de reserva (unida a la transacción externa) → no se persiste reserva/evento ni se invoca el puerto (no se ejecuta `afterCommit`); validar también que un rechazo por constraint/validación no deja evento ni notificación.
- **Expiración perezosa:** crear `PENDING`, avanzar el reloj mutable más allá de `expiresAt`; invocar detalle/historial → permanece `PENDING`, sin evento ni notificación (solo lectura); luego invocar disponibilidad/confirmación/cancelación/listado/desactivación → se persiste `EXPIRED`, evento `EXPIRED` único y notificación; si la operación que detecta la expiración termina en 409/400 (p. ej. confirmar vencido o email incorrecto), el estado `EXPIRED`, el evento y la notificación se conservan; dentro de `TransactionTemplate` con rollback externo, invocar `expireForEmail` → la transacción hija `REQUIRES_NEW` confirma evento y notificación igualmente.
- **Fallo de notificación:** puerto que lanza `RuntimeException` (con texto que incluye un dato personal ficticio) → la operación original responde éxito (`201`/`200`), la reserva y el evento quedan persistidos, no se revierte nada y el log de fallo no contiene datos personales (se comprueba con `OutputCaptureExtension` o captura de appender).
- **Fallo de BD en evento:** si la inserción del evento falla (se puede forzar con un doble/mock o constraint en test de integración), la transacción completa se revierte y la reserva no cambia; no se notifica (CA-1.6, CA-1.8).
- **Detalle e historial:** disponibles para `CANCELLED`/`EXPIRED` y recurso inactivo; inexistente → 404 uniforme; reserva existente sin eventos (persistida directamente con el repositorio sin pasar por el recorder) → historial `[]`; datos personales presentes en detalle (coherente con listado 002) y ausentes en historial; consultas no modifican estado ni generan notificaciones.
- **`PendingBookingExpirationServiceTest` ampliado:** `expireForResource`/`expireForEmail` persisten eventos `EXPIRED` solo para los `PENDING` vencidos del recurso/email; no crean eventos para bloqueos vigentes, `CONFIRMED` ni `CANCELLED`; el evento tiene `occurredAt` igual al `now` de expiración; al hacer rollback la transacción llamante, el evento y la reserva `EXPIRED` permanecen; la notificación se emite tras commit de la tx hija (captura del puerto).

### 7.7 Concurrencia — `BookingHistoryConcurrencyTest` (`@SpringBootTest`, sin `@Transactional`)

Cubre RF-1 (CA-1.10), RF-3 (CA-3.6), RNF-3, RNF-6:

- Con `ExecutorService` + `CyclicBarrier` + `Future.get` con timeout acotado, repetir escenarios ~10 iteraciones y verificar invariantes en transacción fresca `readOnly`:
  - N creaciones simultáneas al mismo turno → exactamente 1 reserva y 1 evento `CREATED`; el resto 409 sin eventos; la notificación se invocó exactamente una vez.
  - Confirmar vs cancelar (o dos confirmaciones) sobre la misma reserva → una sola transición efectiva y un solo evento/notificación; perdedores idempotentes/rechazados sin eventos.
  - Dos reprogramaciones simultáneas al mismo destino → como máximo un `RESCHEDULED` y una notificación para la ganadora; la perdedora no deja evento ni notificación y conserva su turno original.
  - Expiración en el borde vs confirmación con reloj mutable → un único evento (`EXPIRED` o `CONFIRMED`) y una única notificación correspondiente al estado persistido; nunca ambos.
- Limpiar eventos/notificaciones simuladas antes de cada iteración; el puerto de prueba debe ser seguro para hilos (lista concurrente o mock con conteo seguro).

### 7.8 DST, configuración, rendimiento y migración

Cubre RF-4, RNF-7:

- `BookingDstIntegrationTest` y `BookingExpirationConfigIntegrationTest` conservan sus escenarios de DST/configuración; solo se actualiza la limpieza de BD para borrar `booking_events` antes de `bookings`. El historial no altera zonas horarias ni configuración: los timestamps de eventos siguen siendo `Instant` UTC.
- `BookingPerformanceTest` conserva sus umbrales y consultas de rendimiento de 002; se actualiza la limpieza para la FK y se verifica que la consulta de historial usa el índice `ix_booking_events_booking_occurred` (si se añade comprobación de plan, sin volverla frágil al ruido local).
- `sqlserver-migration.sql` se revisa manualmente como script idempotente (guardas de tabla/índice/constraints, sin backfill); no se ejecuta desde tests ni aplicación. La compatibilidad H2 se valida con las pruebas JPA que crean el esquema desde anotaciones.

## 8. Matriz de trazabilidad RF → componente/endpoint → prueba

| RF | Componente / endpoint | Prueba(s) exacta(s) | CA / RNF |
| --- | --- | --- | --- |
| **RF-1** Registro inmutable de eventos | `BookingEventType`, `BookingEvent`, `BookingEventRepository`, `BookingHistoryRecorder`, `BookingService` (`create`/`confirm`/`cancel`/`reschedule`), `PendingBookingExpirationService` (`REQUIRES_NEW`), `booking_events` | `BookingEventRepositoryTest`, `BookingHistoryRecorderTest`, `BookingServiceTest`, `PendingBookingExpirationServiceTest`, `BookingHistoryIntegrationTest`, `BookingHistoryConcurrencyTest` | CA-1.1–CA-1.12, RNF-1, RNF-2, RNF-3 |
| **RF-2** Detalle e historial REST | `BookingController` (`GET /api/v1/bookings/{id}`, `GET /api/v1/bookings/{id}/history`), `BookingHistoryService`, `BookingEventResponse`, `BookingEventMapper`, `BookingMapper` | `BookingControllerTest`, `BookingHistoryServiceTest`, `BookingEventMapperTest`, `BookingHistoryIntegrationTest`, `BookingEventRepositoryTest` | CA-2.1–CA-2.8, RNF-1, RNF-2, RNF-5 |
| **RF-3** Notificaciones desacopladas | `BookingNotification`, `BookingNotificationPort`, `LoggingBookingNotificationAdapter`, `BookingHistoryRecorder` (`afterCommit`), `application.yaml` (structured logging) | `LoggingBookingNotificationAdapterTest`, `BookingHistoryRecorderTest`, `BookingHistoryIntegrationTest`, `BookingHistoryConcurrencyTest` | CA-3.1–CA-3.10, RNF-4, RNF-5, RNF-8 |
| **RF-4** Compatibilidad con 002 | Contratos sin cambios en `BookingController`, `BookingService`, `PendingBookingExpirationService`, `ResourceService`, `GlobalExceptionHandler`; nuevos GET de solo lectura | Suite existente (`BookingLifecycleIntegrationTest`, `BookingDstIntegrationTest`, `BookingExpirationConfigIntegrationTest`, `BookingControllerTest`, `BookingConcurrencyTest`, `Resource*Test`, `BookingPerformanceTest`) + `BookingHistoryIntegrationTest` | CA-4.1–CA-4.4, RNF-7 |

### 8.1 Matriz resumida de RNF

| RNF | Implementación / verificación | Prueba(s) |
| --- | --- | --- |
| RNF-1 Consistencia e inmutabilidad | Evento y cambio de estado en la misma tx; cadena `toStatus`/`fromStatus`; `@Immutable`; repositorio sin delete; FK/CHECK | `BookingEventRepositoryTest`, `BookingHistoryIntegrationTest`, `BookingHistoryServiceTest` |
| RNF-2 UTC y reloj verificable | `Instant` desde `Clock` inyectado en `occurredAt` y snapshots; `jdbc.time_zone=UTC`; `MutableClock` | `BookingHistoryIntegrationTest`, `BookingEventRepositoryTest`, `BookingHistoryRecorderTest` |
| RNF-3 Atomicidad y concurrencia | Locks recurso→reserva existentes; evento dentro de la tx; `REQUIRES_NEW` de expiración; sin duplicados en transiciones concurrentes | `BookingConcurrencyTest`, `BookingHistoryConcurrencyTest`, `BookingHistoryIntegrationTest` |
| RNF-4 Aislamiento de notificaciones | `afterCommit` síncrono; puerto fuera de la tx; captura de `RuntimeException` sin propagar; respuesta original intacta | `BookingHistoryRecorderTest`, `BookingHistoryIntegrationTest` |
| RNF-5 Privacidad y mínimos datos | `BookingNotification`/`BookingEventResponse` sin nombre/email/teléfono/nota; log de fallo solo con metadatos y `exceptionType`; errores uniformes | `BookingEventMapperTest`, `LoggingBookingNotificationAdapterTest`, `BookingControllerTest`, `BookingHistoryIntegrationTest` |
| RNF-6 Pruebas obligatorias | Unitarias, Mockito, controlador, JPA, integración, concurrencia, expiración y rollback; suite completa en verde | Toda la suite; `./mvnw test` |
| RNF-7 Alcance y compatibilidad | Solo `server/`; sin dependencias nuevas; `client/` y spec 002 intactos; tests existentes en verde | Revisión de diff + suite completa |
| RNF-8 Simulación observable | Logs estructurados SLF4J key-value con campos identificables (`eventType`, `bookingId`, `resourceId`, estados, timestamps/turnos) y formato `logstash` | `LoggingBookingNotificationAdapterTest`, `BookingHistoryIntegrationTest` |

## 9. Orden de implementación, riesgos y verificación

1. **Dominio y persistencia:** crear `BookingEventType`, `BookingEvent`, `BookingEventRepository`, `BookingEventRepositoryTest`, `sqlserver-migration.sql` y `TestDatabaseCleaner`; actualizar la limpieza de tests existentes para la FK. Es el cambio de esquema que requiere aprobación explícita.
2. **Notificaciones desacopladas:** crear `BookingNotification`, `BookingNotificationPort`, `LoggingBookingNotificationAdapter`, `BookingHistoryRecorder`, configurar `logging.structured.format.console` y añadir sus tests unitarios/Mockito.
3. **Integración con el ciclo de vida existente:** inyectar `BookingHistoryRecorder` en `BookingService` y `PendingBookingExpirationService` y registrar eventos en `create`/`confirm`/`cancel`/`reschedule`/expiración; ampliar `BookingServiceTest` y `PendingBookingExpirationServiceTest`.
4. **Consultas REST de solo lectura:** crear `BookingEventResponse`, `BookingEventMapper`, `BookingHistoryService`; añadir los dos GET a `BookingController`; ampliar `BookingControllerTest` y `BookingHistoryServiceTest`; crear `BookingHistoryIntegrationTest`.
5. **Concurrencia y regresión:** crear `BookingHistoryConcurrencyTest`; ajustar limpieza/verificaciones de `BookingConcurrencyTest` y del resto de tests de integración/DST/configuración/rendimiento.
6. **Cierre:** ejecutar `cd server && ./mvnw test` y revisar contra `docs/constitution.md`; actualizar `MEMORY.md` (estado, decisiones de historial/notificaciones/logs, aprendizajes de `afterCommit`/`REQUIRES_NEW`/H2); commits por tarea en inglés con `git add` solo de archivos de la tarea, sin `git push`.

### 9.1 Riesgos y mitigaciones

| Riesgo | Mitigación |
| --- | --- |
| Evento duplicado o fantasma en operaciones concurrentes o idempotentes | Registrar solo en la rama de mutación efectiva, bajo los locks recurso→reserva ya existentes; verificar en `BookingHistoryIntegrationTest` y `BookingHistoryConcurrencyTest`; no registrar en ramas idempotentes/rechazadas. |
| Notificación emitida antes del commit o tras rollback | `TransactionSynchronization.afterCommit` registrado tras guardar el evento; pruebas con rollback externo y expiración `REQUIRES_NEW` verifican que solo se notifica lo confirmado. |
| Fallo de notificación revierte la reserva o filtra datos personales | Callback `afterCommit` captura `RuntimeException`, registra solo metadatos + `exceptionType` y no relanza; test con puerto que lanza excepción con email ficticio verifica que no se filtra ni se revierte. |
| Deadlock o bloqueo por la tabla de eventos | El evento se inserta al final de la tx bajo los locks existentes, sin nuevos locks ni transacciones; expiración hija mantiene su aislamiento y no adquiere lock de recurso. |
| FK rompe limpieza o borrado accidental | `TestDatabaseCleaner` borra eventos antes de reservas solo en tests; producción no tiene endpoint/repositorio de borrado ni cascada; reservas y eventos son inmutables/append-only. |
| Consultas de detalle/historial ejecutan expiración o generan eventos | `BookingHistoryService` con `@Transactional(readOnly = true)` y sin dependencia de `PendingBookingExpirationService`; prueba de reloj avanzado verifica que un `PENDING` vencido sigue `PENDING` al consultar. |
| El histórico `expireAndThrow` de confirm/cancel intenta registrar en una transacción condenada a rollback | La expiración efectiva se concentra en `PendingBookingExpirationService` (`REQUIRES_NEW`), que registra el evento y notifica en su propio commit; la rama defensiva no crea eventos huérfanos y se prueba el camino real de vencimiento. |
| Incompatibilidad H2/SQL Server en identity/`CHECK`/tipos | Usar `@GeneratedValue(IDENTITY)`, `@Immutable`, `@Check` estándar y `DATETIMEOFFSET(6)`; validar con `@DataJpaTest` en H2 `MODE=MSSQLServer`; migración manual revisada e idempotente. |
| Formato de log estructurado altera salida global o no es observable en tests | Usar la propiedad nativa de Spring Boot 4.2 (`logging.structured.format.console: logstash`) y SLF4J key-value; test unitario inspecciona key-values de Logback y test de integración captura salida estructurada. |
| Regresión de rendimiento por insertar eventos en el flujo de reservas | Insertar un único evento por transición con índice por reserva; `BookingPerformanceTest` existente sigue en verde y la consulta de historial usa el índice `(booking_id, occurred_at, id)`. |
| Cambio de esquema sin aprobación | La aprobación del plan incluye explícitamente la tabla `booking_events` y `sqlserver-migration.sql`; no se implementa hasta recibirla. |

### 9.2 Verificación final

- Durante cada tarea: `./mvnw test -Dtest=<...>` (desde `server/`).
- Cierre de la spec: `cd server && ./mvnw test` en verde, sin tests omitidos inesperados, más revisión contra `docs/constitution.md`, alcance (`server/` únicamente), ausencia de dependencias nuevas, `client/` intacto, migración manual revisada y `MEMORY.md` actualizado.
