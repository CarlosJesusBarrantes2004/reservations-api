# Tareas de implementación 003 — Historial de reservas y notificaciones desacopladas

> Implementa `specs/003-booking-lifecycle/spec.md` siguiendo `specs/003-booking-lifecycle/plan.md` (aprobado, incluido el cambio de esquema de `booking_events` y `sqlserver-migration.sql`).
> Solo backend (`server/`) y el script SQL de migración. **Sin cambios en `client/` ni dependencias Maven/npm nuevas.**
> Todos los comandos de verificación se ejecutan desde `server/`: `./mvnw test -Dtest=...`. Al cerrar cada tarea con su verificación en verde, marcar su checkbox como `- [x]` antes del commit de esa tarea; revisar `git status`, actualizar `MEMORY.md` si aporta una decisión/aprendizaje (breve, ≤50 líneas), hacer `git add` **solo** de los archivos de esa tarea (incluidos `tasks.md` y `MEMORY.md` si se actualizaron) y commit con Conventional Commits en inglés. No hacer `git push`.

## T1 — Dominio, esquema y persistencia de eventos del historial

- [x] Completada

- **Archivos:**
  - Crear `server/src/main/java/com/reservations/api/booking/domain/BookingEventType.java` (`CREATED`, `CONFIRMED`, `CANCELLED`, `RESCHEDULED`, `EXPIRED`).
  - Crear `server/src/main/java/com/reservations/api/booking/domain/BookingEvent.java`: entidad `@Immutable` de `booking_events` con `id` `IDENTITY`, relación `@ManyToOne` perezosa a `Booking` (FK sin cascada), `resourceId`, `eventType`, `occurredAt`, `fromStatus`/`toStatus`, `startAt`/`endAt`, `previousStartAt`/`previousEndAt`, índice `ix_booking_events_booking_occurred` y `@Check` de tipo/estado/transición/turnos de reprogramación/orden del turno según §2.1 del plan; sin setters ni borrado.
  - Crear `server/src/main/java/com/reservations/api/booking/repository/BookingEventRepository.java`: extiende `Repository<BookingEvent, Long>`, declara solo `save` y búsqueda por `bookingId` ordenada por `occurredAt asc, id asc`; sin `delete`/actualización.
  - Crear `specs/003-booking-lifecycle/sqlserver-migration.sql`: script manual e idempotente con guardas `IF OBJECT_ID`/`IF NOT EXISTS` para tabla, PK, FK `fk_booking_events_booking` sin cascada, `CHECK` e índice `ix_booking_events_booking_occurred`; tipos `DATETIMEOFFSET(6)` y `BIGINT IDENTITY(1,1)`; sin backfill ni ejecución por la aplicación.
  - Crear `server/src/test/java/com/reservations/api/support/TestDatabaseCleaner.java`: helper de test con `JdbcTemplate` que elimina `booking_events` antes de `bookings` (y permite borrar ambos sin exponer borrado en producción).
  - Modificar solo la limpieza `@BeforeEach` para borrar eventos antes de reservas en: `server/src/test/java/com/reservations/api/booking/api/BookingDstIntegrationTest.java`, `server/src/test/java/com/reservations/api/booking/api/BookingExpirationConfigIntegrationTest.java`, `server/src/test/java/com/reservations/api/booking/api/BookingLifecycleIntegrationTest.java`, `server/src/test/java/com/reservations/api/booking/service/BookingConcurrencyTest.java`, `server/src/test/java/com/reservations/api/booking/service/BookingPerformanceTest.java`, `server/src/test/java/com/reservations/api/booking/service/PendingBookingExpirationServiceTest.java`, `server/src/test/java/com/reservations/api/resource/api/ResourceApiIntegrationTest.java`, `server/src/test/java/com/reservations/api/resource/service/ResourceCreationConcurrencyTest.java` y `server/src/test/java/com/reservations/api/resource/service/ResourceDeactivationConcurrencyTest.java`.
  - Crear `server/src/test/java/com/reservations/api/booking/repository/BookingEventRepositoryTest.java` (`@DataJpaTest` + H2): `id` identity creciente, orden `occurredAt asc, id asc` con empate de timestamp, búsqueda aislada por reserva, FK a reserva inexistente, todos los `CHECK` de tipo/transición/reprogramación/orden de turno y verificación de inmutabilidad/solo métodos expuestos por el repositorio.
- **Cubre:** RF-1 (CA-1.1–CA-1.12), RF-2 (CA-2.2, CA-2.3), RNF-1, RNF-2, RNF-6, RNF-7.
- **Verificación:** `./mvnw test -Dtest=BookingEventRepositoryTest,BookingLifecycleIntegrationTest`

## T2 — Notificaciones simuladas desacopladas y grabador de historial

- [x] Completada

- **Archivos:**
  - Crear `server/src/main/java/com/reservations/api/booking/notification/BookingNotification.java`: `record` con `eventType`, `bookingId`, `resourceId`, `fromStatus`, `toStatus`, `occurredAt`, `startAt`, `endAt`, `previousStartAt`, `previousEndAt`; solo metadatos, nunca datos personales.
  - Crear `server/src/main/java/com/reservations/api/booking/notification/BookingNotificationPort.java`: puerto `void notify(BookingNotification notification)`.
  - Crear `server/src/main/java/com/reservations/api/booking/notification/LoggingBookingNotificationAdapter.java`: implementación simulada `@Component` con SLF4J key-value (`addKeyValue`) y campos `notificationType=BOOKING_LIFECYCLE`, evento, reserva, recurso, estados, timestamp UTC y turnos; sin datos personales.
  - Crear `server/src/main/java/com/reservations/api/booking/service/BookingHistoryRecorder.java`: exige sincronización transaccional activa, construye y guarda `BookingEvent` con snapshots del estado actual de la reserva, y registra `TransactionSynchronization.afterCommit` para invocar el puerto una sola vez; captura `RuntimeException` del puerto, registra metadatos y `exceptionType` sin mensaje/stacktrace ni datos personales, y no relanza.
  - Modificar `server/src/main/resources/application.yaml`: añadir `logging.structured.format.console: logstash` (sin propiedades de negocio ni secretos).
  - Crear `server/src/test/java/com/reservations/api/booking/notification/LoggingBookingNotificationAdapterTest.java`: captura el `ILoggingEvent` con appender de Logback y verifica todos los key-values, `CREATED` con origen nulo, turnos de `RESCHEDULED` y ausencia de nombre/email/teléfono/nota.
  - Crear `server/src/test/java/com/reservations/api/booking/service/BookingHistoryRecorderTest.java`: construcción del evento/notificación, persistencia, exigencia de transacción activa, no invocación del puerto antes de `afterCommit`, invocación única tras `afterCommit` (incluidos snapshots anterior/nuevo), captura de fallo del puerto sin propagar y log sin datos personales aunque la excepción contenga un email ficticio.
- **Cubre:** RF-1 (CA-1.6, CA-1.7, CA-1.12), RF-3 (CA-3.1, CA-3.2, CA-3.4–CA-3.10), RNF-2, RNF-3, RNF-4, RNF-5, RNF-8.
- **Verificación:** `./mvnw test -Dtest=LoggingBookingNotificationAdapterTest,BookingHistoryRecorderTest`

## T3 — Registro de eventos en el ciclo de vida y expiración perezosa

- [ ] Completada

- **Archivos:**
  - Modificar `server/src/main/java/com/reservations/api/booking/service/BookingService.java`: inyectar `BookingHistoryRecorder` y registrar `CREATED` tras `saveAndFlush` en `create`; `CONFIRMED` (`PENDING → CONFIRMED`) en la rama válida de `confirm`; `CANCELLED` con origen `PENDING` o `CONFIRMED` en `cancel`; `RESCHEDULED` (`CONFIRMED → CONFIRMED`) con turno anterior y nuevo en `reschedule` distinto al actual; no registrar eventos en ramas idempotentes, rechazos ni transacciones que hacen rollback, sin cambiar contratos, locks ni precedencia de 002.
  - Modificar `server/src/main/java/com/reservations/api/booking/service/PendingBookingExpirationService.java`: inyectar `BookingHistoryRecorder` y registrar un evento `EXPIRED` (`PENDING → EXPIRED`) por cada bloqueo vencido dentro de la misma transacción `REQUIRES_NEW`; sin eventos para reservas no vencidas ni `CONFIRMED`/`CANCELLED`.
  - Modificar `server/src/test/java/com/reservations/api/booking/service/BookingServiceTest.java`: adaptar constructor con mock de `BookingHistoryRecorder` y añadir casos de registro en `create`, `confirm`, `cancel`, `reschedule`, origen correcto en `CANCELLED`, snapshots anterior/nuevo en `RESCHEDULED`, y ausencia de registro en idempotentes/rechazos/fallback de constraint; conservar las pruebas existentes.
  - Modificar `server/src/test/java/com/reservations/api/booking/service/PendingBookingExpirationServiceTest.java`: verificar eventos `EXPIRED` solo para vencidos del recurso/email, `occurredAt` igual al `now` de expiración, conservación de evento y notificación cuando la transacción llamante hace rollback (capturando el puerto con `@MockitoBean BookingNotificationPort`) y ausencia de eventos para no vencidos/`CONFIRMED`/`CANCELLED`.
- **Cubre:** RF-1 (CA-1.1–CA-1.10, CA-1.12), RF-3 (CA-3.1–CA-3.3, CA-3.6), RF-4 (CA-4.1–CA-4.3), RNF-1, RNF-3, RNF-6.
- **Verificación:** `./mvnw test -Dtest=BookingServiceTest,PendingBookingExpirationServiceTest`

## T4 — Consultas REST de detalle individual e historial

- [ ] Completada

- **Archivos:**
  - Crear `server/src/main/java/com/reservations/api/booking/api/dto/BookingEventResponse.java`: `record` con `eventType`, `occurredAt`, `fromStatus`, `toStatus`, `startAt`, `endAt`, `previousStartAt`, `previousEndAt`; sin datos personales ni campos internos.
  - Crear `server/src/main/java/com/reservations/api/booking/api/dto/BookingEventMapper.java`: mapper estático `BookingEvent → BookingEventResponse`.
  - Crear `server/src/main/java/com/reservations/api/booking/service/BookingHistoryService.java`: `@Transactional(readOnly = true)` con `getBooking(UUID)` que usa `BookingRepository` + `BookingMapper.toResponse` y `getHistory(UUID)` que verifica existencia (404 `BookingNotFoundException`), consulta eventos ordenados por `occurredAt asc, id asc` y devuelve lista vacía si no hay eventos; no ejecuta expiración perezosa ni notificaciones.
  - Modificar `server/src/main/java/com/reservations/api/booking/api/BookingController.java`: añadir `GET /api/v1/bookings/{bookingId}` y `GET /api/v1/bookings/{bookingId}/history` delegando en `BookingHistoryService`, sin lógica de negocio y conservando los 6 endpoints de 002.
  - Crear `server/src/test/java/com/reservations/api/booking/api/dto/BookingEventMapperTest.java`: campos exactos, `CREATED` con `fromStatus` nulo, `RESCHEDULED` con turnos anterior/nuevo y ausencia de datos personales.
  - Crear `server/src/test/java/com/reservations/api/booking/service/BookingHistoryServiceTest.java`: detalle existente/inexistente, historial ordenado/vacío/inexistente, 404, y verificación de que no se invoca expiración perezosa ni puerto de notificación.
  - Modificar `server/src/test/java/com/reservations/api/booking/api/BookingControllerTest.java`: añadir `@MockitoBean BookingHistoryService` y pruebas de ambos GET: `200` con forma exacta de `BookingResponse`/`BookingEventResponse`, historial vacío `[]`, `404 BOOKING_NOT_FOUND` uniforme, `400 INVALID_PARAMETER` por UUID mal formado, historial sin claves de datos personales; conservar todas las pruebas existentes de 002.
- **Cubre:** RF-2 (CA-2.1–CA-2.8), RF-4 (CA-4.2–CA-4.4), RNF-1, RNF-5, RNF-7.
- **Verificación:** `./mvnw test -Dtest=BookingEventMapperTest,BookingHistoryServiceTest,BookingControllerTest`

## T5 — Integración de historial, notificaciones tras commit y solo lectura

- [ ] Completada

- **Archivos:**
  - Crear `server/src/test/java/com/reservations/api/booking/api/BookingHistoryIntegrationTest.java` (`@SpringBootTest` + `@AutoConfigureMockMvc`, H2 real, reloj mutable y limpieza de BD con `TestDatabaseCleaner`): ciclo completo por HTTP crear → confirmar → reprogramar → cancelar con eventos y cadena de estados; orden estable UTC con eventos del mismo instante; `RESCHEDULED` con turnos anterior/nuevo; idempotencia y rechazos sin eventos ni notificaciones; notificaciones exactamente una vez por evento persistido (incluido `CREATED`) con `resourceId`, estados y turnos UTC sin datos personales; rollback externo sin evento ni notificación; expiración perezosa con evento y notificación conservados aunque la operación llamante falle y aunque la transacción externa haga rollback (`REQUIRES_NEW`); fallo del puerto no revierte reserva/evento ni cambia la respuesta y su log no contiene datos personales (incluido email ficticio en el mensaje de la excepción); detalle/historial para `CANCELLED`/`EXPIRED`, recurso inactivo, reserva sin eventos (`[]`) e inexistente (`404` uniforme); consultas de solo lectura que no expiran un `PENDING` vencido ni generan eventos/notificaciones; detalle con datos de contacto e historial sin ellos.
- **Cubre:** RF-1, RF-2, RF-3, RF-4 (flujo completo), RNF-1, RNF-2, RNF-3, RNF-4, RNF-5, RNF-6, RNF-7, RNF-8.
- **Verificación:** `./mvnw test -Dtest=BookingHistoryIntegrationTest`

## T6 — Concurrencia de historial y notificaciones sin duplicados

- [ ] Completada

- **Archivos:**
  - Crear `server/src/test/java/com/reservations/api/booking/service/BookingHistoryConcurrencyTest.java` (`@SpringBootTest`, sin `@Transactional`, `ExecutorService` + `CyclicBarrier` + `Future.get` con timeout acotado, puerto de notificación de test seguro para hilos y verificación en transacción fresca `readOnly`, sin `Thread.sleep`): N creaciones simultáneas al mismo turno → 1 reserva, 1 evento `CREATED` y 1 notificación; confirmar vs cancelar o transiciones concurrentes sobre la misma reserva → una única transición efectiva con 1 evento y 1 notificación, perdedores idempotentes/rechazados sin eventos; dos reprogramaciones simultáneas al mismo destino → como máximo 1 `RESCHEDULED`/notificación y perdedora con turno original intacto; expiración en el borde vs confirmación con reloj mutable → un único evento (`EXPIRED` o `CONFIRMED`) y una única notificación coherente con el estado persistido; repetir escenarios ~10 iteraciones y limpiar eventos/reservas entre iteraciones.
- **Cubre:** RF-1 (CA-1.10), RF-3 (CA-3.6), RF-4, RNF-3, RNF-6.
- **Verificación:** `./mvnw test -Dtest=BookingHistoryConcurrencyTest,BookingConcurrencyTest`

## Checklist de cierre final

Ejecutar y marcar antes de cerrar la spec 003:

- [ ] Suite completa del backend en verde: `cd server && ./mvnw test` (sin tests rojos ni omitidos inesperados).
- [ ] Revisión contra `docs/constitution.md`: fechas en UTC (`Instant` + `Clock` inyectable), colisiones siempre `409 Conflict`, operaciones críticas con `@Transactional` + locks/`@Version`/restricción única, DTOs `record` con `@Valid`, entidades JPA nunca expuestas, errores uniformes, reservas nunca eliminadas físicamente, historial append-only inmutable, notificaciones síncronas tras commit con fallo aislado y sin datos personales, sin secretos ni `System.out.println`.
- [ ] `client/` intacto: sin archivos modificados ni nuevos (`git status`/`git diff --name-only -- client` vacío).
- [ ] Sin dependencias nuevas en `server/pom.xml` ni en `client/package.json`.
- [ ] `MEMORY.md` actualizado (≤50 líneas) con estado actual, decisiones de `booking_events` append-only, `afterCommit` síncrono con puerto desacoplado y lecturas de solo lectura, y aprendizajes (limpieza de FK en tests, rollback externo con `REQUIRES_NEW`, logs sin PII).
- [ ] Cobertura verificada contra `spec.md`: RF-1 a RF-4, RNF-1 a RNF-8, casos límite y criterios de finalización implementados y probados.
- [ ] `specs/003-booking-lifecycle/sqlserver-migration.sql` revisado como migración manual e idempotente para `booking_events` (sin backfill y sin ejecución por la app) y sin archivos fuera de la spec activa.
- [ ] Commits por tarea en Conventional Commits en inglés, con `git add` solo de los archivos de cada tarea; sin `git push`.
- [ ] `specs/003-booking-lifecycle/tasks.md` actualizado con el estado de las tareas y este checklist.
