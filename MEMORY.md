# MEMORY.md - Reservations API

Memoria del proyecto entre sesiones. Máximo ~50 líneas: resume o elimina lo que ya no aporte.

## Estado actual

Monorepo inicializado (`client/` con React + TypeScript + Vite y `server/` con Java 21 + Spring Boot + Maven + SQL Server). Estructura SDD creada (`AGENTS.md`, `MEMORY.md`, `docs/`, `specs/`).

Spec 001 (`specs/001-resources-management/`) **completada (T1–T11 + checklist de cierre)**: backend de recursos con dominio `Resource`/`Booking` mínimo, `SlotGenerator` puro (DST incluido), `ResourceService` transaccional con bloqueo pesimista, `ResourceController` + `GlobalExceptionHandler` uniforme, DTOs `record`/validadores, H2 solo en tests y SQL Server por variables de entorno con `jdbc.time_zone=UTC`.

Spec 002 (`specs/002-booking-concurrency/`) **completada (T1–T20 + checklist de cierre)**: disponibilidad y reservas con bloqueo `PENDING` de 5 min configurable, confirmación/cancelación/reprogramación atómicas, listado por rango y expiración perezosa; concurrencia estricta con locks recurso→reserva, `@Version`, claves únicas `occupancy_key`/`pending_email_key` y `CHECK`; 6 endpoints REST y errores uniformes sin datos del ocupante; `sqlserver-migration.sql` manual idempotente. **Suite completa en verde: 360 tests** (`cd server && ./mvnw test`). `client/` y dependencias sin cambios.

Spec 003 (`specs/003-booking-lifecycle/`) **completada (T1–T6 + checklist de cierre)**: entidad `@Immutable` `BookingEvent` append-only en `booking_events` (PK `BIGINT IDENTITY`, FK sin cascada a `bookings`, `CHECK` de tipo/transición/reprogramación/orden de turno, índice `(booking_id, occurred_at, id)`), `BookingEventType`, `BookingEventRepository`, migración manual `sqlserver-migration.sql` y `TestDatabaseCleaner`; puerto `BookingNotificationPort` con `LoggingBookingNotificationAdapter` (SLF4J key-value, `logging.structured.format.console=logstash`) y `BookingHistoryRecorder` (evento + notificación única en `afterCommit`, fallo del puerto aislado y log sin PII); `BookingService` y `PendingBookingExpirationService` registran eventos solo en transiciones efectivas (`CREATED`, `CONFIRMED`, `CANCELLED`, `RESCHEDULED`, `EXPIRED`); `BookingHistoryService` (`@Transactional(readOnly = true)`) y `GET /api/v1/bookings/{id}` + `/history` con DTO/mapper sin PII; integración HTTP completa con `BookingHistoryIntegrationTest` (12 tests) y concurrencia sin duplicados con `BookingHistoryConcurrencyTest` (6 tests). Suite completa en verde: 411 tests.

## Decisiones (y por qué)

- **Monorepo (`client/` + `server/`):** OpenCode trabaja desde la raíz compartiendo specs y contratos JSON entre backend y frontend.
- **SQL Server en lugar de SQLite:** necesario para demostrar concurrencia real (transacciones, `@Version` / `PESSIMISTIC_WRITE` y restricciones únicas).
- **Java 21 LTS:** estándar compatible para despliegues y entrevistas.
- **Sin Docker por ahora:** priorizar terminar rápido el MVP con concurrencia real y tests en verde.
- **Recursos (spec 001):** nombre único global sin distinguir mayúsculas (409), tipo como lista cerrada (cancha/consultorio/barbero/taller/otro), una sola franja horaria por día y zona horaria por recurso. Se evita edición y excepciones de horario para acotar el alcance.
- **Desactivación bloqueada por reservas futuras PENDING/CONFIRMED (409)** en lugar de cancelarlas o permitir reservas huérfanas: mantiene la coherencia entre recurso y reservas sin efectos automáticos destructivos.
- **Duración fija + margen no reservable por recurso:** modela el tiempo real de limpieza/transición sin introducir múltiples duraciones por recurso.
- **Plan 001:** nombre único vía columna `name_normalized` + índice único (no se confía en collation CI); desactivación con bloqueo pesimista de la fila del recurso y contrato de que toda reserva debe tomar el mismo bloqueo antes de insertar; `booking/` entra mínimo solo para RF-9; H2 solo en tests (SQL Server sin Docker).

## Aprendizajes y errores a evitar

- `@Check` sobre el campo `@ElementCollection` sí genera la restricción en la tabla de colección (`resource_schedules` verificado en H2); `findByIdForUpdate` emite `for update wait 5` en H2.
- Hibernate Validator 9 marca `@Valid` sobre la lista como deprecado: usar `List<@Valid Element>` (type-use) para cascada de validación.
- En tests `@SpringBootTest` de concurrencia el contexto se cachea y comparte H2: limpiar `bookings` y `resources` en `@BeforeEach`, sincronizar hilos con `CyclicBarrier` y acotar `Future.get` con timeout.
- Boot 4.2 usa Jackson 3 (`tools.jackson.databind`/`tools.jackson.core`); `@WebMvcTest` con `GlobalExceptionHandler` requiere `@Import(TimeConfig.class)` para el bean `Clock`.
- Comparar marcas de tiempo entre respuesta en memoria (nanosegundos) y BD: H2 redondea a microsegundos; usar tolerancia ≤ 1 µs o comparar el valor persistido, no truncar rígidamente.
- En H2 `status` se mapea como enum de dominio: un valor inválido falla por conversión antes del `CHECK` nombrado; el `CHECK` `ck_bookings_status` sigue en el DDL generado. Para `CHECK`/únicos usar `JdbcTemplate` o `saveAndFlush` y comprobar nombre de constraint en el mensaje (`(?is)`). El orden `id asc` de UUID en H2 no coincide con `UUID.compareTo` (Java compara longs con signo); en tests no fijar dirección de empate entre motores, solo estabilidad.
- Hibernate Validator `@Email` rechaza partes locales de más de 64 caracteres; para probar `@Size(max=150)` construir emails válidos de 150/151 con local de 64 y etiquetas de dominio ≤63.
- En H2 con `jdbc.time_zone=UTC`, usar franjas como `09:00–18:00` (evitar `08:00–20:00` o `09:00–21:00`): el offset local puede hacer fallar `ck_resource_schedules_closing_after_opening`.

- **Reservas (spec 002):** claves únicas `occupancy_key` (recurso+`startAt` UTC mientras activa; `#id` terminal) y `pending_email_key` (`email_normalized` solo `PENDING`; `#id` terminal) sostienen la concurrencia en BD; expiración perezosa en `REQUIRES_NEW` (`expiresAt <= now`) se conserva aunque la operación llamante falle; `expiresAt` se fija al crear (`min(now+config, startAt)`) sin recarga en caliente; locks siempre recurso→reserva y expiración hija sin lock de recurso; `startAt == now` ya iniciado (`>` estricto); reprogramación atómica y `Booking` nunca se borra físicamente; conflictos 409 uniformes sin datos del ocupante y sugerencia solo en turno ocupado.
- **Tests de reservas:** `REQUIRES_NEW` se verificó con `TransactionTemplate` + `setRollbackOnly`; `MutableClock`/`Clock.fixed` evitan esperas reales; concurrencia con `CyclicBarrier`, timeout y verificación en transacción fresca; rendimiento con warmup, mediana <500 ms, Hibernate Statistics (sin N+1) y `EXPLAIN` de índices.
- **Historial (spec 003 T1):** la FK `fk_booking_events_booking` obliga a borrar `booking_events` antes de `bookings` en tests (usar `TestDatabaseCleaner` con `JdbcTemplate`, nunca borrado en producción); H2 mapea los enums como `ENUM` nativo y su check de dominio salta antes del `CHECK` nombrado; en `CHECK` de transiciones incluir `from_status IS NOT NULL` para evitar que un origen nulo pase como UNKNOWN en SQL de 3 valores.
- **Notificaciones (spec 003 T2):** `BookingHistoryRecorder` exige sincronización transaccional activa, guarda el evento y registra la notificación en `afterCommit`; si el puerto falla se registra solo `exceptionType` + metadatos sin mensaje/stacktrace/PII; en tests con `TransactionSynchronizationManager` limpiar solo si `isSynchronizationActive()`.
- **Ciclo de vida (spec 003 T3):** en `BookingService` el evento se registra tras `saveAndFlush`/mutación válida y nunca en ramas idempotentes ni en `expireAndThrow` (esa tx hará rollback; la expiración real ya ocurrió en `REQUIRES_NEW` con su evento); `PendingBookingExpirationService` registra `EXPIRED` por reserva vencida dentro de su `REQUIRES_NEW`.
- **Consultas (spec 003 T4):** `BookingHistoryService` separa detalle/historial con `@Transactional(readOnly = true)` y no inyecta expiración perezosa ni puerto de notificación; `getHistory` verifica existencia con `existsById` antes de consultar el repositorio de eventos ordenado y `BookingEventResponse`/mapper expuestos solo con metadatos de evento.
- **Integración y concurrencia (spec 003 T5–T6):** `BookingHistoryIntegrationTest` valida HTTP completo con `MutableClock`, `TestDatabaseCleaner`, `@MockitoBean BookingNotificationPort`, `TransactionTemplate` + `setRollbackOnly` (incluida `REQUIRES_NEW`) y captura Logback (`ListAppender`) para comprobar logs de fallo sin PII; `BookingHistoryConcurrencyTest` usa puerto `CopyOnWriteArrayList`, `CyclicBarrier` + `Future.get` con timeout, limpieza por iteración y verificación en transacción fresca `readOnly` para garantizar un único evento/notificación por transición efectiva.
- **Hooks UI (spec 004 T4/T13):** `react-hooks` 7 marca `set-state-in-effect`; `useApiQuery` deriva `loading` por clave/attempt y descarta respuestas obsoletas con `AbortController`; `useCountdown` usa reloj inyectable; `BookingCountdown` notifica `onExpiredChange` para retirar el éxito al vencer y `react-refresh/only-export-components` prohíbe exportar helpers runtime desde componentes.
- **Listado de reservas (spec 004 T14):** conserva el orden de la API, muestra el turno y las fechas de gestión en la zona horaria del recurso y solo presenta `Expira` en estados `PENDING`/`EXPIRED`, porque el backend conserva `expiresAt` tras confirmar o cancelar.

## Próximos pasos

- Spec 003 cerrada tras validación; specs 001, 002 y 003 completas.
- Spec 004: **T1–T14 completadas** (`ApiClient`/errores, `dateTime`/`labels`, hooks, componentes, shell, recursos, disponibilidad, creación `PENDING` y listado de reservas por recurso/rango); próxima tarea: T15.
