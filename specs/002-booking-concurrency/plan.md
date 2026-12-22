# Plan técnico 002 — Disponibilidad y reservas con concurrencia estricta

> Implementa `specs/002-booking-concurrency/spec.md` (RF-1 a RF-12, RNF-1 a RNF-11). Solo backend (`server/`). Sin cambios en `client/` y **sin dependencias Maven/npm nuevas**.
> Respeta `docs/constitution.md` (UTC, 409 en colisión, DTOs `record` + `@Valid`, errores uniformes, tests obligatorios, mínimo alcance) y la constitución de spec 001.
> Los cambios de esquema aquí descritos (`bookings` y columnas nuevas) son la propuesta a aprobar antes de codificar (AGENTS: ⚠️ preguntar antes de cambiar esquema).

## 0. Alcance, supuestos y decisiones previas

- Cubre **RF-1 a RF-12** y **RNF-1 a RNF-11** de la spec 002. No se añade autenticación, verificación de email, pagos, notificaciones ni recarga en caliente (fuera de alcance de la spec).
- Se reutiliza `SlotGenerator` (spec 001) como única fuente de turnos (CA-9.1, CA-9.2, CA-9.3, CA-6.4) y `Clock` inyectable (`TimeConfig`) para todo cálculo temporal (RNF-7).
- Se reutiliza el contrato de bloqueo de `ResourceRepository.findByIdForUpdate` (spec 001 §5.2): toda operación de reserva adquiere primero el bloqueo pesimista de la fila del recurso.
- **Capacidad informativa** (CA-8.1): un turno admite un único ocupante vigente.
- **Sin clave de idempotencia en creación** (punto 3 resuelto en plan): un reintento de `POST /bookings` devuelve 409 (turno ocupado por el propio bloqueo o límite por email) y no permite recuperar el id; se acepta como limitación de v1 (§3.6, §5.1). Confirmar y cancelar sí son idempotentes (CA-3.4, CA-5.3).
- **Precedencia y mensajes de conflicto** (punto 5): la precedencia se fija en §3.6 y el catálogo de códigos/mensajes en §5.4; recurso inactivo (409) gana a turno ocupado, y turno ocupado gana a límite por email.
- **Normalización de email** (punto 6): se almacenan `email` (original recortado, para mostrar) y `email_normalized` (`strip` + `toLowerCase(Locale.ROOT)`, usado para límite y propiedad); se detalla en §6.
- **Tensiones con 001** (RNF-11, CA-4.5): la desactivación expira antes los `PENDING` vencidos y evalúa futuras con `startAt > now` (estricto); se detalla en §7.
- Sin tareas de frontend; la conversión de zona horaria de presentación sigue siendo del cliente (RNF-2).

## 1. Arquitectura y archivos

Paquete base `com.reservations.api`. Dominios `resource/` (existente), `booking/` (se amplía), `shared/` (se amplía).

### 1.1 Archivos modificados

| Archivo | Cambio | Cubre |
|---|---|---|
| `server/src/main/resources/application.yaml` | Nueva propiedad `bookings.pending-expiration: ${BOOKING_PENDING_EXPIRATION:PT5M}` | RF-12 (CA-12.1, CA-12.2) |
| `booking/domain/Booking.java` | Ampliar entidad: datos de cliente, marcas temporales, claves únicas `occupancy_key` y `pending_email_key`, `expires_at`, `@Version`, métodos de transición `confirm`, `cancel`, `expire`, `reschedule` | RF-2, RF-3, RF-5, RF-6, RF-10, RF-12 |
| `booking/domain/BookingStatus.java` | Añadir predicados de apoyo (`isActive()`, `isTerminal()`), mantener `blocksDeactivation()` | RF-4, RF-8, RF-10 |
| `booking/repository/BookingRepository.java` | Consultas de solapamiento activo, búsqueda por email/estado, bloqueo pesimista por id y para vencidos por recurso/email; cambiar `existsBlockingFuture` a `b.startAt > :now` | RF-1, RF-2, RF-3, RF-4, RF-5, RF-6, RF-7, RF-8, RF-9 |
| `resource/service/ResourceService.java` | Inyectar `PendingBookingExpirationService`; en `deactivate` expirar `PENDING` vencidos antes de `existsBlockingFuture` | RF-4 (CA-4.5), RNF-11 |
| `shared/error/ErrorCode.java` | Nuevos códigos de §5.4 | RF-11 |
| `shared/error/ApiError.java` | Campo opcional `suggestedSlot` (`@JsonInclude(NON_NULL)`), constructor compatible | RF-8, RF-11 |
| `shared/error/ApiException.java` | Lista opcional de `FieldViolation` y `SuggestedSlot` opcional, constructores compatibles | RF-11 |
| `shared/error/GlobalExceptionHandler.java` | Propagar `errors` y `suggestedSlot` desde `ApiException`; añadir 400 para query param ausente | RF-11, RNF-3 |
| `server/src/test/.../ResourceServiceTest.java` | Ajustar mocks/verificaciones por expiración previa y `>` | RNF-11 |
| `server/src/test/.../BookingRepositoryTest.java` | Añadir casos de restricciones y consultas nuevas | RF-2, RF-4, RF-8 |
| `server/src/test/.../ResourceDeactivationConcurrencyTest.java` | Añadir escenario `PENDING` vencido y borde `startAt == now` | RF-4, RNF-11 |

### 1.2 Archivos nuevos — dominio `booking/domain/`

| Archivo | Responsabilidad | Cubre |
|---|---|---|
| `booking/domain/BookingKeys.java` | Utilidad pura: `occupancyKey(resourceId, startAt)` (`resourceId\|startAt`) y `terminalKey(id)` (`#id`) | RF-8, RF-10 |
| `booking/domain/BookingNotFoundException.java` | `ApiException` 404 `BOOKING_NOT_FOUND` | RF-3, RF-5, RF-6, RF-11 (CA-11.3) |
| `booking/domain/BookingEmailMismatchException.java` | 400 `EMAIL_MISMATCH` con `FieldViolation("email", ...)` | RF-3, RF-5, RF-6, RF-11 (CA-11.2) |
| `booking/domain/InvalidSlotException.java` | 400 `INVALID_SLOT` con `FieldViolation("startAt", ...)` | RF-2, RF-6, RF-9, RF-11 |
| `booking/domain/InvalidDateRangeException.java` | 400 `INVALID_DATE_RANGE` con campos `from`/`to` | RF-1, RF-7, RF-11 |
| `booking/domain/ResourceInactiveException.java` | 409 `RESOURCE_INACTIVE` | RF-1, RF-2, RF-3, RF-6, RF-9, RF-11 |
| `booking/domain/SlotUnavailableException.java` | 409 `SLOT_NOT_AVAILABLE` con `SuggestedSlot` opcional | RF-2, RF-6, RF-8, RF-11 |
| `booking/domain/PendingBookingLimitExceededException.java` | 409 `PENDING_BOOKING_LIMIT_EXCEEDED` | RF-2 (CA-2.11), RF-8 (CA-8.9), RF-11 |
| `booking/domain/BookingExpiredException.java` | 409 `BOOKING_EXPIRED` | RF-3 (CA-3.3), RF-5 (CA-5.4), RF-11 |
| `booking/domain/BookingAlreadyStartedException.java` | 409 `BOOKING_ALREADY_STARTED` | RF-5 (CA-5.7), RF-6 (CA-6.10), RF-11 |
| `booking/domain/InvalidBookingStateException.java` | 409 `INVALID_BOOKING_STATE` | RF-3 (CA-3.5), RF-5 (CA-5.4), RF-6 (CA-6.8), RF-10 (CA-10.2), RF-11 |
| `booking/domain/BookingDateRules.java` | Reglas puras de ventana/range: rango válido (`to >= from`, `to <= from + 30 días`), `localDateOf(instant, zone)`, `withinBookingWindow(startAt, now, zone)` | RF-1 (CA-1.2, 1.7, 1.8), RF-7 (CA-7.3), RF-9 (CA-9.6) |
| `booking/domain/BookingSlotMatcher.java` | Lógica pura: dado recurso + `Instant startAt`, comprobar que coincide exactamente con un turno generado del día local (delegando en `SlotGenerator`) y devolver el `Slot` | RF-2 (CA-2.2, 2.4), RF-6 (CA-6.4), RF-9 (CA-9.1, 9.2, 9.3) |
| `booking/domain/SlotSuggestionResolver.java` | Lógica pura: serie de turnos del día local del recurso; primer inicio estrictamente posterior al turno en conflicto y a `now` que no solape una ocupación activa; nunca anteriores | RF-8 (CA-8.5, 8.6) |

### 1.3 Archivos nuevos — servicio y configuración `booking/`

| Archivo | Responsabilidad | Cubre |
|---|---|---|
| `booking/config/BookingProperties.java` | `@ConfigurationProperties(prefix = "bookings")` con `@DefaultValue("PT5M") Duration pendingExpiration`; valida `> 0` en el constructor compacto (falla el arranque si no) | RF-12 (CA-12.1–12.3), RNF-7 |
| `booking/config/BookingConfig.java` | `@EnableConfigurationProperties(BookingProperties.class)` | RF-12 |
| `booking/service/BookingEmailNormalizer.java` | `strip()` + `toLowerCase(Locale.ROOT)`, sin colapsar espacios internos | RF-2 (CA-2.13), RF-3, RF-5, RF-6 |
| `booking/service/PendingBookingExpirationService.java` | Expiración perezosa en transacción propia `REQUIRES_NEW`: `expireForResource(resourceId, now)` y `expireForEmail(emailNormalized, now)` | RF-4, RF-1 (CA-1.4), RF-7 (CA-7.4), RF-4 (CA-4.5) |
| `booking/service/BookingService.java` | Casos de uso `@Transactional`: `availability`, `create`, `confirm`, `cancel`, `reschedule`, `listByResource`; orquesta locks, expiración, validación, sugerencia y transiciones | RF-1…RF-10, RF-12 |
| `booking/service/BookingSuggestionService.java` (o método privado de `BookingService`) | Carga ocupaciones activas del día del recurso bajo lock y produce `SuggestedSlot` solo en conflicto por turno ocupado | RF-8 (CA-8.5, 8.6) |

### 1.4 Archivos nuevos — capa HTTP `booking/api/`

| Archivo | Responsabilidad | Cubre |
|---|---|---|
| `booking/api/BookingController.java` | 6 endpoints de §5.1; sin lógica de negocio | RF-1, 2, 3, 5, 6, 7 |
| `booking/api/dto/CreateBookingRequest.java` | `record` validado: `resourceId`, `startAt`, `clientName`, `email`, `phone`, `note`; recorta espacios en constructor compacto | RF-2, RF-9, RF-11 |
| `booking/api/dto/ConfirmBookingRequest.java` | `record` con `email` obligatorio válido | RF-3 |
| `booking/api/dto/CancelBookingRequest.java` | `record` con `email` obligatorio válido | RF-5 |
| `booking/api/dto/RescheduleBookingRequest.java` | `record` con `startAt` y `email` obligatorios | RF-6 |
| `booking/api/dto/BookingResponse.java` | Salida con turno, estado, datos de contacto, `expiresAt`, `expiredAt`, `createdAt`, `confirmedAt`, `cancelledAt`, `reprogrammedAt`, `previousStartAt`, `previousEndAt` (sin `updatedAt` ni `resourceId`) | RF-2 (CA-2.9), RF-3, RF-5, RF-6 (CA-6.2), RF-7 (CA-7.2, CA-7.7), RF-10 (CA-10.3) |
| `booking/api/dto/BookingMapper.java` | Entidad → DTO; nunca serializa entidad | RF-11, RNF-3 |
| `booking/api/dto/AvailabilityResponse.java` | `resourceId`, `from`, `to`, `slots` | RF-1 |
| `booking/api/dto/SlotAvailabilityResponse.java` | `startAt`, `endAt`, `available` (sin datos de ocupante) | RF-1 (CA-1.1, 1.5) |
| `shared/error/SuggestedSlot.java` | `record(Instant startAt, Instant endAt)` para el campo opcional de `ApiError` | RF-8 (CA-8.5, 8.6, 8.4), RF-11 |

### 1.5 Documento/sql auxiliar

| Archivo | Responsabilidad | Cubre |
|---|---|---|
| `specs/002-booking-concurrency/sqlserver-migration.sql` | Script manual idempotente de `ALTER TABLE`/índices/constraints para BD SQL Server existente con la tabla `bookings` de 001 (§2.4); no se ejecuta desde la app ni requiere dependencia | RNF-1, RF-8 |

## 2. Modelo de datos y restricciones (SQL Server + H2)

### 2.1 Tabla `bookings` ampliada

Se parte de la tabla provisional de 001 (`id`, `resource_id`, `start_at`, `end_at`, `status`) y se añade:

| Columna | Tipo | Restricción | Origen |
|---|---|---|---|
| `client_name` | `NVARCHAR(100)` | NOT NULL | RF-2 (CA-2.3) |
| `email` | `NVARCHAR(150)` | NOT NULL (original recortado, para mostrar) | RF-2, RF-7 (CA-7.2) |
| `email_normalized` | `NVARCHAR(150)` | NOT NULL | RF-2 (CA-2.13) |
| `phone` | `NVARCHAR(30)` | NULL | RF-2 (CA-2.3) |
| `note` | `NVARCHAR(500)` | NULL | RF-2 (CA-2.3) |
| `expires_at` | `DATETIMEOFFSET(6)` | NULL; CHECK `expires_at IS NULL OR expires_at <= start_at` | RF-2 (CA-2.14), RF-12 (CA-12.4) |
| `expired_at` | `DATETIMEOFFSET(6)` | NULL (momento en que se detectó/marcó `EXPIRED`) | RF-4 (CA-4.3), RF-10 (CA-10.3) |
| `created_at` | `DATETIMEOFFSET(6)` | NOT NULL | RF-2, RF-10 (CA-10.3) |
| `updated_at` | `DATETIMEOFFSET(6)` | NOT NULL | RF-10 |
| `confirmed_at` | `DATETIMEOFFSET(6)` | NULL | RF-3, RF-10 (CA-10.3) |
| `cancelled_at` | `DATETIMEOFFSET(6)` | NULL | RF-5, RF-10 (CA-10.3) |
| `reprogrammed_at` | `DATETIMEOFFSET(6)` | NULL (última reprogramación) | RF-6 (CA-6.2), RF-10 (CA-10.3) |
| `previous_start_at` | `DATETIMEOFFSET(6)` | NULL (turno anterior de la última reprogramación) | RF-6 (CA-6.2), RF-10 (CA-10.3) |
| `previous_end_at` | `DATETIMEOFFSET(6)` | NULL | RF-6 (CA-6.2), RF-10 (CA-10.3) |
| `occupancy_key` | `NVARCHAR(100)` | NOT NULL, **UNIQUE** `ux_bookings_occupancy_key` | RF-8 (CA-8.1, 8.3), RNF-1 |
| `pending_email_key` | `NVARCHAR(150)` | NOT NULL, **UNIQUE** `ux_bookings_pending_email_key` | RF-2 (CA-2.11), RF-8 (CA-8.9), RNF-1 |
| `version` | `BIGINT` | NOT NULL, `@Version` (guarda secundaria de fila) | RNF-1 |

Restricciones `@Check` (compatibles H2 y SQL Server):

- `ck_bookings_end_after_start`: `end_at > start_at` (ya existente).
- `ck_bookings_status`: `status IN ('PENDING','CONFIRMED','CANCELLED','EXPIRED')` (ya existente).
- `ck_bookings_pending_requires_expiry`: `status <> 'PENDING' OR expires_at IS NOT NULL`.
- `ck_bookings_expiry_not_after_start`: `expires_at IS NULL OR expires_at <= start_at` (defensa de CA-2.14).
- `ck_bookings_terminal_keys`: `status IN ('PENDING','CONFIRMED') OR occupancy_key LIKE '#%'`.
- `ck_bookings_pending_key`: `status = 'PENDING' OR pending_email_key LIKE '#%'`.

Claves únicas (garantía en BD de RNF-1 / CA-8.3, sin índices filtrados para compatibilidad H2):

- `occupancy_key`: para `PENDING`/`CONFIRMED` = `resourceId|startAt` (ISO-8601 UTC); para terminales (`CANCELLED`/`EXPIRED`) = `#<bookingId>`. Dos ocupantes activos del mismo turno comparten `resource_id` + `startAt` → violan la clave aunque fallen los locks de aplicación. Los turnos generados de un recurso tienen duración fija y grilla sin solapes, por lo que "mismo turno ⇔ mismo `startAt`" (los solapes de intervalos se validan además en servicio con `[startAt, endAt)`).
- `pending_email_key`: para `PENDING` = `email_normalized`; para `CONFIRMED`/`CANCELLED`/`EXPIRED` = `#<bookingId>`. Garantiza en BD como máximo un `PENDING` por email (CA-2.11) y libera la clave al confirmar/cancelar/expirar.
- `CANCELLED`/`EXPIRED` pueden repetir turno y email porque su clave es su propio id (RF-10 CA-10.4, RF-5 CA-5.5).

Índices adicionales:

- `ix_bookings_resource_start (resource_id, start_at)`: consulta de disponibilidad/listado por rango y solapamientos (RF-1, RF-7, RNF-5).
- `ix_bookings_resource_status_expires (resource_id, status, expires_at)`: expiración perezosa por recurso (RF-4, RNF-5).
- `ix_bookings_email_status (email_normalized, status)`: soporte de límite/consulta por email (RF-2, RNF-5).
- Se conserva `ix_bookings_resource_status_start (resource_id, status, start_at)` de 001.

### 2.2 Entidad `Booking` y transiciones

- Constructor de creación: `id` UUID app, `resource`, `startAt`, `endAt` derivado, `status=PENDING`, `clientName`, `email`, `emailNormalized`, `phone`, `note`, `expiresAt = min(now + pendingExpiration, startAt)`, marcas `createdAt=updatedAt=now`, `occupancyKey=BookingKeys.occupancyKey(...)`, `pendingEmailKey=emailNormalized`.
- `confirm(now)`: solo desde `PENDING`; `status=CONFIRMED`, `confirmedAt=now`, `updatedAt=now`, `pendingEmailKey=terminalKey(id)`; conserva `expiresAt` y el turno sin cambios (CA-3.6, CA-12.5).
- `cancel(now)`: desde `PENDING` o `CONFIRMED`; `status=CANCELLED`, `cancelledAt=now`, `updatedAt=now`, ambas claves pasan a `terminalKey(id)`.
- `expire(now)`: solo desde `PENDING`; `status=EXPIRED`, `expiredAt=now`, `updatedAt=now`, ambas claves a `terminalKey(id)`; nunca borra fila (CA-4.3, CA-10.4).
- `reschedule(newStart, newEnd, now)`: solo desde `CONFIRMED`; guarda `previousStartAt/previousEndAt` del turno actual, fija `startAt/endAt` nuevos, `reprogrammedAt=now`, `updatedAt=now`, `occupancyKey` nueva; `status`, datos de cliente y `pendingEmailKey` (ya `#id`) no cambian (CA-6.2, CA-10.5).
- Métodos de dominio asumen estado validado por servicio; los getters exponen solo lectura.

### 2.3 Compatibilidad H2 (tests)

- Tests usan H2 `MODE=MSSQLServer`, `ddl-auto: create-drop`, `jdbc.time_zone: UTC` (ya configurado). Las restricciones `@UniqueConstraint` y `@Check` se generan desde las anotaciones JPA y son compatibles con H2; no se usan índices filtrados, triggers ni columnas calculadas.
- `Instant` se mapea como timestamp UTC; al comparar marcas en tests aplicar tolerancia ≤ 1 µs (aprendizaje 001).
- Pruebas de persistencia (`@DataJpaTest`) verifican explícitamente las dos claves únicas y los `CHECK` en H2.

### 2.4 Migración / SQL Server

- Se mantiene la estrategia de 001 (D-11): `ddl-auto: update` en SQL Server como fuente de verdad JPA y `create-drop` en H2.
- Para una BD SQL Server ya creada con la tabla `bookings` de 001, `update` no añade de forma fiable columnas NOT NULL con datos existentes ni constraints con nombre. Se incluye `sqlserver-migration.sql` manual e idempotente con `ALTER TABLE bookings ADD ...`, backfill y creación de constraints/índices (`ux_bookings_occupancy_key`, `ux_bookings_pending_email_key`, `ck_bookings_*`, `ix_bookings_*`); se ejecuta una sola vez antes de desplegar. No se añade Flyway ni dependencia.
- Tipos temporales: `Instant` → `DATETIMEOFFSET(6)` (verificar en SQL Server; si el dialecto emite `DATETIME2`, fijar `columnDefinition = "datetimeoffset(6)"` como en 001).
- Sin secretos en configuración: la propiedad de expiración solo usa variable de entorno con valor por defecto `PT5M`.

## 3. Concurrencia, atomicidad y expiración perezosa

### 3.1 Modelo de bloqueos

- **Lock principal: fila del recurso.** Todas las operaciones de reserva (`availability`, `create`, `confirm`, `cancel`, `reschedule`, `listByResource`) son `@Transactional` (no `readOnly`) y adquieren `resourceRepository.findByIdForUpdate(resourceId)` (`@Lock(PESSIMISTIC_WRITE)`, timeout 5 s ya configurado); en confirm/cancel/reschedule es el primer lock tras resolver el `resourceId` con la proyección de §3.1. Así se serializan todas las mutaciones y lecturas con expiración de un mismo recurso y se cumple el contrato de 001 con la desactivación (RF-8 CA-8.2, 8.3, 8.7; RNF-1).
- **Lock secundario: fila de la reserva.** Tras el lock del recurso, `confirm`/`cancel`/`reschedule` bloquean la reserva con `BookingRepository.findByIdForUpdate(bookingId)` (`PESSIMISTIC_WRITE`). Para conocer el `resourceId` se hace una lectura previa sin lock y **solo de la columna `resource_id`** (proyección `findResourceIdById`), no `findById`; así la entidad no queda cacheada en el contexto de persistencia antes de que la transacción hija de expiración modifique su estado. Si no existe → 404.
- **`@Version` en `Booking`** es guarda secundaria de escrituras perdidas; no sustituye al lock pesimista (RNF-1).
- **Restricciones únicas en BD** (`occupancy_key`, `pending_email_key`) son la garantía última aunque fallen locks o exista otra ruta de escritura (CA-8.3, RNF-1); se traducen a 409 (§3.4).
- **Orden global de adquisición:** recurso → (reserva objetivo) ; la expiración perezosa en transacción hija nunca adquiere el lock del recurso (§3.2) para no crear ciclos. Timeout de lock → `PessimisticLockingFailureException` → 409 `RESOURCE_BUSY` (ya mapeado en `GlobalExceptionHandler`).

### 3.2 Expiración perezosa (RF-4)

- `PendingBookingExpirationService` se invoca **dentro de las mismas operaciones** (`availability`, `create`, `confirm`, `cancel`, `reschedule`, `listByResource` y `ResourceService.deactivate`) antes de evaluar disponibilidad, transiciones o reservas futuras (CA-4.2, CA-4.5).
- Métodos:
  - `expireForResource(resourceId, now)`: selecciona `PENDING` del recurso con `expiresAt <= now` con bloqueo pesimista de esas filas y ejecuta `booking.expire(now)` (persiste `EXPIRED` + `expiredAt`, libera claves).
  - `expireForEmail(emailNormalized, now)`: selecciona el `PENDING` de ese email con `expiresAt <= now` con bloqueo pesimista y lo expira; si no hay vencidos, no bloquea ninguna fila. Después el servicio consulta si existe `PENDING` vigente para el límite (como máximo uno por la clave única).
- **Transacción propia `REQUIRES_NEW`:** la expiración se confirma de forma independiente aunque la operación llamante termine lanzando un 409/400 y haga rollback. Ejemplo crítico: confirmar un `PENDING` vencido debe responder 409 **y** dejarlo `EXPIRED` (CA-3.3, CA-4.3); si compartiera transacción, el rollback perdería el cambio. El servicio no adquiere el lock del recurso (ya lo tiene la transacción llamante) y evita así deadlocks; solo bloquea filas `PENDING` vencidas. La expiración perezosa es una acción del sistema: se persiste aunque la solicitud que la detecta luego falle por `EMAIL_MISMATCH` u otro error (CA-4.2, CA-4.3), por lo que no cuenta como modificación imputable a esa solicitud.
- Condición de vencimiento: `expiresAt <= now` (instante exacto cuenta como vencido, CA-3.3 y caso límite). Como `expiresAt <= startAt` por CA-2.14, un turno ya iniciado implica bloqueo vencido; igualmente `confirm`/`cancel` comprueban explícitamente `startAt <= now`.
- `availability` y `listByResource` ejecutan la expiración para que CA-1.4, CA-7.4 y CA-4.3 se cumplan también en lecturas.
- `Clock` inyectable: todos los `now` salen de `clock.instant()`; ninguna entidad ni servicio llama a `Instant.now()` (RNF-7).

### 3.3 Algoritmos por caso de uso

**`availability(resourceId, from, to)`** — RF-1, RF-9:

1. Lock recurso (`findByIdForUpdate`); inexistente → 404; inactivo → 409 `RESOURCE_INACTIVE` (CA-1.10, CA-9.5). 2. Validar rango con `BookingDateRules` (`to >= from`, `to <= from + 30 días`; si no → 400 `INVALID_DATE_RANGE`; CA-1.7, CA-1.8). 3. `now = clock.instant()`. 4. `expireForResource(resourceId, now)`. 5. Cargar reservas activas del recurso solapando `[from.atStartOfDay(zone), to.plusDays(1).atStartOfDay(zone))` (solo `PENDING`/`CONFIRMED`; ya sin vencidas). 6. Para cada día local `from..to`: `SlotGenerator.generate(true, schedule, zone, duration, buffer, day)`; excluir turnos con `startAt <= now` (CA-1.6); marcar `available=false` si solapa alguna reserva activa `[startAt,endAt)` (CA-1.3, CA-8.1) y `true` en caso contrario (CA-1.4); nunca devolver datos del ocupante (CA-1.5). 7. Devolver `AvailabilityResponse` (lista vacía si corresponde; CA-1.11).

**`create(request)`** — RF-2, RF-4, RF-8, RF-9, RF-12:

1. Validación `@Valid` del DTO (400 `VALIDATION_ERROR`; CA-2.3). 2. `now`; `emailNorm`; lock recurso → 404 / 409 inactivo (CA-2.7, CA-9.5). 3. Validar `startAt`: `startAt > now` (CA-2.5); dentro de ventana de 31 días locales (CA-9.6); coincidencia exacta con turno generado vía `BookingSlotMatcher` (CA-2.4, CA-9.1–9.3); `endAt = startAt + slotDuration` (CA-2.2). Fallos → 400 `INVALID_SLOT` con campo `startAt`. 4. `expireForResource(resourceId, now)` y `expireForEmail(emailNorm, now)`. 5. Comprobar ocupación activa solapante `[startAt,endAt)`; si existe → calcular sugerencia (§3.5) y lanzar 409 `SLOT_NOT_AVAILABLE` (CA-2.6, CA-8.2, CA-8.4–8.6). 6. Si el email conserva un `PENDING` vigente (en cualquier recurso) → 409 `PENDING_BOOKING_LIMIT_EXCEEDED` (CA-2.11, CA-2.12). 7. Crear `Booking` con `expiresAt = min(now + properties.pendingExpiration(), startAt)` (CA-12.4, CA-2.14) y `saveAndFlush`; `DataIntegrityViolationException` → traducir por nombre de constraint (§3.4). 8. Devolver 201 (`Location`) con `BookingResponse` (CA-2.9).

**`confirm(bookingId, email)`** — RF-3, RF-4, RF-8, RF-9:

1. Leer solo `resourceId` de la reserva (proyección sin lock) → 404 `BOOKING_NOT_FOUND` (CA-11.3). 2. Lock recurso y `expireForResource(resourceId, now)`. 3. Lock reserva por id. 4. Email normalizado distinto del almacenado → 400 `EMAIL_MISMATCH` campo `email` (CA-3.2). 5. Recurso inactivo → 409 `RESOURCE_INACTIVE` (CA-9.5). 6. Si `CONFIRMED` → 200 idempotente sin cambios (CA-3.4). Si `CANCELLED` → 409 `INVALID_BOOKING_STATE`; si `EXPIRED` → 409 `BOOKING_EXPIRED` (CA-3.5). 7. Si `PENDING`: si `expiresAt <= now` o `startAt <= now` → asegurar `EXPIRED` (la expiración ya lo hizo en su tx; si no, `expire(now)` + flush) y lanzar 409 `BOOKING_EXPIRED` (CA-3.3). 8. `booking.confirm(now)`; devolver 200 (CA-3.1, CA-3.6).

**`cancel(bookingId, email)`** — RF-5, RF-4, RF-8, RF-9:

1. Leer solo `resourceId` de la reserva (proyección sin lock) → 404. 2. Lock recurso y `expireForResource(resourceId, now)`. 3. Lock reserva. 4. Email no coincide → 400 `EMAIL_MISMATCH` (CA-5.2). 5. **No** se rechaza por recurso inactivo (CA-5.6, CA-9.5). 6. Si `CANCELLED` → 200 idempotente (CA-5.3). Si `EXPIRED` → 409 `BOOKING_EXPIRED` (CA-5.4). 7. Si `startAt <= now`: si era `PENDING`, garantizar `EXPIRED` (CA-5.7); lanzar 409 `BOOKING_EXPIRED` (PENDING) o `BOOKING_ALREADY_STARTED` (CONFIRMED) (CA-5.7). 8. `booking.cancel(now)`; devolver 200 (CA-5.1, CA-5.5).

**`reschedule(bookingId, startAt, email)`** — RF-6, RF-4, RF-8, RF-9:

1. Leer solo `resourceId` de la reserva (proyección sin lock) → 404. 2. Lock recurso y `expireForResource(resourceId, now)`. 3. Lock reserva. 4. Email no coincide → 400 `EMAIL_MISMATCH` (CA-6.3). 5. Recurso inactivo → 409 `RESOURCE_INACTIVE` (CA-9.5). 6. Si no es `CONFIRMED` → 409 `INVALID_BOOKING_STATE` (CA-6.8). 7. Si turno actual `startAt <= now` → 409 `BOOKING_ALREADY_STARTED` (CA-6.10). 8. Validar nuevo turno con mismo `BookingSlotMatcher` sobre el recurso de la reserva, futuro y en ventana 31 días (CA-6.4, CA-6.5); fallo → 400 `INVALID_SLOT`. 9. Si nuevo turno == actual → 200 sin cambios (CA-6.7). 10. Comprobar ocupación activa solapante excluyendo la propia reserva; si existe → sugerencia y 409 `SLOT_NOT_AVAILABLE` sin tocar la original (CA-6.6, CA-6.9). 11. `booking.reschedule(newStart, newEnd, now)` y `saveAndFlush`; violación de `occupancy_key` → rollback de la transacción (original intacta) y 409 `SLOT_NOT_AVAILABLE` (CA-6.1, CA-6.9). 12. Devolver 200 (CA-6.2).

**`listByResource(resourceId, from, to)`** — RF-7:

1. Lock recurso → 404 si no existe (CA-7.5); inactivo permitido. 2. Validar rango (400 `INVALID_DATE_RANGE`; CA-7.3). 3. `expireForResource(resourceId, now)` (CA-7.4). 4. Consultar reservas con `startAt < rangeEndInstant AND endAt > rangeStartInstant` orden `startAt asc, id asc` (CA-7.1, orden estable); incluir todos los estados. 5. Mapear a `BookingResponse` con datos de contacto y fechas de gestión (CA-7.2); nada más (CA-7.7); lista vacía si no hay (CA-7.6).

### 3.4 Restricciones de BD como respaldo y traducción de violaciones

- `create` y `reschedule` usan `saveAndFlush` dentro de `try/catch (DataIntegrityViolationException)`. La transacción se revierte al propagar la `ApiException`; no se continúa tras la violación.
- Traducción: si la causa menciona `ux_bookings_pending_email_key` → `PendingBookingLimitExceededException` (409); si menciona `ux_bookings_occupancy_key` → `SlotUnavailableException` (409, sin sugerencia al venir de fallback); otro `DataIntegrityViolationException` no esperado → se relanza (500 `INTERNAL_ERROR`, log). H2 y SQL Server incluyen el nombre de la constraint en el mensaje.
- Con los locks de recurso, la ocupación del mismo recurso no debería llegar al fallback; la clave única es defensa en profundidad y la que resuelve carreras de límite por email en recursos distintos (CA-8.3, CA-8.9).

### 3.5 Sugerencia de turno alternativo (RF-8 CA-8.5, 8.6)

- Solo se calcula para conflictos por **turno ocupado** en `create` y `reschedule`; nunca para recurso inactivo, límite por email, estado inválido o fallback de BD.
- Bajo el lock del recurso: día local del turno en conflicto (`startAt.atZone(zone).toLocalDate()`); generar turnos del día con `SlotGenerator.generate(true, ...)`; filtrar `candidate.startAt > conflictedStart` (estrictamente posterior; nunca anteriores) y `> now`; descartar los que solapen reservas activas; el primero en orden cronológico se devuelve como `SuggestedSlot(startAt, endAt)`; si no hay, `null`.
- Es informativo: no reserva ni bloquea; si el cliente reintenta y otro lo tomó, recibirá de nuevo 409 (CA-8.6).
- Se adjunta a `SlotUnavailableException` → `ApiError.suggestedSlot` (§5.4) sin incluir datos del ocupante (CA-8.4, CA-11.5).

### 3.6 Precedencia de conflictos e idempotencia

Orden de evaluación (gana el primero que aplica):

| Orden | Causa | HTTP/código | Aplica en |
|---|---|---|---|
| 1 | Validación de forma (`@Valid`, tipos) | 400 `VALIDATION_ERROR` / `MALFORMED_REQUEST` / `INVALID_PARAMETER` | Todos |
| 2 | Recurso o reserva inexistente | 404 `RESOURCE_NOT_FOUND` / `BOOKING_NOT_FOUND` | Todos |
| 3 | Email no coincide | 400 `EMAIL_MISMATCH` | confirm, cancel, reschedule |
| 4 | Recurso inactivo | 409 `RESOURCE_INACTIVE` | availability, create, confirm, reschedule |
| 5 | Rango/turno inválido (pasado, fuera de ventana, no generado) | 400 `INVALID_DATE_RANGE` / `INVALID_SLOT` | availability, list, create, reschedule |
| 6 | Estado de reserva no permitido / vencido / turno ya iniciado | 409 `BOOKING_EXPIRED` / `BOOKING_ALREADY_STARTED` / `INVALID_BOOKING_STATE` | confirm, cancel, reschedule |
| 7 | Turno ocupado (con sugerencia si aplica) | 409 `SLOT_NOT_AVAILABLE` | create, reschedule |
| 8 | Límite de 1 `PENDING` vigente por email | 409 `PENDING_BOOKING_LIMIT_EXCEEDED` | create |
| 9 | Timeout de lock / violación de constraint no anticipada | 409 `RESOURCE_BUSY` / `SLOT_NOT_AVAILABLE` | Todas las mutaciones |

- La tabla se aplica respetando el orden específico de cada algoritmo de §3.3 (que ya respeta esta prioridad; p. ej. `confirm` comprueba email antes de estado, y recurso inactivo antes de idempotencia, porque CA-9.5 exige conflicto en recurso inactivo).
- **Idempotencia:** `confirm` sobre `CONFIRMED` con email correcto → 200 sin cambios (CA-3.4); `cancel` sobre `CANCELLED` con email correcto → 200 sin cambios (CA-5.3); `reschedule` al mismo turno → 200 sin cambios (CA-6.7); `deactivate`/`activate` de recurso sin cambios respecto de 001. `create` **no es idempotente** (sin `Idempotency-Key` en v1): el reintento recibe 409 y no modifica nada.
- Transiciones concurrentes sobre la misma reserva se serializan con el lock de recurso+reserva; la perdedora recibe el 409 o el 200 idempotente según el estado resultante (CA-8.8).

### 3.7 Alternativas descartadas

- **Solo `@Version` optimista:** no evita dos inserciones simultáneas del mismo turno ni serializa comprobación+inserción; se necesita lock pesimista + única en BD (RNF-1).
- **Índice único filtrado (`WHERE status='PENDING'`) o `EXCLUDE`:** SQL Server no tiene exclusion constraints y H2 no soporta índices filtrados; las claves calculadas `occupancy_key`/`pending_email_key` funcionan igual en ambos.
- **Lock pesimista sobre todas las reservas por email/rango (sin clave única):** no hay fila que bloquear cuando no existe `PENDING` (carrera de dos altas simultáneas); la clave única resuelve el caso sin tabla extra.
- **Expiración en `@Scheduled`:** CA-4.2 exige efecto inmediato sin depender de proceso periódico; se descarta job (y no añade dependencias).
- **Disponibilidad en transacción `readOnly`:** no podría persistir `EXPIRED` al detectar vencidos (CA-4.3); se usa transacción de escritura con lock de recurso.
- **Trigger en BD para solapamientos:** no portable H2/SQL Server vía JPA y más difícil de testear; los locks + claves únicas cubren la garantía.

## 4. Configuración de expiración y reloj

- `BookingProperties` (`@ConfigurationProperties(prefix = "bookings")`) con `@DefaultValue("PT5M") Duration pendingExpiration`; constructor compacto rechaza `null`, `<= 0` (CA-12.1, CA-12.3). Un valor inválido lanza excepción de binding/validación y **impide el arranque** (CA-12.3). Se registra con `@EnableConfigurationProperties` en `BookingConfig`.
- Se lee una sola vez al iniciar (bean singleton); cambios en `application.yaml`/variable de entorno requieren reinicio (CA-12.2, CA-12.6). No hay recarga en caliente ni endpoint de configuración.
- Cada bloqueo fija su `expiresAt` en la creación con `min(now + pendingExpiration, startAt)` y lo persiste; configuraciones posteriores no alteran bloqueos existentes ni confirmados (CA-12.4, CA-12.5, CA-2.14).
- `Clock` sigue siendo el bean de `TimeConfig`; en tests se sustituye por `@Primary` `Clock.fixed`/reloj mutable de test. Ninguna clase de producción usa `Instant.now()` (RNF-7).
- `application.yaml` añade `bookings.pending-expiration: ${BOOKING_PENDING_EXPIRATION:PT5M}` (sin secretos).

## 5. Contratos REST, DTOs y errores uniformes

### 5.1 Endpoints

Todos bajo `/api/v1`, JSON en UTF-8, fechas de rango como `LocalDate` ISO (`YYYY-MM-DD`) interpretadas en la zona horaria del recurso y turnos en `Instant` ISO-8601 UTC (`...Z`). Sin autenticación ni roles (fuera de alcance confirmado).

| Método y ruta | Entrada | Salida / éxito | Errores principales | Cubre |
|---|---|---|---|---|
| `GET /resources/{resourceId}/availability?from=&to=` | Query `from`, `to` (`LocalDate`, obligatorios) | `200 AvailabilityResponse` | 400 `INVALID_DATE_RANGE` / `INVALID_PARAMETER` / `VALIDATION_ERROR`; 404 `RESOURCE_NOT_FOUND`; 409 `RESOURCE_INACTIVE` | RF-1, RF-9, RF-11 |
| `POST /bookings` | `CreateBookingRequest` | `201 BookingResponse` + `Location: /api/v1/bookings/{id}` | 400 `VALIDATION_ERROR` / `INVALID_SLOT`; 404 `RESOURCE_NOT_FOUND`; 409 `RESOURCE_INACTIVE` / `SLOT_NOT_AVAILABLE` / `PENDING_BOOKING_LIMIT_EXCEEDED` | RF-2, RF-4, RF-8, RF-9, RF-12 |
| `POST /bookings/{bookingId}/confirm` | `ConfirmBookingRequest` | `200 BookingResponse` (también idempotente si ya `CONFIRMED`) | 400 `VALIDATION_ERROR` / `EMAIL_MISMATCH`; 404 `BOOKING_NOT_FOUND`; 409 `RESOURCE_INACTIVE` / `BOOKING_EXPIRED` / `INVALID_BOOKING_STATE` | RF-3, RF-4, RF-8, RF-9 |
| `POST /bookings/{bookingId}/cancel` | `CancelBookingRequest` | `200 BookingResponse` (también idempotente si ya `CANCELLED`) | 400 `VALIDATION_ERROR` / `EMAIL_MISMATCH`; 404 `BOOKING_NOT_FOUND`; 409 `BOOKING_EXPIRED` / `BOOKING_ALREADY_STARTED` | RF-4, RF-5, RF-8 |
| `POST /bookings/{bookingId}/reschedule` | `RescheduleBookingRequest` | `200 BookingResponse` | 400 `VALIDATION_ERROR` / `EMAIL_MISMATCH` / `INVALID_SLOT`; 404 `BOOKING_NOT_FOUND`; 409 `RESOURCE_INACTIVE` / `INVALID_BOOKING_STATE` / `BOOKING_ALREADY_STARTED` / `SLOT_NOT_AVAILABLE` (con sugerencia opcional) | RF-4, RF-6, RF-8, RF-9 |
| `GET /resources/{resourceId}/bookings?from=&to=` | Query `from`, `to` (`LocalDate`, obligatorios) | `200 List<BookingResponse>` | 400 `INVALID_DATE_RANGE` / `INVALID_PARAMETER` / `VALIDATION_ERROR`; 404 `RESOURCE_NOT_FOUND` | RF-7, RF-9, RF-11 |

- Los parámetros `from`/`to` ausentes o no parseables se mapean a 400 (`MissingServletRequestParameterException` nuevo en `GlobalExceptionHandler` → `INVALID_PARAMETER` con `FieldViolation` del parámetro; tipo inválido ya lo maneja `MethodArgumentTypeMismatchException`). Formato inválido de `Instant` o JSON → 400 `MALFORMED_REQUEST` con campo de §5.4.
- `POST` de creación y transiciones usan `@Valid` en el cuerpo; los errores de Bean Validation salen como 400 `VALIDATION_ERROR` con `errors[].field`.
- Controlador delgado: solo valida/mapea HTTP y delega en `BookingService`; nunca accede a repositorios ni serializa entidades.

### 5.2 DTOs de entrada

Todos son `record` en `booking/api/dto/` con constructor compacto que aplica `strip()` a textos; los opcionales vacíos o solo espacios se guardan como `null`. Mensajes en español.

| DTO | Campos y validación | Cubre |
|---|---|---|
| `CreateBookingRequest` | `resourceId` `@NotNull UUID`; `startAt` `@NotNull Instant`; `clientName` `@NotBlank @Size(max=100)`; `email` `@NotBlank @Email @Size(max=150)`; `phone` `@Size(max=30)` opcional; `note` `@Size(max=500)` opcional | RF-2 (CA-2.3), RF-9, RF-11 (CA-11.2) |
| `ConfirmBookingRequest` | `email` `@NotBlank @Email @Size(max=150)` | RF-3 (CA-3.1, CA-3.2) |
| `CancelBookingRequest` | `email` `@NotBlank @Email @Size(max=150)` | RF-5 (CA-5.1, CA-5.2) |
| `RescheduleBookingRequest` | `startAt` `@NotNull Instant`; `email` `@NotBlank @Email @Size(max=150)` | RF-6 (CA-6.3, CA-6.4) |

- No se acepta `endAt`, `resourceId` (en reprogramación) ni `status` del cliente: el fin se deriva de la duración fija (CA-2.2), la reprogramación es siempre en el mismo recurso (CA-6.5) y el estado lo fija el servicio. Campos desconocidos en JSON se ignoran o rechazan según configuración por defecto de Jackson (sin cambios respecto de 001).
- El DTO no normaliza a minúsculas; la normalización de email es responsabilidad de `BookingEmailNormalizer` (§6).

### 5.3 DTOs de salida

| DTO | Campos | Cubre |
|---|---|---|
| `AvailabilityResponse` | `resourceId`, `from`, `to`, `slots: List<SlotAvailabilityResponse>` | RF-1 (CA-1.1, CA-1.11) |
| `SlotAvailabilityResponse` | `startAt`, `endAt`, `available` — **nunca** id, datos del cliente ni estado de la reserva ocupante | RF-1 (CA-1.3–CA-1.5), RF-8 (CA-8.4), RNF-10 |
| `BookingResponse` | `id`, `startAt`, `endAt`, `status`, `clientName`, `email`, `phone`, `note`, `expiresAt`, `expiredAt`, `createdAt`, `confirmedAt`, `cancelledAt`, `reprogrammedAt`, `previousStartAt`, `previousEndAt` | RF-2 (CA-2.9), RF-3, RF-5, RF-6 (CA-6.2), RF-7 (CA-7.2, CA-7.7), RF-10 (CA-10.3) |
| `SuggestedSlot` (`shared/error`) | `startAt`, `endAt` | RF-8 (CA-8.5, CA-8.6), RF-11 |

- `BookingResponse` contiene exactamente los datos de CA-7.2/CA-10.3 (más `id` para identificar la reserva); se omite `updatedAt` y `resourceId` para que el listado no exponga nada fuera de CA-7.2 (CA-7.7). Los campos nulos (`phone`, `note`, marcas no aplicables) se serializan como `null` o se omiten de forma uniforme; se documenta el contrato JSON en los tests de controlador.
- `BookingMapper` convierte entidad → DTO; `AvailabilityResponse` se construye desde `Slot` + flag `available`; no se expone ninguna entidad JPA (RNF-3).

### 5.4 Errores y sugerencia sin romper `ApiError`

`ApiError` se amplía con un campo opcional **al final** del `record`:

```java
public record ApiError(
        Instant timestamp,
        int status,
        ErrorCode code,
        String message,
        String path,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldViolation> errors,
        @JsonInclude(JsonInclude.Include.NON_NULL) SuggestedSlot suggestedSlot) { ... }
```

- Con `suggestedSlot == null` el JSON es idéntico al contrato de 001 (mismos campos, sin `suggestedSlot`); los errores existentes y los tests de 001 no cambian. Se conserva un constructor de 6 argumentos que delega con `suggestedSlot = null`.
- `ApiException` gana `List<FieldViolation> errors` (por defecto `List.of()`) y `SuggestedSlot suggestedSlot` (por defecto `null`), con constructores compatibles con las excepciones de 001.
- `GlobalExceptionHandler.handleApiException` pasa `exception.getErrors()` y `exception.getSuggestedSlot()` a `ApiError` (hoy descarta `errors` y no conoce sugerencia). `error(...)` acepta ambos opcionales; el resto de handlers sigue sin sugerencia. Se añade `MissingServletRequestParameterException` → 400 `INVALID_PARAMETER` con `FieldViolation`.
- Códigos nuevos en `ErrorCode` (además de los existentes, que no se renombran):

| Código | HTTP | Excepción | Campos/extra | Cubre |
|---|---|---|---|---|
| `BOOKING_NOT_FOUND` | 404 | `BookingNotFoundException` | — | RF-3, 5, 6, 11 (CA-11.3) |
| `INVALID_DATE_RANGE` | 400 | `InvalidDateRangeException` | `from`/`to` | RF-1 (CA-1.7, 1.8), RF-7 (CA-7.3), RF-11 (CA-11.2) |
| `INVALID_SLOT` | 400 | `InvalidSlotException` | `startAt` | RF-2 (CA-2.4, 2.5), RF-6 (CA-6.4, 6.5), RF-9 (CA-9.2, 9.3, 9.6), RF-11 |
| `EMAIL_MISMATCH` | 400 | `BookingEmailMismatchException` | `email` | RF-3 (CA-3.2), RF-5 (CA-5.2), RF-6 (CA-6.3), RF-11 |
| `RESOURCE_INACTIVE` | 409 | `ResourceInactiveException` | sin sugerencia | RF-1 (CA-1.10), RF-2 (CA-2.7), RF-3, RF-6, RF-9 (CA-9.5), RF-11 (CA-11.4) |
| `SLOT_NOT_AVAILABLE` | 409 | `SlotUnavailableException` | `suggestedSlot` opcional; **sin** ocupante | RF-2 (CA-2.6), RF-6 (CA-6.6), RF-8 (CA-8.4–8.6), RF-11 (CA-11.4, 11.5) |
| `PENDING_BOOKING_LIMIT_EXCEEDED` | 409 | `PendingBookingLimitExceededException` | sin sugerencia | RF-2 (CA-2.11), RF-8 (CA-8.9), RF-11 |
| `BOOKING_EXPIRED` | 409 | `BookingExpiredException` | — | RF-3 (CA-3.3, 3.5), RF-5 (CA-5.4, 5.7), RF-11 |
| `BOOKING_ALREADY_STARTED` | 409 | `BookingAlreadyStartedException` | — | RF-5 (CA-5.7), RF-6 (CA-6.10), RF-11 |
| `INVALID_BOOKING_STATE` | 409 | `InvalidBookingStateException` | — | RF-3 (CA-3.5), RF-5, RF-6 (CA-6.8), RF-10 (CA-10.2), RF-11 |

- `PessimisticLockingFailureException` sigue respondiendo 409 `RESOURCE_BUSY`; `DataIntegrityViolationException` no traducida sigue siendo 500 `INTERNAL_ERROR` con log (nunca se filtra el detalle SQL). Los conflictos de turno no incluyen nunca nombre, email ni id de la reserva ocupante (CA-11.5, RNF-3).
- La sugerencia se modela como `SuggestedSlot` tipado en la excepción y en `ApiError` (no como texto), de modo que el cliente la recibe estructurada: `"suggestedSlot": {"startAt": "...", "endAt": "..."}`. Solo se rellena en `SlotUnavailableException` originada por turno ocupado en `create`/`reschedule`; en recurso inactivo, límite por email, error de validación y fallback de constraint queda `null`/ausente.
- **Mensajes uniformes (español, sin datos del ocupante):** `RESOURCE_INACTIVE` → "El recurso no está disponible para reservas."; `SLOT_NOT_AVAILABLE` → "El turno solicitado ya no está disponible."; `PENDING_BOOKING_LIMIT_EXCEEDED` → "Ya existe un bloqueo temporal vigente para este email."; `BOOKING_EXPIRED` → "El bloqueo temporal ha expirado."; `BOOKING_ALREADY_STARTED` → "El turno ya ha comenzado."; `INVALID_BOOKING_STATE` → "La reserva no permite esta operación en su estado actual."; `EMAIL_MISMATCH` → "El email no coincide con el registrado en la reserva." (campo `email`); `INVALID_SLOT` → "El turno solicitado no es válido o no está disponible para reservar." (campo `startAt`); `INVALID_DATE_RANGE` → "El rango de fechas no es válido." (campos `from`/`to`); `BOOKING_NOT_FOUND` → "No se encontró la reserva con id '<id>'.".

## 6. Normalización y almacenamiento de email (punto 6)

- **Dos columnas:** `email` (texto original tras `strip()`, con mayúsculas y formato tal como lo escribió el cliente) se usa para mostrar/auditar en el listado del administrador (CA-7.2); `email_normalized` = `BookingEmailNormalizer.normalize(email)` = `email.strip().toLowerCase(Locale.ROOT)` (sin colapsar espacios internos) se usa para todas las comparaciones de identidad (CA-2.13), para la clave única de `PENDING` y para consultas por email. Se eligió guardar ambas para no perder el dato declarado sin depender de collations de BD.
- La comparación en confirm/cancel/reschedule normaliza el email recibido con la misma función y lo compara con `email_normalized`; nunca con `equals` sensible a mayúsculas. La validación `@Email` se aplica al texto recortado; un email ausente, vacío o con formato inválido produce 400 `VALIDATION_ERROR` (CA-2.3, CA-11.2).
- `email` y `email_normalized` son inmutables tras crear la reserva; confirmar, cancelar o reprogramar no los tocan (CA-6.2, CA-10.5). `pending_email_key` se deriva de `email_normalized` solo mientras `PENDING` y pasa a `#<id>` al salir de ese estado; así la restricción única `ux_bookings_pending_email_key` impone el límite de forma atómica entre recursos (RF-2 CA-2.11, RF-8 CA-8.9).
- No se usa la collation `CI` de SQL Server para la unicidad: H2 y SQL Server se comportan igual gracias a la columna normalizada (mismo criterio que `name_normalized` en 001). No se almacena ningún otro dato personal (RNF-10).

## 7. Resolución de tensiones con la spec 001

### 7.1 Frontera "turno ya iniciado": `>` estricto

- Spec 001 (CA-9.3/descripción de `existsBlockingFuture`) usaba `startAt >= now` para "reservas futuras"; la spec 002 (CA-2.5, CA-3.3, CA-5.7, CA-6.10 y casos límite) define que un turno cuyo inicio **coincide** con el momento actual ya inició y no puede confirmarse, cancelarse ni reprogramarse, y no debe figurar como disponible (CA-1.6).
- Se unifica el criterio: `BookingRepository.existsBlockingFuture` pasa a `b.startAt > :now` (estricto) y se actualiza su javadoc. `ResourceService.deactivate` usa el mismo `now = clock.instant()` para expirar y consultar, de modo que un `CONFIRMED` o `PENDING` vigente con `startAt == now` no bloquea la desactivación, coherente con que el turno ya no es reservable ni futuro.
- Impacto acotado a spec 001: se ajustan las expectativas de `BookingRepositoryTest`/`ResourceServiceTest` para el borde `startAt == now`; el resto del comportamiento de recursos (creación, listado, activación, desactivación con futuras) no cambia. No se altera `BlockingStatuses` ni `BookingStatus.blocksDeactivation()`.

### 7.2 Desactivación con bloqueos `PENDING` vencidos (CA-4.5, RNF-11)

Secuencia transaccional de `ResourceService.deactivate(id)`:

1. `now = clock.instant()`.
2. `resourceRepository.findByIdForUpdate(id)` (lock pesimista ya existente; inexistente → 404).
3. Si ya está inactivo → devuelve el recurso sin más cambios (idempotencia de 001).
4. `pendingBookingExpirationService.expireForResource(id, now)` **antes** de comprobar reservas futuras: marca `EXPIRED` todo `PENDING` del recurso con `expiresAt <= now` en transacción `REQUIRES_NEW` (se conserva el cambio aunque la desactivación luego lance 409).
5. `bookingRepository.existsBlockingFuture(id, [PENDING, CONFIRMED], now)` con `startAt > now`: solo cuentan bloqueos `PENDING` vigentes (no vencidos) y `CONFIRMED` futuros.
6. Si hay futuras → 409 `RESOURCE_HAS_FUTURE_BOOKINGS` sin desactivar; si no → `resource.deactivate(now)`.

- Así un recurso cuyo único bloqueo futuro era un `PENDING` vencido se desactiva y el bloqueo queda `EXPIRED` (CA-4.5, caso límite de la spec).
- El contrato de locks de 001 se mantiene: toda creación de reserva ya adquiere primero `findByIdForUpdate` del recurso, por lo que la desactivación y las operaciones de reserva sobre el mismo recurso se serializan (CA-8.2, RNF-1). La expiración hija no toma el lock del recurso, evitando ciclos (§3.1).
- `ResourceService` inyecta `PendingBookingExpirationService` por constructor; sus tests unitarios con Mockito se actualizan para simular la llamada a expiración previa y verificar el orden (expirar → consultar futuras → desactivar).

### 7.3 Otros puntos de contacto con 001

- `SlotGenerator` y `Slot` no se modifican: la disponibilidad, la validación de turnos, el margen, la zona horaria y los cambios de horario se derivan siempre de la configuración vigente del recurso (CA-9.1–CA-9.3, RF-1 CA-1.2, CA-1.9).
- La capacidad del recurso sigue siendo un dato informativo (001 RF-2) y no se usa para permitir más de un ocupante (CA-8.1, RNF-11).
- El esquema `bookings` amplía la tabla provisional de 001 (§2.4); `resources` y `resource_schedules` no cambian.
- `ResourceService.create` no requiere expiración; `activate` tampoco. `get`/`list` de recursos no consultan reservas.

## 8. Estrategia de pruebas (RNF-6, RNF-7)

Todas las pruebas de tiempo usan un `Clock` controlado (fijo o mutable de test, inyectado con `@Primary` / `@MockitoBean`), sin `Thread.sleep` ni esperas reales (RNF-7). En `@WebMvcTest` se importa `TimeConfig` (o se provee el `Clock`) porque `GlobalExceptionHandler` lo requiere. En pruebas de integración se limpia `bookings` y `resources` en `@BeforeEach` (el contexto `@SpringBootTest` reutiliza el H2 en memoria). Al comparar `Instant` persistidos en H2 se admite tolerancia de 1 µs por redondeo (aprendizaje 001). Las pruebas de concurrencia viven en clases `@SpringBootTest` **sin** `@Transactional` para que cada hilo tenga su propia transacción real.

### 8.1 Pruebas unitarias puras (sin Spring)

| Clase de test | Qué verifica | Cubre |
|---|---|---|
| `BookingEmailNormalizerTest` | `strip` + minúsculas, espacios internos intactos, null/vacío rechazado por validación | RF-2 (CA-2.13), RF-3/5/6 |
| `BookingDateRulesTest` | Rango `to == from` válido; `to == from + 30` válido; `to == from + 31` inválido; `to < from` inválido; día local en zona del recurso; ventana de 31 días con hoy como día 1 (hoy y hoy+30 aceptados, hoy+31 rechazado) | RF-1 (CA-1.2, CA-1.7, CA-1.8), RF-7 (CA-7.3), RF-9 (CA-9.6) |
| `BookingSlotMatcherTest` | `startAt` exacto de turno generado → aceptado con `endAt = startAt + duración`; 09:15 con grilla 09:00/09:30 → rechazo; margen entre turnos → rechazo; día cerrado → rechazo; hora local inexistente DST → rechazo; hora repetida DST → solo primera ocurrencia; turno en zona horaria del recurso convertido a UTC | RF-2 (CA-2.2, CA-2.4), RF-6 (CA-6.4, CA-6.5), RF-9 (CA-9.1–CA-9.3), RNF-2 |
| `SlotSuggestionResolverTest` | Sugerencia = primer turno libre posterior del mismo día local; nunca anterior; ignora turnos ya iniciados; ignorar ocupados; sin libres posteriores → `null`; solo libres anteriores → `null`; día DST con hora repetida | RF-8 (CA-8.5, CA-8.6) |
| `BookingTest` | Transiciones válidas/ inválidas; `confirm` conserva turno/cliente y libera `pending_email_key`; `cancel`/`expire` fijan claves `#id` y marcas; `reschedule` guarda solo el último turno anterior; `expireAt` nunca supera `startAt`; datos de cliente inmutables | RF-2, RF-3, RF-4, RF-5, RF-6 (CA-6.2), RF-10 |
| `BookingKeysTest` | `occupancyKey(resourceId, startAt)` estable en UTC y distinto por recurso/turno; `terminalKey` único por id | RF-8 (CA-8.1, CA-8.3), RF-10 (CA-10.4) |
| `BookingPropertiesTest` | Valor por defecto `PT5M`; `PT10M` válido; `PT0S` y negativo rechazados con excepción de arranque (vía `ApplicationContextRunner` o constructor compacto + binding) | RF-12 (CA-12.1–CA-12.3) |
| `CreateBookingRequestValidationTest` / `ConfirmBookingRequestValidationTest` u homólogos | Límites exactos: nombre 100/101, email 150/151, teléfono 30/31, nota 500/501; nombre solo espacios; email inválido; campos obligatorios nulos; opcionales vacíos → `null`; `strip` aplicado | RF-2 (CA-2.3), RF-3, RF-5, RF-6, RF-11 (CA-11.2) |
| `SlotGeneratorTest` (existente, ampliar si falta) | Casos DST de generación de turnos y margen usados por reservas | RF-9 (CA-9.1–CA-9.3), RNF-6 |

### 8.2 Pruebas de servicio con Mockito

`BookingServiceTest` (con `Clock.fixed`, repositorios y `PendingBookingExpirationService` mockeados) cubre RF-1 a RF-10 y RF-12: rutas felices de `availability`, `create`, `confirm`, `cancel`, `reschedule`, `listByResource`; llamada a expiración perezosa antes de evaluar cada operación; precedencia de conflictos de §3.6 (email antes que estado, recurso inactivo antes de validar turno, turno ocupado antes que límite por email); errores con campos (`EMAIL_MISMATCH`, `INVALID_SLOT`, `INVALID_DATE_RANGE`); idempotencia de `confirm`/`cancel`/`reschedule` al mismo turno; `create` con `expiresAt = min(now + duración, startAt)`; límite por email; sugerencia solo en conflicto por turno ocupado; `DataIntegrityViolationException` de `ux_bookings_pending_email_key` → 409 límite y de `ux_bookings_occupancy_key` → 409 turno; verificación de que `saveAndFlush` no se llama en rechazos y de que el email original/normalizado se pasa correctamente. `BookingSuggestionServiceTest` si se extrae como bean.

### 8.3 Pruebas de controlador (`@WebMvcTest`)

`BookingControllerTest` con `@MockitoBean BookingService` y `@Import(TimeConfig.class)` cubre RF-11 y contratos de §5: códigos 200/201/400/404/409 en los 6 endpoints; cabecera `Location` en creación; forma JSON exacta de `BookingResponse`/`AvailabilityResponse` (sin datos de ocupante en disponibilidad); errores `VALIDATION_ERROR` con `errors[].field`; `MALFORMED_REQUEST` para `Instant`/JSON inválido; `INVALID_PARAMETER` para query ausente o tipo inválido; errores de `ApiException` con `errors` y con `suggestedSlot`; error sin sugerencia **no** contiene la clave `suggestedSlot` (compatibilidad `ApiError` de 001); conflicto por turno ocupado no contiene nombre/email/id de otra reserva; recurso inactivo/sección de conflicto sin sugerencia. También se conserva/ejecuta la suite de `ResourceControllerTest` de 001 para verificar que su JSON de error no cambió.

### 8.4 Pruebas de persistencia (`@DataJpaTest` + H2)

`BookingRepositoryTest` ampliado cubre: dos reservas activas con mismo `(resourceId, startAt)` violan `ux_bookings_occupancy_key`; dos `PENDING` con mismo `email_normalized` (incluso en recursos distintos) violan `ux_bookings_pending_email_key`; dos terminales (`CANCELLED`/`EXPIRED`) pueden repetir turno y email porque sus claves son `#id`; `CHECK` de estado, `expires_at <= start_at`, `PENDING` requiere `expires_at`, claves terminales/pending coherentes con estado; consultas de solapamiento `[start, end)` en bordes exactos; consulta de listado por rango incluye todos los estados y ordena por `startAt` asc, `id` asc; `existsBlockingFuture` con `startAt > now` (estricto) y solo `PENDING`/`CONFIRMED`; selección de `PENDING` vencidos por recurso/email; `findByIdForUpdate`/proyección `resourceId`; índices usados. En H2 las violaciones se capturan como `DataIntegrityViolationException` y se verifica que el nombre de la constraint aparece en el mensaje para la traducción de §3.4.

### 8.5 Pruebas de integración (`@SpringBootTest` + `@AutoConfigureMockMvc`)

- `BookingLifecycleIntegrationTest` (reloj mutable de prueba, H2 real): disponibilidad con turnos libres/ocupados/pasados excluidos/día cerrado/rango inválido/recurso inactivo; creación válida y con datos inválidos; rechazo por turno fuera de grilla/margen/DST/ventana 31 días; bloqueo ocupa el turno y disponibilidad lo marca ocupado sin filtrar datos; confirmación antes del vencimiento → `CONFIRMED` y conserva turno/datos; confirmación en el instante exacto de expiración y después → 409 y queda `EXPIRED`; confirmación de turno ya iniciado → 409 y `EXPIRED`; expiración perezosa en disponibilidad, creación, confirmación, cancelación, reprogramación y listado (sin job periódico); cancelación de `PENDING`/`CONFIRMED` libera turno y conserva registro; cancelación idempotente; cancelar `EXPIRED`/turno ya iniciado → 409; reprogramación libre libera original y ocupa nuevo; reprogramación a destino ocupado → 409 y original intacto; reprogramación a pasado/fuera de ventana/otro recurso/estado no `CONFIRMED`/turno ya iniciado; reprogramar al mismo turno → 200 sin cambios; listado por rango con todos los estados (incluido `PENDING` vencido mostrado como `EXPIRED`) y recurso inactivo permitido; desactivación con `PENDING` vencido permitida y con `PENDING` vigente/`CONFIRMED` futura rechazada; expiración acotada al inicio del turno; configuración de expiración fijada al crear (se guarda `expiresAt`, no se recalcula; se cubre con contexto `PT...` distinto y/o avance del reloj); límite por email y liberación tras vencer/cancelar; errores uniformes con códigos y campos; casos DST de creación/disponibilidad con recurso en `America/New_York` (hora inexistente rechazada, hora repetida solo primera ocurrencia).
- `BookingExpirationConfigIntegrationTest`: contextos con `bookings.pending-expiration=PT1M` y defecto; crea bloqueo, avanza el reloj mutable y verifica expiración a 1 min vs 5 min; un `PENDING` existente conserva su `expiresAt` aunque el bean de propiedades se cambie en el test (no hay recarga en caliente). Un contexto con `PT0S`/`PT-1M` falla al arrancar (CA-12.3).
- `BookingDstIntegrationTest`: recurso con horario en `America/New_York`, fechas de cambio de horario; verifica disponibilidad y creación en UTC coherentes con `SlotGenerator` y reglas CA-9.2/CA-9.3.

### 8.6 Pruebas de concurrencia (hilos sincronizados)

`BookingConcurrencyTest` (`@SpringBootTest`, sin `@Transactional`, H2, `ExecutorService` + `CyclicBarrier` + `Future.get` con timeout acotado; repetir cada escenario ~10–20 iteraciones y comprobar invariantes en BD en transacción fresca):

1. **Mismo turno, N creaciones simultáneas** (distintos emails, `N≥8`): exactamente 1 `201`/éxito y `N-1` `409 SLOT_NOT_AVAILABLE`; en BD exactamente 1 reserva activa para el turno; ninguna 500 (CA-8.2, CA-8.3, CA-8.4).
2. **Mismo email, dos turnos distintos simultáneos** (mismo recurso y recursos distintos): exactamente 1 `PENDING` vigente en BD y el otro 409 `PENDING_BOOKING_LIMIT_EXCEEDED`; la restricción única es la garantía final (CA-2.11, CA-8.9).
3. **Creación vs confirmación vs reprogramación compitiendo por el mismo turno**: como máximo un ocupante vigente; perdedores 409 sin modificar reservas (CA-8.2, CA-8.8).
4. **Dos reprogramaciones simultáneas al mismo turno destino**: una gana y la otra recibe 409 conservando su turno original `CONFIRMED`; no hay dos `CONFIRMED` solapadas (CA-6.9, RNF-4).
5. **Transiciones concurrentes sobre la misma reserva** (confirmar vs cancelar, confirmar vs confirmar, cancelar vs cancelar): estado final siempre uno de los válidos (`CONFIRMED`/`CANCELLED`/`EXPIRED`), nunca estado intermedio, como máximo una transición efectiva o respuestas idempotentes coherentes (CA-8.8).
6. **Dos creaciones simultáneas en turnos distintos del mismo recurso**: ambas tienen éxito (la serialización por lock de recurso no debe impedir turnos distintos) (CA-8.7).
7. **Expiración en el borde vs nueva creación/confirmación** con reloj mutable fijado en `expiresAt`: el turno nunca queda con dos ocupantes; si se confirma en el borde recibe 409/`EXPIRED` o nueva creación gana según orden serializado, siempre un único ocupante (CA-4.1, CA-4.2, CA-8.2).
8. **Capacidad > 1** con dos creaciones simultáneas sobre el mismo turno: solo una ocupa (CA-8.1, caso límite).

Notas de fidelidad: H2 en modo SQL Server reproduce `FOR UPDATE` y restricciones únicas, y la suite corre siempre; la verificación definitiva de bloqueos en SQL Server queda documentada como en 001 (sin añadir Testcontainers ni dependencias). Las pruebas no deben depender de `sleep`: la sincronización es con barrera y los timeouts fallan el test si un hilo queda bloqueado.

### 8.7 Rendimiento (RNF-5)

`BookingPerformanceTest` (etiqueta `@Tag("performance")`, se ejecuta junto a la suite si es estable): siembra 1.000 reservas en un rango de 31 días, ejecuta tras calentamiento `availability` y `listByResource` y comprueba que las consultas usan los índices de §2.1 y responden por debajo de 500 ms en el entorno local; además se verifica que no hay N+1 (una consulta de reservas por rango, no una por día/turno). Si el umbral resulta sensible al ruido de CI se documenta la medición y se mantiene la prueba sin volverla bloqueante; los índices y consultas por rango son el diseño que sostiene el requisito.

## 9. Matriz de trazabilidad RF → componente/endpoint → estrategia de prueba

| RF (CA clave) | Componente / lógica | Endpoint | Estrategia de prueba |
|---|---|---|---|
| **RF-1** Disponibilidad (CA-1.1–1.11) | `BookingService.availability`, `BookingDateRules`, `SlotGenerator`, `PendingBookingExpirationService.expireForResource`, `AvailabilityResponse`/`SlotAvailabilityResponse` | `GET /resources/{id}/availability` | Unit: `BookingDateRulesTest`, `SlotGeneratorTest`, `BookingServiceTest`; MVC: `BookingControllerTest`; Integración: `BookingLifecycleIntegrationTest` (libre/ocupado/pasado/cerrado/rango inválido/inactivo/sin datos ocupante); Concurrencia: expiración en borde |
| **RF-2** Creación de bloqueo (CA-2.1–2.14) | `BookingService.create`, `CreateBookingRequest`, `BookingEmailNormalizer`, `Booking` (+ `occupies`/claves), `BookingKeys`, `BookingProperties`, `PendingBookingExpirationService.expireForEmail`, restricciones únicas | `POST /bookings` | Unit: validación DTO, `BookingEmailNormalizerTest`, `BookingTest`, `BookingServiceTest`; Persistencia: `BookingRepositoryTest`; MVC: `BookingControllerTest`; Integración: lifecycle (límites, ventana, grilla, margen, DST, cap de expiración, límite email); Concurrencia: escenarios 1, 2, 6, 8 |
| **RF-3** Confirmación (CA-3.1–3.6) | `BookingService.confirm`, `Booking.confirm`, `PendingBookingExpirationService`, `ConfirmBookingRequest`, `BookingEmailMismatchException`, `BookingExpiredException`, `InvalidBookingStateException` | `POST /bookings/{id}/confirm` | Unit: `BookingTest`, `BookingServiceTest`; MVC: `BookingControllerTest`; Integración: antes/en expiración/después/turno iniciado/idempotente/cancelado/email distinto/turno y datos conservados; Concurrencia: escenario 3, 5 |
| **RF-4** Expiración perezosa (CA-4.1–4.6) | `PendingBookingExpirationService` (`REQUIRES_NEW`, `expireForResource`, `expireForEmail`), `Booking.expire`, `PendingBookingExpirationService` invocado en las 6 operaciones + `ResourceService.deactivate` | Todos los endpoints; `POST /resources/{id}/deactivate` (001) | Unit: `BookingTest`, `BookingServiceTest` (orden expiración antes de evaluar); Integración: `BookingLifecycleIntegrationTest` (liberación sin job, historial conservado, expirado no confirmable, `CONFIRMED` no expira, desactivación con vencido); Persistencia: claves/estados; Concurrencia: escenario 7 |
| **RF-5** Cancelación (CA-5.1–5.7) | `BookingService.cancel`, `Booking.cancel`, `CancelBookingRequest`, excepciones de email/estado/inicio | `POST /bookings/{id}/cancel` | Unit: `BookingTest`, `BookingServiceTest`; MVC: `BookingControllerTest`; Integración: `PENDING`/`CONFIRMED`/idempotente/`EXPIRED`/recurso inactivo permitido/turno iniciado/cap; Concurrencia: escenario 5 |
| **RF-6** Reprogramación (CA-6.1–6.10) | `BookingService.reschedule`, `Booking.reschedule`, `RescheduleBookingRequest`, `BookingSlotMatcher`, `BookingRepository.findByIdForUpdate`, lock de recurso, restricción `occupancy_key` | `POST /bookings/{id}/reschedule` | Unit: `BookingSlotMatcherTest`, `BookingTest`, `BookingServiceTest`; Persistencia: `BookingRepositoryTest`; MVC: `BookingControllerTest`; Integración: libre/ocupado atómico/pasado/ventana/otro recurso/mismo turno/estado/turno iniciado; Concurrencia: escenarios 3, 4 |
| **RF-7** Listado por recurso (CA-7.1–7.7) | `BookingService.listByResource`, `BookingRepository` rango + orden, `PendingBookingExpirationService`, `BookingMapper`/`BookingResponse` | `GET /resources/{id}/bookings` | Unit: `BookingDateRulesTest`, `BookingServiceTest`; Persistencia: `BookingRepositoryTest` (rango, todos los estados, orden estable, borde de solapamiento); MVC: `BookingControllerTest` (campos exactos, sin datos extra); Integración: lifecycle (incluye vencido como `EXPIRED`, inactivo permitido, lista vacía); Rendimiento: `BookingPerformanceTest` |
| **RF-8** Exclusividad y colisiones (CA-8.1–8.9) | Lock pesimista de recurso (`findByIdForUpdate`), lock de reserva, `@Version`, claves únicas `ux_bookings_occupancy_key`/`ux_bookings_pending_email_key` en BD, `BookingKeys`, `SlotSuggestionResolver`, `SlotUnavailableException` | `POST /bookings`, `POST /bookings/{id}/reschedule` (y confirmar/cancelar bajo lock) | Persistencia: `BookingRepositoryTest` (violaciones únicas/check); Unit: `SlotSuggestionResolverTest`, `BookingServiceTest` (sugerencia solo turno ocupado, sin ocupante); Integración: disponibilidad/conflicto sin datos personales; Concurrencia: `BookingConcurrencyTest` escenarios 1–8 (hilos sincronizados); Rendimiento: lock/índices |
| **RF-9** Elegibilidad recurso/turno (CA-9.1–9.6) | `SlotGenerator` (001), `BookingSlotMatcher`, `BookingDateRules`, comprobaciones de recurso existente/activo/inactivo en cada operación, ventana 31 días | Availability, create, confirm, reschedule, list (y cancel) | Unit: `BookingSlotMatcherTest`, `BookingDateRulesTest`, `SlotGeneratorTest`, `BookingServiceTest`; Integración: `BookingLifecycleIntegrationTest` y `BookingDstIntegrationTest` (grilla/margen/cerrado/DST/ventana/recurso inexistente/inactivo) |
| **RF-10** Estados e historial (CA-10.1–10.5) | `BookingStatus`, `Booking` (marcas UTC, `expiresAt`, `expiredAt`, `confirmedAt`, `cancelledAt`, `reprogrammedAt`, `previousStartAt/EndAt`, nunca delete), transiciones en servicio | Todos los endpoints de reserva y listado | Unit: `BookingTest` (transiciones/marcas/inmutabilidad cliente); Persistencia: `BookingRepositoryTest` (conserva filas, claves terminales); MVC: `BookingControllerTest` (DTO con fechas); Integración: lifecycle (canceladas/vencidas listadas, sin borrado físico) |
| **RF-11** Errores uniformes (CA-11.1–11.5) | `ErrorCode` ampliado, `ApiError` con `suggestedSlot` opcional, `ApiException` con `errors`/sugerencia, excepciones de dominio, `GlobalExceptionHandler` (incluye query params ausentes) | Todos | MVC: `BookingControllerTest` (forma uniforme, códigos, campos, sugerencia presente/ausente, sin datos de ocupante); integración: errores reales de lifecycle/concurrencia; regresión: `ResourceControllerTest` de 001 |
| **RF-12** Configuración de expiración (CA-12.1–12.6) | `BookingProperties` (`@ConfigurationProperties`, default `PT5M`, validación `> 0`), `BookingConfig`, `application.yaml`, `BookingService` fijando `expiresAt` por reserva, `Clock` | Efecto en `POST /bookings` | Unit: `BookingPropertiesTest`, `BookingTest`, `BookingServiceTest`; Integración: `BookingExpirationConfigIntegrationTest` (default/1m/10m, valor ≤ 0 falla arranque, expiración fijada al crear, sin recarga en caliente); lifecycle: cap al inicio del turno |

### 9.1 Matriz resumida de RNF

| RNF | Implementación / verificación | Pruebas |
|---|---|---|
| RNF-1 Concurrencia estricta | Locks pesimistas recurso→reserva, `@Version`, claves únicas y `CHECK` en BD, transacciones `@Transactional`/`REQUIRES_NEW` | `BookingRepositoryTest`, `BookingConcurrencyTest` |
| RNF-2 UTC | `Instant`, `jdbc.time_zone=UTC`, `LocalDate` solo para rango en zona del recurso, `SlotGenerator` | `BookingSlotMatcherTest`, `BookingDstIntegrationTest`, lifecycle |
| RNF-3 Contrato de errores | `ApiError` uniforme, `GlobalExceptionHandler`, DTOs, sin entidades ni datos de ocupante | `BookingControllerTest`, `ResourceControllerTest` |
| RNF-4 Atomicidad | `@Transactional` en servicio; reprogramación con una sola transacción y rollback completo | Integración reprogramación atómica, concurrencia escenario 4 |
| RNF-5 Rendimiento | Índices §2.1, consultas por rango con una sola query de reservas, sin N+1; 500 ms con 1.000 reservas | `BookingPerformanceTest` |
| RNF-6 Pruebas obligatorias | Suite unit/integration/concurrency/DST listada en §8 | toda la suite; `./mvnw test` en verde |
| RNF-7 Tiempo verificable | `Clock` inyectado, reloj mutable/fijo de test, sin esperas reales | todas las pruebas de tiempo |
| RNF-8 Idioma | Código/identificadores en inglés, mensajes/documentación en español | revisión + `BookingControllerTest` de mensajes |
| RNF-9 Sin dependencias externas | Sin nuevos artefactos Maven/npm, sin servicios externos | `pom.xml` sin cambios |
| RNF-10 Datos personales mínimos | Solo nombre/email/teléfono/nota; disponibilidad y conflictos nunca exponen datos de ocupante | `BookingControllerTest`, integración, revisión de DTOs |
| RNF-11 Coherencia 001 | `startAt > now`, expiración previa en desactivación, `SlotGenerator`/recursos sin cambios de comportamiento | `ResourceServiceTest`, `BookingRepositoryTest`, `ResourceDeactivationConcurrencyTest` ampliado, `BookingLifecycleIntegrationTest` |

## 10. Orden de implementación y verificación

1. **Configuración y dominio puro:** `BookingProperties`/`BookingConfig`, `application.yaml`, `ErrorCode`, `SuggestedSlot`, `ApiError`/`ApiException` compatibles, `BookingKeys`, `BookingDateRules`, `BookingEmailNormalizer`, `BookingSlotMatcher`, `SlotSuggestionResolver`, excepciones; con sus tests unitarios (incluidos límites DTO y propiedades).
2. **Entidad y persistencia:** ampliar `Booking`/`BookingStatus`, `BookingRepository` (proyección `resourceId`, `findByIdForUpdate`, consultas de solapamiento/rango/email, `existsBlockingFuture` con `>`), `BookingRepositoryTest` y `sqlserver-migration.sql` (documento de migración a revisar por cambio de esquema).
3. **Servicios:** `PendingBookingExpirationService` (`REQUIRES_NEW`), `BookingService` (6 casos de uso) y, si se extrae, `BookingSuggestionService`; `BookingServiceTest`; ajustar `ResourceService` (inyección de expiración + `>` en desactivación) y `ResourceServiceTest`.
4. **Capa HTTP:** DTOs, `BookingMapper`, `BookingController`, ampliación de `GlobalExceptionHandler`; `BookingControllerTest` y regresión de `ResourceControllerTest`.
5. **Integración, DST y concurrencia:** `BookingLifecycleIntegrationTest`, `BookingExpirationConfigIntegrationTest`, `BookingDstIntegrationTest`, `BookingConcurrencyTest`, ampliar `ResourceDeactivationConcurrencyTest` con `PENDING` vencido y borde `startAt == now`, `BookingPerformanceTest`.
6. **Cierre:** `cd server && ./mvnw test` en verde; actualizar `MEMORY.md` (estado, decisiones de claves únicas/expiración perezosa/configuración, aprendizajes de H2/REQUIRES_NEW); commits por tarea con Conventional Commits en inglés y `git add` solo de archivos de cada tarea, sin `git push`.

### 10.1 Riesgos y mitigaciones

- **Compatibilidad de migración SQL Server:** `ddl-auto: update` no añade con fiabilidad columnas NOT NULL/constraints a una tabla existente; se mitiga con `sqlserver-migration.sql` revisado antes de desplegar y verificación de tipos `DATETIMEOFFSET(6)` en el primer arranque.
- **Deadlock/bloqueo entre transacciones:** orden fijo recurso → reserva y expiración hija sin lock de recurso; timeout de lock existente (5 s) se traduce a 409 `RESOURCE_BUSY`; tests de concurrencia con timeout acotado.
- **Caché de primer nivel tras expiración hija:** se evita cargando primero solo la proyección `resourceId` y bloqueando la reserva después de expirar (§3.1); el test de confirmación de vencido verifica estado `EXPIRED` persistido.
- **Fallback de constraint sin sugerencia:** si una colisión llegara a la clave única `occupancy_key` (defensa última), la transacción está abortada y no se calcula sugerencia; se responde 409 `SLOT_NOT_AVAILABLE` sin datos de ocupante. Con los locks de recurso este camino no ocurre en operación normal; la prueba de concurrencia verifica que el camino normal devuelve sugerencia cuando aplica.
- **Dependencia del reloj en tests:** todo `now` pasa por `Clock`; ningún test usa `Thread.sleep`; los relojes mutables se reinician en `@BeforeEach`.
- **Alcance:** sin autenticación/roles/verificación de email ni frontend; cambios de esquema sujetos a aprobación explícita del usuario antes de codificar (AGENTS).

