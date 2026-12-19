# Plan técnico 001 — Administración de recursos reservables

> Implementa `specs/001-resources-management/spec.md`. Solo backend (`server/`). Sin cambios en `client/`.
> Todo lo que sigue respeta `docs/constitution.md` (UTC, 409 en colisión, contratos REST con `record` + `@Valid`, errores uniformes, tests obligatorios, mínimo alcance).

## 0. Alcance y paquetes base

- Se implementan **RF-1 a RF-12** y **RNF-1 a RNF-10**.
- **Decisión D-1 (previa):** renombrar el paquete base `com.reservations.reservations` → `com.reservations.api`. Es un único archivo (`ReservationsApiApplication.java` + su test); evita para siempre imports del tipo `com.reservations.reservations.resource`. Alternativa descartada: conservar el paquete actual (costo cero hoy, deuda permanente).
- Estructura por dominio dentro de `server/src/main/java/com/reservations/api/`: `resource/`, `booking/`, `shared/`.
- `booking/` entra **solo** con el mínimo que exige RF-9 (entidad de lectura y repositorio de reservas futuras). El ciclo de vida completo de reservas pertenece a la spec 002.

## 1. Arquitectura y archivos

### 1.1 Archivos modificados

| Archivo | Cambio | Cubre |
|---|---|---|
| `server/pom.xml` | Añadir `com.h2database:h2` (`test`). Nada más. | RNF-7 |
| `server/src/main/resources/application.yaml` | Datasource SQL Server por variables de entorno, `ddl-auto: update`, `hibernate.jdbc.time_zone: UTC` | RNF-2, RNF-4 |
| `server/src/test/resources/application.yaml` (nuevo) | Datasource H2 en memoria (`MODE=MSSQLServer`, `LOCK_TIMEOUT=10000`), `ddl-auto: create-drop`, `jdbc.time_zone: UTC` | RNF-7 |
| `ReservationsApiApplication.java` | Solo cambio de paquete (D-1) | — |
| `server/src/test/java/.../ReservationsApiApplicationTests.java` | Mover al paquete nuevo; pasa a levantar con H2 | RNF-7 |

Configuración sin secretos (constitución §6): `url: ${DB_URL:jdbc:sqlserver://localhost:1433;databaseName=reservations;encrypt=true;trustServerCertificate=true}`, `username: ${DB_USERNAME}`, `password: ${DB_PASSWORD}`. Sin valores por defecto para credenciales.

### 1.2 Archivos nuevos — dominio `resource/`

| Archivo | Responsabilidad | Cubre |
|---|---|---|
| `resource/domain/Resource.java` | Agregado JPA: datos generales, `active`, marcas UTC (`createdAt`, `updatedAt`, `deactivatedAt`, `activatedAt`), `@Version`, `@ElementCollection` de horarios. Métodos `deactivate(Instant)`, `activate(Instant)` que solo cambian estado y marcas (idempotentes a nivel de estado) | RF-1, RF-3, RF-9, RF-10, RF-12 |
| `resource/domain/ResourceType.java` | Enum `COURT`, `CONSULTING_ROOM`, `BARBER`, `WORKSHOP`, `OTHER` (D-2) | RF-2 (CA-2.4) |
| `resource/domain/ScheduleWindow.java` | `@Embeddable` inmutable de una franja: `DayOfWeek`, `LocalTime openingTime`, `LocalTime closingTime` (horario local del recurso) | RF-3 |
| `resource/domain/Slot.java` | `record Slot(Instant startAt, Instant endAt)` | RF-6 |
| `resource/domain/SlotGenerator.java` | Lógica pura (sin Spring, sin JPA) de generación de turnos y de verificación "cabe al menos un turno" (§4) | RF-4, RF-5, RF-6 |
| `resource/domain/DuplicateResourceNameException.java` | `ApiException` 409 `DUPLICATE_RESOURCE_NAME` | RF-2, RF-11 |
| `resource/domain/InvalidScheduleException.java` | `ApiException` 400 `INVALID_SCHEDULE` | RF-3, RF-5, RF-11 |
| `resource/domain/ResourceHasFutureBookingsException.java` | `ApiException` 409 `RESOURCE_HAS_FUTURE_BOOKINGS` | RF-9, RF-11 |
| `resource/domain/ResourceNotFoundException.java` | `ApiException` 404 `RESOURCE_NOT_FOUND` | RF-8, RF-11 |
| `resource/repository/ResourceRepository.java` | `findByNameNormalized`, `findAllByActiveTrueOrderByNameNormalizedAsc`, `findAllByOrderByNameNormalizedAsc`, `findByIdForUpdate` con `@Lock(PESSIMISTIC_WRITE)` | RF-2, RF-7, RF-9, RNF-5 |
| `resource/service/ResourceNameNormalizer.java` | Normalización del nombre: `strip()` + NFC + `toLowerCase(Locale.ROOT)` + colapso de espacios internos | RF-2 (CA-2.6) |
| `resource/service/ResourceService.java` | Casos de uso `@Transactional`: crear, listar, consultar, desactivar, reactivar. Inyección por constructor | RF-1…RF-10 |

### 1.3 Archivos nuevos — capa HTTP `resource/api/`

| Archivo | Responsabilidad | Cubre |
|---|---|---|
| `resource/api/ResourceController.java` | 5 endpoints REST (§3), delega en `ResourceService`, no contiene lógica de negocio | RF-1, RF-7, RF-8, RF-9, RF-10 |
| `resource/api/dto/CreateResourceRequest.java` | `record` de entrada con `@Valid`; normaliza espacios en constructor compacto | RF-1, RF-2 |
| `resource/api/dto/ScheduleWindowRequest.java` | `record` de una franja: `DayOfWeek`, `LocalTime`, `LocalTime` | RF-3 |
| `resource/api/dto/ResourceResponse.java` | `record` de detalle (incluye `active`, `schedules`, marcas de tiempo) | RF-8, RF-12 |
| `resource/api/dto/ScheduleWindowResponse.java` | `record` de franja de salida | RF-8 |
| `resource/api/dto/ResourceSummaryResponse.java` | `record` de listado: `id`, `name`, `type`, `capacity`, `active` | RF-7 |
| `resource/api/dto/ResourceMapper.java` | Conversión entidad ↔ DTO; nunca se serializa la entidad | RF-11 |
| `resource/api/validation/ValidTimeZone.java` + `TimeZoneValidator.java` | `@Constraint` que valida con `ZoneId.of` sin autenticar el ID | RF-4 (CA-4.1, CA-4.2) |
| `resource/api/validation/ClosingAfterOpening.java` + validador | Restricción a nivel de clase sobre `ScheduleWindowRequest`: `closingTime > openingTime` | RF-3 (CA-3.2) |
| `resource/api/validation/UniqueDays.java` + validador | Restricción a nivel de clase sobre `CreateResourceRequest`: sin `dayOfWeek` repetido | RF-3 (CA-3.5) |

### 1.4 Archivos nuevos — dominio `booking/` (mínimo para RF-9)

| Archivo | Responsabilidad | Cubre |
|---|---|---|
| `booking/domain/BookingStatus.java` | Enum `PENDING`, `CONFIRMED`, `CANCELLED`, `EXPIRED` con método `blocksDeactivation()` = `PENDING` o `CONFIRMED` | RF-9 |
| `booking/domain/Booking.java` | Entidad mínima: `id`, `resource` (`@ManyToOne`), `startAt`, `endAt`, `status`. Se ampliará en la spec 002 | RF-9 |
| `booking/repository/BookingRepository.java` | `@Query` `existsBlockingFuture(resourceId, statuses, now)`: `startAt >= :now` y `status in (PENDING, CONFIRMED)` | RF-9 (CA-9.2, CA-9.3, CA-9.4) |

### 1.5 Archivos nuevos — `shared/`

| Archivo | Responsabilidad | Cubre |
|---|---|---|
| `shared/error/ErrorCode.java` | Enum de códigos: `VALIDATION_ERROR`, `MALFORMED_REQUEST`, `INVALID_PARAMETER`, `INVALID_SCHEDULE`, `RESOURCE_NOT_FOUND`, `DUPLICATE_RESOURCE_NAME`, `RESOURCE_HAS_FUTURE_BOOKINGS`, `RESOURCE_BUSY`, `INTERNAL_ERROR` | RF-11 |
| `shared/error/ApiError.java` | `record` del JSON uniforme de error (§3.3) | RF-11, RNF-3 |
| `shared/error/FieldViolation.java` | `record(field, message)` | RF-11 (CA-11.2) |
| `shared/error/ApiException.java` | Excepción base abstracta con `ErrorCode` + `HttpStatus`; evita que `shared` importe excepciones de `resource` | RF-11 |
| `shared/error/GlobalExceptionHandler.java` | `@RestControllerAdvice` con el mapeo de §3.4 | RF-11 |
| `shared/config/TimeConfig.java` | Bean `Clock.systemUTC()` para inyectar "ahora" en `ResourceService` y testear bordes (`startAt == now`) | RF-9 (CA-9.3), RNF-2 |

## 2. Modelo de datos y restricciones (SQL Server)

Tipos temporales: `Instant` en la entidad → Hibernate 7 lo mapea a `TIMESTAMP_UTC` (en SQL Server `DATETIMEOFFSET(6)`) y con `hibernate.jdbc.time_zone=UTC` el valor viaja siempre en UTC. `LocalTime` se usa **solo** para horas de reloj del horario semanal (no son instantes; es la trampa conocida de AGENTS: `LocalDateTime` prohibido para citas, `LocalTime` es correcto para una regla semanal). Verificar en el primer arranque contra SQL Server el tipo exacto generado; si el dialecto emite `DATETIME2`, fijar `columnDefinition = "datetimeoffset(6)"`.

### 2.1 Tabla `resources`

| Columna | Tipo | Restricción | Origen |
|---|---|---|---|
| `id` | `UNIQUEIDENTIFIER` | PK, generado en app (`UUID.randomUUID`) | RF-1 |
| `name` | `NVARCHAR(100)` | NOT NULL | RF-2 |
| `name_normalized` | `NVARCHAR(100)` | NOT NULL, **UNIQUE** `ux_resources_name_normalized` | RF-2 (CA-2.6), RNF-5 |
| `type` | `NVARCHAR(20)` | NOT NULL, CHECK en (`COURT`,`CONSULTING_ROOM`,`BARBER`,`WORKSHOP`,`OTHER`) | RF-2 (CA-2.4) |
| `capacity` | `INT` | NOT NULL, CHECK `>= 1` | RF-2 (CA-2.3) |
| `location` | `NVARCHAR(150)` | NULL | RF-2 (CA-2.5) |
| `description` | `NVARCHAR(500)` | NULL | RF-2 (CA-2.5) |
| `timezone` | `VARCHAR(64)` | NOT NULL | RF-4 |
| `slot_duration_minutes` | `INT` | NOT NULL, CHECK `> 0` | RF-5 |
| `buffer_minutes` | `INT` | NOT NULL, CHECK `>= 0` | RF-5 |
| `active` | `BIT` | NOT NULL | RF-9, RF-10 |
| `created_at` | `DATETIMEOFFSET(6)` | NOT NULL | RF-12 |
| `updated_at` | `DATETIMEOFFSET(6)` | NOT NULL | RF-12 |
| `deactivated_at` | `DATETIMEOFFSET(6)` | NULL | RF-12 |
| `activated_at` | `DATETIMEOFFSET(6)` | NULL | RF-12 |
| `version` | `BIGINT` | NOT NULL, `@Version` | guarda secundaria |

Índice `ix_resources_active_name (active, name_normalized)` para el listado ordenado (RF-7, RNF-6).

**Unicidad case-insensitive:** no se depende de la collation de SQL Server (sería implícita, varía entre instalaciones y no existe en H2). Se persiste `name_normalized` calculado por `ResourceNameNormalizer` y la restricción única es sobre esa columna; así el comportamiento es idéntico en SQL Server y en H2 y la garantía es de base de datos (RNF-5). `name` conserva el texto original para mostrar.

### 2.2 Tabla `resource_schedules` (`@ElementCollection`)

| Columna | Tipo | Restricción |
|---|---|---|
| `resource_id` | `UNIQUEIDENTIFIER` | NOT NULL, FK → `resources(id)` |
| `day_of_week` | `NVARCHAR(9)` | NOT NULL, CHECK en los 7 días |
| `opening_time` | `TIME(0)` | NOT NULL |
| `closing_time` | `TIME(0)` | NOT NULL, CHECK `closing_time > opening_time` |

Restricción única `ux_resource_schedules_resource_day (resource_id, day_of_week)` declarada en `@CollectionTable(uniqueConstraints = ...)` → impone CA-3.5 (una franja por día) también en BD. Solo existen filas para días **abiertos**: día ausente = cerrado (D-5). `CHECK (closing_time > opening_time)` impone CA-3.2 a nivel de datos.

### 2.3 Tabla `bookings` (provisional, spec 002 la amplía)

| Columna | Tipo | Restricción |
|---|---|---|
| `id` | `UNIQUEIDENTIFIER` | PK |
| `resource_id` | `UNIQUEIDENTIFIER` | NOT NULL, FK → `resources(id)` (impide borrar recursos referenciados) |
| `start_at` | `DATETIMEOFFSET(6)` | NOT NULL |
| `end_at` | `DATETIMEOFFSET(6)` | NOT NULL, CHECK `end_at > start_at` |
| `status` | `NVARCHAR(20)` | NOT NULL, CHECK en (`PENDING`,`CONFIRMED`,`CANCELLED`,`EXPIRED`) |

Índice `ix_bookings_resource_status_start (resource_id, status, start_at)` → soporta la consulta de RF-9 (CA-9.2/9.3). Esta tabla **no** lleva todavía la restricción anti-solapamiento: pertenece a la especificación de reservas.

Generación del esquema: `ddl-auto: update` en SQL Server (entidades como única fuente de verdad) y `create-drop` en H2 de tests. Flyway queda como endurecimiento posterior (ver D-11).

## 3. Contrato REST

Base: `/api/v1/resources`. Todos los DTO son `record`; ningún endpoint devuelve entidades.

### 3.1 Endpoints

| Método y ruta | Descripción | Éxito | Errores | RF |
|---|---|---|---|---|
| `POST /api/v1/resources` | Alta de recurso | `201 Created` + `Location: /api/v1/resources/{id}` + `ResourceResponse` | `400`, `409` | RF-1, RF-2, RF-3, RF-4, RF-5, RF-12 |
| `GET /api/v1/resources?includeInactive=false` | Listado; por defecto solo activos, ordenado por `name_normalized` y luego `id` | `200` + `ResourceSummaryResponse[]` | `400` (tipo inválido del query param) | RF-7 |
| `GET /api/v1/resources/{id}` | Detalle (activo o inactivo) | `200` + `ResourceResponse` | `400` (UUID mal formado), `404` | RF-8, RF-12 |
| `POST /api/v1/resources/{id}/deactivate` | Desactiva (idempotente) | `200` + `ResourceResponse` | `400`, `404`, `409` (`RESOURCE_HAS_FUTURE_BOOKINGS`), `409` (`RESOURCE_BUSY`) | RF-9, RF-12 |
| `POST /api/v1/resources/{id}/activate` | Reactiva (idempotente) | `200` + `ResourceResponse` | `400`, `404` | RF-10, RF-12 |

Orden estable (CA-7.3): `order by r.nameNormalized asc, r.id asc`. Lista vacía = `200 []` (CA-7.4). Sin paginación (fuera de alcance).

### 3.2 DTOs y validaciones `@Valid`

`CreateResourceRequest`:

```json
{
  "name": "Cancha 1",
  "type": "COURT",
  "capacity": 10,
  "location": "Sede Norte",
  "description": "Cancha de fútbol 5",
  "timezone": "America/Argentina/Buenos_Aires",
  "slotDurationMinutes": 60,
  "bufferMinutes": 10,
  "schedule": [
    { "dayOfWeek": "MONDAY", "openingTime": "09:00", "closingTime": "18:00" },
    { "dayOfWeek": "TUESDAY", "openingTime": "09:00", "closingTime": "18:00" }
  ]
}
```

| Campo | Validación | CA |
|---|---|---|
| `name` | `@NotBlank @Size(max = 100)`; el constructor compacto aplica `strip()` | CA-2.1, CA-2.2 |
| `type` | `@NotNull` enum `ResourceType`; valor desconocido → `400 MALFORMED_REQUEST` | CA-2.4 |
| `capacity` | `@NotNull @Min(1)` | CA-2.3 |
| `location` | `@Size(max = 150)`, opcional | CA-2.5, CA-1.4 |
| `description` | `@Size(max = 500)`, opcional | CA-2.5, CA-1.4 |
| `timezone` | `@NotBlank @ValidTimeZone` | CA-4.1, CA-4.2 |
| `slotDurationMinutes` | `@NotNull @Min(1)` | CA-5.1 |
| `bufferMinutes` | `@NotNull @Min(0)` | CA-5.2 |
| `schedule` | `@NotEmpty @Valid @UniqueDays`; máx. 7 elementos implícito por la unicidad de día | CA-3.3, CA-3.5 |
| `schedule[].dayOfWeek` | `@NotNull` | CA-3.1 |
| `schedule[].openingTime` / `closingTime` | `@NotNull`, formato ISO `HH:mm` vía `@JsonFormat(pattern = "HH:mm")`; `@ClosingAfterOpening` a nivel de elemento | CA-3.2 |

Validaciones de negocio en `ResourceService.create` (dependen del conjunto, no de un campo):
- `slotDurationMinutes + bufferMinutes` debe caber al menos una vez en **cada** día abierto (CA-5.4); si no → `InvalidScheduleException` (`400 INVALID_SCHEDULE`). Reutiliza un método puro de `SlotGenerator`.
- Nombre duplicado → `409 DUPLICATE_RESOURCE_NAME` (CA-2.6): primero `existsByNameNormalized`, y la garantía real es la restricción única capturando `DataIntegrityViolationException` en `saveAndFlush` y traduciéndola a `DuplicateResourceNameException` (RNF-5).

`ResourceResponse`:

```json
{
  "id": "0b0c5c1e-8f0a-4d6e-9a77-1b2c3d4e5f60",
  "name": "Cancha 1",
  "type": "COURT",
  "capacity": 10,
  "location": "Sede Norte",
  "description": "Cancha de fútbol 5",
  "timezone": "America/Argentina/Buenos_Aires",
  "slotDurationMinutes": 60,
  "bufferMinutes": 10,
  "active": true,
  "schedule": [
    { "dayOfWeek": "MONDAY", "openingTime": "09:00", "closingTime": "18:00" }
  ],
  "createdAt": "2026-12-18T15:00:00Z",
  "updatedAt": "2026-12-18T15:00:00Z",
  "deactivatedAt": null,
  "activatedAt": null
}
```

`ResourceSummaryResponse`: `id`, `name`, `type`, `capacity`, `active`.

### 3.3 Formato uniforme de error

```json
{
  "timestamp": "2026-12-18T15:00:00Z",
  "status": 409,
  "code": "DUPLICATE_RESOURCE_NAME",
  "message": "Ya existe un recurso con el nombre 'Cancha 1'.",
  "path": "/api/v1/resources",
  "errors": [{ "field": "name", "message": "Ya existe un recurso con este nombre." }]
}
```

`errors` se omite cuando está vacío (`@JsonInclude(NON_EMPTY)`). `timestamp` es `Instant` UTC en ISO-8601. El path sale de la petición en el advice.

### 3.4 Mapeo en `GlobalExceptionHandler` (`@RestControllerAdvice`)

| Excepción | HTTP | `code` | Notas |
|---|---|---|---|
| `MethodArgumentNotValidException` | 400 | `VALIDATION_ERROR` | lista `errors` por campo |
| `HandlerMethodValidationException` | 400 | `VALIDATION_ERROR` | validación de parámetros de método |
| `HttpMessageNotReadableException` | 400 | `MALFORMED_REQUEST` | JSON inválido, enum desconocido, hora mal formada; si Jackson expone `path`, se agrega a `errors` |
| `MethodArgumentTypeMismatchException` | 400 | `INVALID_PARAMETER` | UUID de path inválido, `includeInactive` no booleano |
| `ApiException` (subclases de `resource/domain`) | el de la excepción | el de la excepción | `404 RESOURCE_NOT_FOUND`, `409 DUPLICATE_RESOURCE_NAME`, `409 RESOURCE_HAS_FUTURE_BOOKINGS`, `400 INVALID_SCHEDULE` |
| `PessimisticLockingFailureException` / `CannotAcquireLockException` | 409 | `RESOURCE_BUSY` | timeout de bloqueo al desactivar (RNF-1) |
| `Exception` | 500 | `INTERNAL_ERROR` | log con stacktrace; mensaje genérico, sin detalles internos (RNF-3) |

## 4. Generación de turnos (lógica pura)

Todo el cálculo se hace en **hora local del recurso**; solo el resultado se convierte a `Instant` UTC (CA-4.3). No se almacena ningún turno (CA-6.4): `SlotGenerator` es un componente sin estado que la spec 002 invocará con la configuración vigente del recurso (y que `ResourceService` usa para CA-5.4).

```
// Precondición: resource configurado (timezone válido, duración > 0, margen >= 0)
List<Slot> generate(active, List<ScheduleWindow> windows, ZoneId zone,
                    Duration slotDuration, Duration buffer, LocalDate localDate):
    if not active: return []                                  // CA-6.3
    window = windows where dayOfWeek == localDate.dayOfWeek
    if window is null: return []                              // CA-3.1 (día cerrado)

    localOpen  = LocalDateTime.of(localDate, window.openingTime)
    localClose = LocalDateTime.of(localDate, window.closingTime)
    slots = []
    cursor = localOpen
    while cursor + slotDuration <= localClose:                // comparación en hora local
        start = resolveLocal(cursor, zone)
        if start != null:
            slots.add(Slot(start, start + slotDuration))      // el margen no es parte del turno
        cursor = cursor + slotDuration + buffer               // avanza siempre, haya o no hueco
    return slots                                              // tramo restante < duración se descarta (CA-6.2)

Instant resolveLocal(LocalDateTime local, ZoneId zone):       // regla DST (CA-4.4, CA-4.5)
    offsets = zone.getRules().getValidOffsets(local)
    if offsets.isEmpty(): return null                         // hora inexistente → se omite el turno
    if offsets.size() == 1: return local.toInstant(offsets[0])
    return min over o in offsets of local.toInstant(o)        // hora repetida → primera ocurrencia
```

Puntos clave:
- La ventana se compara en `LocalDateTime` (apertura/cierre tal como los definió el negocio); convertir apertura y cierre a `Instant` antes de iterar rompería los días con cambio de horario de verano.
- Con `buffer = 0` y `duration` divisor exacto de la ventana, el último turno termina justo en el cierre y se incluye.
- El margen separa turnos pero no genera un turno ni es reservable (CA-5.3): un recurso de 09:00–10:00 con duración 40 y margen 10 produce un único turno 09:00–09:40 (caso límite de la spec).
- En un hueco DST (p. ej. 2026-03-08 en `America/New_York`, 02:00 → 03:00), un turno que empiece a las 02:30 se omite, pero el cursor sigue avanzando con la misma cadencia.
- En un solapamiento DST (p. ej. 2026-11-01 en `America/New_York`, 01:00–02:00 se repite), se toma la primera ocurrencia (el menor de los dos instantes).
- `ResourceService.create` reutiliza la lógica con `fitsAtLeastOneSlot(window, duration, buffer)` = `duration + buffer <= close - open` (o, si se prefiere, `generate(...)` no vacío para los 7 días); si algún día abierto falla → `400 INVALID_SCHEDULE` (CA-5.4).

No se expone endpoint de turnos: la spec no lo pide y la exposición pública de disponibilidad corresponde a la spec de reservas (decisión D-13).

## 5. Concurrencia de la desactivación / reactivación

### 5.1 Algoritmo de `deactivate(id)`

```
@Transactional
Resource deactivate(UUID id):
    now = clock.instant()
    resource = resourceRepository.findByIdForUpdate(id)       // bloqueo pesimista de fila
               or throw ResourceNotFoundException(id)         // 404
    if not resource.active:
        return resource                                       // CA-9.5: idempotente, sin writes
    if bookingRepository.existsBlockingFuture(id, [PENDING, CONFIRMED], now):
        throw ResourceHasFutureBookingsException(id)          // CA-9.2: 409
    resource.deactivate(now)                                  // active=false, deactivatedAt=now, updatedAt=now
    return resource                                           // dirty checking; no save explícito
```

`existsBlockingFuture` usa `b.resource.id = :id and b.status in :statuses and b.startAt >= :now`, con `statuses = [PENDING, CONFIRMED]` y `now` con precisión de microsegundos (CA-9.3: `>=` incluye una reserva que empieza justo ahora; CA-9.4: `CANCELLED`/`EXPIRED` excluidas).

### 5.2 Por qué así

- `findByIdForUpdate` (`@Lock(PESSIMISTIC_WRITE)`): en SQL Server Hibernate emite `SELECT ... WITH (UPDLOCK, ROWLOCK)`; en H2 `SELECT ... FOR UPDATE`. La fila del recurso queda bloqueada desde la lectura hasta el commit, así que la comprobación y el cambio de estado son atómicos.
- **Contrato entre specs (RF-9, RNF-1):** toda creación de reserva deberá adquirir el mismo bloqueo de fila del recurso (`SELECT ... FOR UPDATE`/`FOR UPDATE`) **antes** de insertar. Sin ese bloqueo, una reserva podría insertarse justo después de `existsBlockingFuture` y antes del commit. Con él, la desactivación y la creación de reserva se serializan: o la reserva ve el recurso inactivo y se rechaza, o la desactivación ve la reserva futura y responde 409. Este contrato se documenta en `BookingRepository`/`ResourceService` y se prueba en §7.
- Doble desactivación simultánea: el segundo hilo espera el bloqueo, al entrar ve `active = false` y devuelve `200` con el estado inactivo sin escribir (CA-9.5, RNF-1).
- `activate(id)` usa el mismo `findByIdForUpdate` por simetría; si ya está activo devuelve `200` sin escribir (CA-10.2).
- Timeout: `@QueryHints` con `jakarta.persistence.lock.timeout` (p. ej. 5 s) para no bloquear indefinidamente en SQL Server; si expira → `409 RESOURCE_BUSY`.
- `@Version` en `Resource` es una guarda secundaria contra escrituras perdidas (no sirve como mecanismo principal aquí: una inserción en `bookings` no incrementa la versión del recurso).

### 5.3 Alternativas descartadas

- **Bloqueo optimista solo con `@Version`:** no detecta la reserva que se crea entre el chequeo y el commit, porque la reserva no modifica el recurso.
- **Aislamiento `SERIALIZABLE`:** implica más bloqueos y riesgo de deadlocks para el mismo resultado.
- **Trigger o restricción en BD:** más difícil de testear y de razonar; acopla la regla de negocio al motor.
- **Cancelar reservas futuras al desactivar:** decidido en la spec que no; se rechaza con 409.

### 5.4 Alta concurrente con el mismo nombre (RNF-5)

`ResourceService.create` hace la pre-consulta de nombre (error amigable) y `saveAndFlush`; si dos altas compiten, la restricción única `ux_resources_name_normalized` hace fallar una, que se traduce a `409 DUPLICATE_RESOURCE_NAME` (CA-2.6, CA-11.4). No depende de ventanas de tiempo ni de bloqueos.

## 6. Decisiones técnicas (con alternativa descartada)

| ID | Decisión | Alternativa descartada y por qué |
|---|---|---|
| D-1 | Paquete base `com.reservations.api` | Mantener `com.reservations.reservations.*`; es un solo archivo hoy |
| D-2 | Enum JSON en inglés (`COURT`, `CONSULTING_ROOM`, `BARBER`, `WORKSHOP`, `OTHER`); la UI mappea a cancha/consultorio/barbero/taller/otro | Enum con constantes en español: viola la convención de código en inglés de AGENTS |
| D-3 | PK `UUID` generado en app | `BIGINT IDENTITY`: enumerable y acopla el contrato a la secuencia; UUID es seguro para exponer y no colisiona en tests |
| D-4 | Columna `name_normalized` + índice único sobre ella | Índice único sobre `name` confiando en collation CI de SQL Server: implícito, dependiente de instalación y divergente en H2 |
| D-5 | Solo filas de días abiertos; ausencia = cerrado | 7 filas con flag `closed`: permite estados contradictorios (cerrado con horarios) |
| D-6 | `LocalTime` para apertura/cierre del horario semanal | `OffsetDateTime`/`LocalDateTime`: el horario es hora de reloj recurrente del negocio; el instante real se deriva por fecha con `ZoneId` |
| D-7 | `Instant` + `TIMESTAMP_UTC` + `hibernate.jdbc.time_zone=UTC` | `LocalDateTime` (prohibido por AGENTS), `OffsetDateTime` (más redundante para almacenar instantes) |
| D-8 | Acciones `POST /{id}/deactivate` y `/activate` idempotentes | `DELETE /{id}`: sugiere borrado físico, prohibido por CA-9.7. `PATCH /{id}` con `active`: sugiere edición general, fuera de alcance; y el PATCH parcial abriría RF no pedidos |
| D-9 | Bloqueo pesimista en la fila del recurso + contrato con reservas | Optimista `@Version`, `SERIALIZABLE`, trigger (ver §5.3) |
| D-10 | `booking/` mínimo (tabla y repositorio de reservas futuras) | No crear nada de reservas y responder siempre "no hay futuras": haría RF-9 no verificable y falso. Un stub con interfaz sin tabla: no hay datos que consultar ni se puede probar concurrencia |
| D-11 | `ddl-auto: update` en SQL Server; `create-drop` en H2 | Flyway ahora: sin SQL Server disponible (sin Docker) las migraciones no se pueden validar y el SQL específico de SQL Server divergiría del DDL de H2. Se deja anotado como endurecimiento posterior |
| D-12 | `Clock` inyectable | `Instant.now()` directo: no testeable para el borde `startAt == now` |
| D-13 | `SlotGenerator` puro, sin endpoint | Exponer `GET .../slots`: no está pedido en la spec y pertenece a reservas |
| D-14 | Excepciones de dominio extienden `ApiException` de `shared` | Que `shared` importe `resource.domain.*`: invierte la dependencia |
| D-15 | Entidades JPA como clases explícitas; DTOs como `record`; Lombok no se usa en entidades | Lombok en entidades: oculta invariantes y el `@Version`/marcas quedan menos visibles; el pom lo conserva sin cambio |
| D-16 | `ApiError` propio con `code` estable | `ProblemDetail` (RFC 9457): no trae `code` de negocio ni `errors` por campo sin extensiones custom |

## 7. Estrategia de tests

Base: JUnit 5 + Mockito + AssertJ (ya provistos por `spring-boot-starter-webmvc-test`). H2 para persistencia. Anotaciones Boot 4: `@WebMvcTest` (`org.springframework.boot.webmvc.test.autoconfigure`), `@DataJpaTest` (`org.springframework.boot.data.jpa.test.autoconfigure`), `@MockitoBean` (`org.springframework.test.context.bean.override.mockito`), `@SpringBootTest` (`org.springframework.boot.test.context`).

### 7.1 Unitarios puros — `SlotGeneratorTest`

Cubre RF-4, RF-5, RF-6, RF-3. Sin Spring, sin mocks. Casos:
- 09:00–09:30 / 30 / 0 → un turno 09:00–09:30.
- 09:00–10:00 / 40 / 10 → un turno 09:00–09:40; no se ofrece 09:50.
- 09:00–10:00 / 30 / 0 → dos turnos; con buffer 10 → un turno y descarte del resto.
- Día cerrado (sin `ScheduleWindow`) → lista vacía.
- Recurso inactivo → lista vacía.
- `buffer` no genera turno y no es parte del intervalo (`endAt = startAt + duration`).
- Un turno en hora inexistente por DST (2026-03-08, `America/New_York`, 02:30) → omitido y cadencia conservada.
- Un turno en hora repetida por DST (2026-11-01, `America/New_York`, 01:30) → primera ocurrencia (instante menor).
- Zona con cambio de DST y apertura 00:00 → los turnos se calculan en hora local, no UTC.
- `fitsAtLeastOneSlot`: duración+buffer > ventana → falso; igual a la ventana → verdadero.

### 7.2 Validación de DTO — `CreateResourceRequestValidationTest`

Usa `jakarta.validation.Validator` sobre el `record`. Cubre RF-2, RF-3, RF-4:
- nombre vacío y solo espacios → inválido; 100 caracteres → válido; 101 → inválido.
- ubicación 150/151; descripción 500/501.
- capacidad 0 y -1 → inválido; 1 → válido.
- `type` nulo → inválido.
- zona horaria `"Inexistente/Zona"` y vacía → inválido.
- `schedule` vacío → inválido; día repetido → inválido (`@UniqueDays`).
- `closingTime <= openingTime` → inválido (`@ClosingAfterOpening`).
- `slotDurationMinutes` 0 → inválido; `bufferMinutes` -1 → inválido.
- `location` y `description` ausentes → válido.

### 7.3 Servicio con Mockito — `ResourceServiceTest`

Cubre RF-1, RF-2, RF-3, RF-5, RF-7, RF-8, RF-9, RF-10, RF-11, RF-12:
- `create` válido: guarda `active=true`, `createdAt == now` del `Clock` fijo, normaliza nombre; verifica `saveAndFlush`.
- `create` con nombre duplicado (`existsByNameNormalized` true) → `DuplicateResourceNameException`; `verify(repo, never()).saveAndFlush(any())`.
- `create` con `DataIntegrityViolationException` en `saveAndFlush` (carrera) → `DuplicateResourceNameException` (RNF-5).
- `create` con duración+margen que no cabe en un día abierto → `InvalidScheduleException`.
- `list(false)` → llama a `findAllByActiveTrueOrderByNameNormalizedAsc`; `list(true)` → `findAllByOrderByNameNormalizedAsc`; ambos devuelven lo que dicte el repo.
- `get` inexistente → `ResourceNotFoundException`; `get` inactivo → DTO con `active=false`.
- `deactivate` sin reservas futuras → `active=false`, `deactivatedAt=now`, consulta con `[PENDING, CONFIRMED]` y el mismo `now`; `verify` de que se pidió el bloqueo pesimista.
- `deactivate` con futuras → `ResourceHasFutureBookingsException`, estado intacto, sin `save`.
- `deactivate` ya inactivo → devuelve estado actual, no llama a `existsBlockingFuture`, no cambia `deactivatedAt`.
- `deactivate` inexistente → `ResourceNotFoundException`.
- `activate` inactivo → `active=true`, `activatedAt=now`; ya activo → idempotente sin cambios.

### 7.4 Controlador — `ResourceControllerTest` (`@WebMvcTest` + `@MockitoBean ResourceService`)

Cubre RF-11, RF-1, RF-7, RF-8, RF-9, RF-10:
- `POST` válido → 201, cabecera `Location`, cuerpo `ResourceResponse`.
- `POST` inválido (nombre vacío, capacidad 0) → 400 con `code=VALIDATION_ERROR` y `errors[].field`.
- `POST` tipo desconocido `"PISCINA"` → 400 `MALFORMED_REQUEST`.
- `POST` servicio lanza duplicado → 409 `code=DUPLICATE_RESOURCE_NAME` y forma JSON uniforme (`timestamp`, `status`, `code`, `message`, `path`).
- `GET` listado por defecto → 200 lista; `?includeInactive=true` → 200.
- `GET /{id}` inexistente → 404 `RESOURCE_NOT_FOUND`; UUID mal formado → 400 `INVALID_PARAMETER`.
- `POST /{id}/deactivate` conflicto → 409 `RESOURCE_HAS_FUTURE_BOOKINGS`; ya inactivo → 200 idempotente.
- `POST /{id}/activate` → 200.
- Verificar que el JSON de error no contiene campos internos (nombres de entidades).

### 7.5 Persistencia — `ResourceRepositoryTest` (`@DataJpaTest` + H2)

Cubre RF-2 (CA-2.6), RF-7, RNF-5:
- Guardar dos recursos con `name_normalized` igual → `DataIntegrityViolationException` (índice único real).
- Recurso inactivo no aparece en `findAllByActiveTrue...`; sí en `findAllBy...`.
- Orden ascendente por `name_normalized` estable.
- `@ElementCollection` persiste solo los días abiertos; día repetido viola `ux_resource_schedules_resource_day`.
- Restricción `closing_time > opening_time` rechaza fila inválida.

### 7.6 Concurrencia — `ResourceDeactivationConcurrencyTest` (`@SpringBootTest`, SIN `@Transactional` en el test)

Cubre RNF-1, RF-9, CA-9.2/9.3:
- Dos hilos con `CyclicBarrier`: hilo A llama `resourceService.deactivate(id)`; hilo B, en su propia transacción, inserta un `Booking` `PENDING` con `startAt = now + 1h` para el recurso. Repetir ~20 iteraciones.
- Invariante tras cada iteración: **nunca** existe a la vez `resource.active == false` y una reserva futura `PENDING`/`CONFIRMED` para ese recurso. El resultado de A es 200 o 409, nunca 500.
- Dos desactivaciones simultáneas del mismo recurso: ambos hilos terminan 200, estado final inactivo, `deactivated_at` seteado una sola vez.
- Se usa `ResourceService` real y `BookingRepository` real (no mocks) para que el bloqueo lo haga la BD.
- Nota de fidelidad: H2 reproduce el bloqueo con `FOR UPDATE`, pero la prueba definitiva es SQL Server. Se deja preparada (sin activar) la variante con Testcontainers `mssql` condicionada a `-Ddocker.enabled=true`; no bloquea la suite (H2 es la que corre siempre).

### 7.7 Alta concurrente — `ResourceCreationConcurrencyTest` (`@SpringBootTest`)

Cubre RNF-5, CA-2.6:
- Dos hilos crean el mismo nombre con distinta capitalización (`"Cancha 1"` / `"cancha 1"`); exactamente uno obtiene éxito y el otro `DuplicateResourceNameException` (409); en BD queda un único registro.

### 7.8 Integración — `ResourceApiIntegrationTest` (`@SpringBootTest` + `@AutoConfigureMockMvc`)

Cubre RF-1, RF-7, RF-8, RF-9, RF-10, RF-12 de punta a punta: crear → consultar → listar → desactivar → listar por defecto (no aparece) → listado con filtro (aparece inactivo) → reactivar → listado (reaparece).

### 7.9 Matriz RF → artefactos

| RF | Implementación | Tests |
|---|---|---|
| RF-1 | `ResourceService.create`, `ResourceController`, `CreateResourceRequest` | 7.2, 7.3, 7.4, 7.8 |
| RF-2 | DTO + validadores + `ResourceNameNormalizer` + `ResourceService` + índice único | 7.2, 7.3, 7.5, 7.7 |
| RF-3 | `ScheduleWindow`, validadores `@UniqueDays`/`@ClosingAfterOpening`, `ResourceService` | 7.1, 7.2, 7.5, 7.8 |
| RF-4 | `@ValidTimeZone`, `SlotGenerator.resolveLocal` | 7.1, 7.2 |
| RF-5 | `CreateResourceRequest`, `SlotGenerator.fitsAtLeastOneSlot` | 7.1, 7.2, 7.3 |
| RF-6 | `SlotGenerator.generate` (puro) | 7.1 |
| RF-7 | `ResourceService.list`, `ResourceRepository`, `ResourceController` | 7.3, 7.4, 7.5, 7.8 |
| RF-8 | `ResourceService.get`, `ResourceMapper` | 7.3, 7.4, 7.8 |
| RF-9 | `ResourceService.deactivate`, `findByIdForUpdate`, `BookingRepository.existsBlockingFuture` | 7.3, 7.4, 7.6, 7.8 |
| RF-10 | `ResourceService.activate`, `Resource.activate` | 7.3, 7.4, 7.8 |
| RF-11 | `GlobalExceptionHandler`, `ApiError`, `ErrorCode`, `ApiException` | 7.4 |
| RF-12 | `Resource.createdAt/deactivatedAt/activatedAt`, `Clock` | 7.3, 7.8 |
| RNF-1 | Bloqueo pesimista + contrato (§5) | 7.6 |
| RNF-2 | `Instant`, `jdbc.time_zone=UTC`, `SlotGenerator` | 7.1, 7.3, 7.8 |
| RNF-3 | `ApiError` + advice | 7.4 |
| RNF-4 | `@Valid` antes de servicio; transacción en service | 7.2, 7.3 |
| RNF-5 | Columna normalizada + unique + captura de `DataIntegrityViolationException` | 7.5, 7.7 |
| RNF-6 | Índices `ix_resources_active_name`, consulta sin joins innecesarios (listado solo columnas de resumen) | 7.5 |
| RNF-7 | Suite anterior; `./mvnw test` en verde | todas |
| RNF-8 | Código en inglés, mensajes al usuario en español | 7.4 |
| RNF-9 | Sin dependencias externas | — |
| RNF-10 | Modelo sin datos personales | 7.5 |

## 8. Orden de implementación sugerido

1. D-1 (paquete) + `pom.xml` (H2) + `application.yaml` + `src/test/resources/application.yaml`.
2. `SlotGenerator` + `SlotGeneratorTest` (lógica pura primero).
3. `resource/domain` + `booking` mínimo + `ResourceRepository`/`BookingRepository` + `ResourceRepositoryTest`.
4. `ResourceNameNormalizer`, DTOs, validadores, `ResourceService` + `ResourceServiceTest` + `ResourceCreationConcurrencyTest`.
5. `shared/error` + `GlobalExceptionHandler` + `ResourceController` + `ResourceControllerTest`.
6. `ResourceDeactivationConcurrencyTest` + `ResourceApiIntegrationTest`.
7. `cd server && ./mvnw test` en verde; actualizar `MEMORY.md`.
