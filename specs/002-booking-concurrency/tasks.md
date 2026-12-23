# Tareas de implementación 002 — Disponibilidad y reservas con concurrencia estricta

> Implementa `specs/002-booking-concurrency/spec.md` siguiendo `specs/002-booking-concurrency/plan.md` (aprobado, incluido el cambio de esquema de `bookings` y `sqlserver-migration.sql`).
> Solo backend (`server/`) y el script SQL de migración. **Sin cambios en `client/` ni dependencias Maven/npm nuevas.**
> Todos los comandos de verificación se ejecutan desde `server/`: `./mvnw test -Dtest=...`. Al cerrar cada tarea con su verificación en verde, marcar su checkbox como `- [x]` antes del commit de esa tarea; revisar `git status`, actualizar `MEMORY.md` si aporta una decisión/aprendizaje (breve, ≤50 líneas), hacer `git add` **solo** de los archivos de esa tarea (incluidos `tasks.md` y `MEMORY.md` si se actualizaron) y commit con Conventional Commits en inglés. No hacer `git push`.

## T1 — Configuración global de la expiración de bloqueos
- [x] Completada

- **Archivos:**
  - Crear `server/src/main/java/com/reservations/api/booking/config/BookingProperties.java` (`@ConfigurationProperties(prefix = "bookings")`, `Duration pendingExpiration` con `@DefaultValue("PT5M")`, validación `> 0` en constructor compacto).
  - Crear `server/src/main/java/com/reservations/api/booking/config/BookingConfig.java` (`@EnableConfigurationProperties(BookingProperties.class)`).
  - Modificar `server/src/main/resources/application.yaml` (`bookings.pending-expiration: ${BOOKING_PENDING_EXPIRATION:PT5M}`).
  - Crear `server/src/test/java/com/reservations/api/booking/config/BookingPropertiesTest.java`.
- **Cubre:** RF-12 (CA-12.1, CA-12.2, CA-12.3), RNF-7, RNF-9.
- **Verificación:** `./mvnw test -Dtest=BookingPropertiesTest`

## T2 — Contrato de errores uniforme y excepciones de dominio
- [x] Completada

- **Archivos:**
  - Crear `server/src/main/java/com/reservations/api/shared/error/SuggestedSlot.java`.
  - Modificar `server/src/main/java/com/reservations/api/shared/error/ErrorCode.java` (nuevos códigos de §5.4 del plan).
  - Modificar `server/src/main/java/com/reservations/api/shared/error/ApiError.java` (campo `suggestedSlot` opcional al final y constructor compatible de 6 argumentos).
  - Modificar `server/src/main/java/com/reservations/api/shared/error/ApiException.java` (`errors` y `suggestedSlot` opcionales, constructores compatibles con 001).
  - Modificar `server/src/main/java/com/reservations/api/shared/error/GlobalExceptionHandler.java` (propagar `errors`/`suggestedSlot` y mapear `MissingServletRequestParameterException` a 400 `INVALID_PARAMETER`).
  - Crear en `booking/domain/`: `BookingNotFoundException`, `BookingEmailMismatchException`, `InvalidSlotException`, `InvalidDateRangeException`, `ResourceInactiveException`, `SlotUnavailableException`, `PendingBookingLimitExceededException`, `BookingExpiredException`, `BookingAlreadyStartedException`, `InvalidBookingStateException` (cada una con código HTTP, mensaje y campos/sugerencia según §5.4 del plan).
  - Crear `server/src/test/java/com/reservations/api/shared/error/ApiErrorCompatibilityTest.java` (forma uniforme, campos, sugerencia presente/ausente, compatibilidad con errores de 001 y query param ausente).
- **Cubre:** RF-11 (CA-11.1–CA-11.5), RNF-3; códigos base usados por RF-1, RF-2, RF-3, RF-5, RF-6, RF-7 y RF-9.
- **Verificación:** `./mvnw test -Dtest=ApiErrorCompatibilityTest,ResourceControllerTest`

## T3 — Reglas puras de fecha, turno y normalización de email
- [x] Completada

- **Archivos:**
  - Crear `server/src/main/java/com/reservations/api/booking/domain/BookingDateRules.java`.
  - Crear `server/src/main/java/com/reservations/api/booking/domain/BookingSlotMatcher.java`.
  - Crear `server/src/main/java/com/reservations/api/booking/service/BookingEmailNormalizer.java`.
  - Crear `server/src/test/java/com/reservations/api/booking/domain/BookingDateRulesTest.java`.
  - Crear `server/src/test/java/com/reservations/api/booking/domain/BookingSlotMatcherTest.java`.
  - Crear `server/src/test/java/com/reservations/api/booking/service/BookingEmailNormalizerTest.java`.
- **Cubre:** RF-1 (CA-1.2, CA-1.7, CA-1.8), RF-2 (CA-2.2, CA-2.4, CA-2.13), RF-6 (CA-6.4, CA-6.5), RF-7 (CA-7.3), RF-9 (CA-9.1, CA-9.2, CA-9.3, CA-9.6), RNF-2, RNF-7.
- **Verificación:** `./mvnw test -Dtest=BookingDateRulesTest,BookingSlotMatcherTest,BookingEmailNormalizerTest`

## T4 — Claves de unicidad y sugerencia de turno alternativo
- [x] Completada

- **Archivos:**
  - Crear `server/src/main/java/com/reservations/api/booking/domain/BookingKeys.java`.
  - Crear `server/src/main/java/com/reservations/api/booking/domain/SlotSuggestionResolver.java`.
  - Crear `server/src/test/java/com/reservations/api/booking/domain/BookingKeysTest.java`.
  - Crear `server/src/test/java/com/reservations/api/booking/domain/SlotSuggestionResolverTest.java`.
- **Cubre:** RF-8 (CA-8.1, CA-8.3, CA-8.5, CA-8.6), RF-10 (CA-10.4), RNF-1.
- **Verificación:** `./mvnw test -Dtest=BookingKeysTest,SlotSuggestionResolverTest`

## T5 — Entidad Booking ampliada, esquema y migración SQL Server
- [x] Completada

- **Archivos:**
  - Modificar `server/src/main/java/com/reservations/api/booking/domain/BookingStatus.java` (`isActive()`, `isTerminal()`; conservar `blocksDeactivation()`).
  - Modificar `server/src/main/java/com/reservations/api/booking/domain/Booking.java` (datos de cliente, marcas UTC, `expiresAt`, `occupancyKey`, `pendingEmailKey`, `@Version`, restricciones `@Check`/únicas, constructor de creación y transiciones `confirm`, `cancel`, `expire`, `reschedule`).
  - Crear `specs/002-booking-concurrency/sqlserver-migration.sql` (script manual e idempotente para BD SQL Server existente con la tabla `bookings` de 001: columnas, backfill, claves únicas, `CHECK` e índices de §2.1/§2.4 del plan).
  - Crear `server/src/test/java/com/reservations/api/booking/domain/BookingTest.java` (transiciones, claves, expiración acotada a `startAt`, historial de última reprogramación, inmutabilidad de datos de cliente).
  - Modificar `server/src/test/java/com/reservations/api/booking/repository/BookingRepositoryTest.java` y `server/src/test/java/com/reservations/api/resource/service/ResourceDeactivationConcurrencyTest.java` **solo para adaptar sus fixtures al nuevo constructor de `Booking`** y que compilen; los cambios de comportamiento de consultas se harán en T6/T13.
- **Cubre:** RF-2 (CA-2.1, CA-2.2, CA-2.3, CA-2.8, CA-2.9, CA-2.12, CA-2.14), RF-3, RF-4, RF-5, RF-6 (CA-6.2), RF-7 (CA-7.2), RF-10 (CA-10.1–CA-10.5), RF-12 (CA-12.4, CA-12.5), RNF-1, RNF-4.
- **Verificación:** `./mvnw test -Dtest=BookingTest,BookingRepositoryTest,ResourceDeactivationConcurrencyTest`

## T6 — Repositorio de reservas: consultas, bloqueos y restricciones en BD
- [x] Completada

- **Archivos:**
  - Modificar `server/src/main/java/com/reservations/api/booking/repository/BookingRepository.java`: proyección `findResourceIdById`, `findByIdForUpdate` (`PESSIMISTIC_WRITE`), consultas de solapamiento activo, listado por rango con orden `startAt asc, id asc`, búsqueda de `PENDING` por email, selección con lock de `PENDING` vencidos por recurso/email y `existsBlockingFuture` con `b.startAt > :now` estricto y javadoc actualizado.
  - Modificar `server/src/test/java/com/reservations/api/booking/repository/BookingRepositoryTest.java`: violaciones de `ux_bookings_occupancy_key`/`ux_bookings_pending_email_key`, permiso de duplicados terminales, `CHECK` de expiración/estado/claves, consultas de solapamiento y rango, orden estable, selección de vencidos, proyección/bloqueo y borde `startAt == now` (ya no bloquea).
- **Cubre:** RF-1 (CA-1.3, CA-1.4), RF-2 (CA-2.11, CA-2.14), RF-3, RF-4, RF-5, RF-6, RF-7 (CA-7.1, CA-7.4), RF-8 (CA-8.1, CA-8.3, CA-8.9), RF-9, RNF-1, RNF-5, RNF-11.
- **Verificación:** `./mvnw test -Dtest=BookingRepositoryTest`

## T7 — DTOs de entrada/salida y mapper de reservas
- [x] Completada

- **Archivos:**
  - Crear en `server/src/main/java/com/reservations/api/booking/api/dto/`: `CreateBookingRequest`, `ConfirmBookingRequest`, `CancelBookingRequest`, `RescheduleBookingRequest`, `BookingResponse`, `BookingMapper`, `AvailabilityResponse`, `SlotAvailabilityResponse` (records validados, `strip()` en constructor compacto, opcionales vacíos → `null`).
  - Crear en `server/src/test/java/com/reservations/api/booking/api/dto/`: `CreateBookingRequestValidationTest`, `ConfirmBookingRequestValidationTest`, `CancelBookingRequestValidationTest`, `RescheduleBookingRequestValidationTest`, `BookingMapperTest` (límites 100/101, 150/151, 30/31, 500/501, campos obligatorios, email inválido, `strip`, ausencia de campos extra en la salida).
- **Cubre:** RF-1 (CA-1.1, CA-1.5), RF-2 (CA-2.3, CA-2.9), RF-3, RF-5, RF-6, RF-7 (CA-7.2, CA-7.7), RF-10 (CA-10.3), RF-11 (CA-11.2), RNF-2, RNF-3, RNF-10.
- **Verificación:** `./mvnw test -Dtest=CreateBookingRequestValidationTest,ConfirmBookingRequestValidationTest,CancelBookingRequestValidationTest,RescheduleBookingRequestValidationTest,BookingMapperTest`

## T8 — Servicio de expiración perezosa en transacción propia
- [ ] Completada

- **Archivos:**
  - Crear `server/src/main/java/com/reservations/api/booking/service/PendingBookingExpirationService.java` (`REQUIRES_NEW`; `expireForResource(resourceId, now)` y `expireForEmail(emailNormalized, now)` con lock pesimista solo de `PENDING` vencidos; `expiresAt <= now`; conserva historial y libera claves).
  - Crear `server/src/test/java/com/reservations/api/booking/service/PendingBookingExpirationServiceTest.java` (`@SpringBootTest` con H2 real: expira por recurso/email, no expira `CONFIRMED`, persiste `EXPIRED` con `expiredAt`, libera claves, no bloquea filas vigentes).
- **Cubre:** RF-4 (CA-4.1, CA-4.2, CA-4.3, CA-4.6), RF-1 (CA-1.4), RF-7 (CA-7.4), RNF-1, RNF-4, RNF-7.
- **Verificación:** `./mvnw test -Dtest=PendingBookingExpirationServiceTest`

## T9 — BookingService: disponibilidad y listado por recurso
- [ ] Completada

- **Archivos:**
  - Crear `server/src/main/java/com/reservations/api/booking/service/BookingService.java` con constructor por inyección y locks pesimistas de recurso, y los casos de uso `availability` y `listByResource` según §3.3 del plan (reutilizando `BookingDateRules`, `SlotGenerator`, `PendingBookingExpirationService`, `SlotSuggestionResolver` cuando aplique; expiración perezosa antes de evaluar; rango en zona del recurso y turnos en UTC; disponibilidad excluye `startAt <= now` y nunca expone datos del ocupante).
  - Crear `server/src/test/java/com/reservations/api/booking/service/BookingServiceTest.java` con los tests unitarios/Mockito de `availability` y `listByResource` (rutas felices, recurso inexistente/inactivo, rango inválido, expiración perezosa previa, solapamientos, orden estable, lista vacía, sin datos del ocupante).
- **Cubre:** RF-1 (CA-1.1–CA-1.11), RF-4 (CA-4.2, CA-4.3), RF-7 (CA-7.1–CA-7.7), RF-9 (CA-9.1, CA-9.4, CA-9.5), RF-11, RNF-2, RNF-3, RNF-7, RNF-10.
- **Verificación:** `./mvnw test -Dtest=BookingServiceTest`

## T10 — BookingService: creación de bloqueo y sugerencia de turno
- [ ] Completada

- **Archivos:**
  - Modificar `server/src/main/java/com/reservations/api/booking/service/BookingService.java`: implementar `create(CreateBookingRequest)` con validación de turno (`BookingSlotMatcher`), ventana de 31 días, expiración por recurso y email, precedencia turno ocupado antes que límite por email, cálculo de sugerencia solo en conflicto por turno ocupado, `expiresAt = min(now + pendingExpiration, startAt)`, `saveAndFlush` y traducción de `DataIntegrityViolationException` por nombre de constraint (`ux_bookings_pending_email_key` → 409 límite; `ux_bookings_occupancy_key` → 409 turno sin sugerencia).
  - Modificar `server/src/test/java/com/reservations/api/booking/service/BookingServiceTest.java` con los casos de `create`: éxito, recurso inexistente/inactivo, turno fuera de grilla/margen/ventana/pasado/coincidente con `now`, límite por email, expiración acotada al inicio, sugerencia posterior más próxima y ausencia de sugerencia en recurso inactivo/límite/fallback, verificación de `saveAndFlush` y no creación en rechazos.
- **Cubre:** RF-2 (CA-2.1–CA-2.14), RF-4 (CA-4.2, CA-4.3), RF-8 (CA-8.1–CA-8.6, CA-8.9), RF-9 (CA-9.1–CA-9.6), RF-11, RF-12 (CA-12.4), RNF-1, RNF-4, RNF-7.
- **Verificación:** `./mvnw test -Dtest=BookingServiceTest`

## T11 — BookingService: confirmación y cancelación
- [ ] Completada

- **Archivos:**
  - Modificar `server/src/main/java/com/reservations/api/booking/service/BookingService.java`: implementar `confirm(bookingId, email)` y `cancel(bookingId, email)` según §3.3 (proyección `findResourceIdById` antes de expirar, lock recurso → lock reserva, email normalizado, precedencia de errores, expiración perezosa, idempotencia de `CONFIRMED`/`CANCELLED`, rechazo de vencido/turno iniciado, cancelación permitida con recurso inactivo, persistencia de `EXPIRED` en confirmación vencida).
  - Modificar `server/src/test/java/com/reservations/api/booking/service/BookingServiceTest.java` con casos de `confirm` y `cancel`: éxito, idempotencia, email distinto, recurso inexistente/inactivo, `PENDING` vigente/vencido/turno iniciado, `CANCELLED`/`EXPIRED`, cancelación de `PENDING`/`CONFIRMED`/inactivo, turno iniciado, verificación de expiración previa y de no modificar en rechazos.
- **Cubre:** RF-3 (CA-3.1–CA-3.6), RF-4 (CA-4.1–CA-4.6), RF-5 (CA-5.1–CA-5.7), RF-8 (CA-8.8), RF-9 (CA-9.4, CA-9.5), RF-10 (CA-10.2–CA-10.5), RF-11, RNF-1, RNF-7.
- **Verificación:** `./mvnw test -Dtest=BookingServiceTest`

## T12 — BookingService: reprogramación atómica
- [ ] Completada

- **Archivos:**
  - Modificar `server/src/main/java/com/reservations/api/booking/service/BookingService.java`: implementar `reschedule(bookingId, startAt, email)` con lock de recurso y reserva, validación de estado `CONFIRMED` y turno no iniciado, validación del nuevo turno con `BookingSlotMatcher` y ventana de 31 días, idempotencia al mismo turno, comprobación de solapamiento excluyendo la propia reserva, sugerencia solo en destino ocupado, actualización atómica de claves/turno/historial y traducción de violación de `ux_bookings_occupancy_key` con rollback de la original.
  - Modificar `server/src/test/java/com/reservations/api/booking/service/BookingServiceTest.java` con casos de `reschedule`: éxito, mismo turno, destino ocupado conserva original, email distinto, estado no `CONFIRMED`, turno actual ya iniciado, destino pasado/fuera de ventana/otro recurso/no generado, recurso inactivo, fallback de constraint y verificación de no cambios en errores.
- **Cubre:** RF-4 (CA-4.2, CA-4.3), RF-6 (CA-6.1–CA-6.10), RF-8 (CA-8.1–CA-8.6, CA-8.8), RF-9 (CA-9.1–CA-9.6), RF-10 (CA-10.2–CA-10.5), RF-11, RNF-1, RNF-4, RNF-7.
- **Verificación:** `./mvnw test -Dtest=BookingServiceTest`

## T13 — Desactivación de recursos coherente con la expiración perezosa
- [ ] Completada

- **Archivos:**
  - Modificar `server/src/main/java/com/reservations/api/resource/service/ResourceService.java`: inyectar `PendingBookingExpirationService` y, en `deactivate`, tras el lock y si el recurso está activo, invocar `expireForResource(id, now)` antes de `existsBlockingFuture` (que ya usa `startAt > now`).
  - Modificar `server/src/test/java/com/reservations/api/resource/service/ResourceServiceTest.java`: actualizar el constructor/fixtures y verificar el orden expirar → consultar futuras → desactivar, además de los casos existentes de 001 (recurso sin futuras, con futuras, ya inactivo, inexistente, borde `startAt == now`).
- **Cubre:** RF-4 (CA-4.2, CA-4.3, CA-4.5), RF-9 (CA-9.5), RNF-11.
- **Verificación:** `./mvnw test -Dtest=ResourceServiceTest,ResourceApiIntegrationTest`

## T14 — Controlador de reservas y endpoints REST
- [ ] Completada

- **Archivos:**
  - Crear `server/src/main/java/com/reservations/api/booking/api/BookingController.java` con los 6 endpoints de §5.1 (`GET /resources/{id}/availability`, `POST /bookings` con `Location`, `POST /bookings/{id}/confirm`, `POST /bookings/{id}/cancel`, `POST /bookings/{id}/reschedule`, `GET /resources/{id}/bookings`), delegando en `BookingService` y sin lógica de negocio.
  - Crear `server/src/test/java/com/reservations/api/booking/api/BookingControllerTest.java` (`@WebMvcTest`, `@MockitoBean BookingService`, `@Import(TimeConfig.class)`) con códigos 200/201/400/404/409, query params faltantes/inválidos, `Instant` mal formado, validaciones con campos, forma exacta de `BookingResponse`/`AvailabilityResponse`, `suggestedSlot` presente/ausente, compatibilidad `ApiError` de 001 y ausencia de datos del ocupante.
- **Cubre:** RF-1, RF-2, RF-3, RF-5, RF-6, RF-7 (contratos REST), RF-11 (CA-11.1–CA-11.5), RNF-3, RNF-10.
- **Verificación:** `./mvnw test -Dtest=BookingControllerTest,ResourceControllerTest`

## T15 — Integración del ciclo de vida completo de reservas
- [ ] Completada

- **Archivos:**
  - Crear `server/src/test/java/com/reservations/api/support/MutableClock.java` (reloj de test controlable, reutilizable por integración/concurrencia).
  - Crear `server/src/test/java/com/reservations/api/booking/api/BookingLifecycleIntegrationTest.java` (`@SpringBootTest` + `@AutoConfigureMockMvc`, H2 real, reloj mutable, limpieza en `@BeforeEach`) cubriendo disponibilidad, creación, confirmación antes/en/después del vencimiento y turno iniciado, expiración perezosa en todas las operaciones, cancelación idempotente y con recurso inactivo, reprogramación libre/ocupada atómica/errores, listado por rango con todos los estados (vencido como `EXPIRED`), límite por email y liberación, cap de expiración al inicio, configuración fijada al crear, desactivación con `PENDING` vencido/vigente/`CONFIRMED` futura y errores uniformes.
- **Cubre:** RF-1, RF-2, RF-3, RF-4, RF-5, RF-6, RF-7, RF-8, RF-9, RF-10, RF-11, RF-12 (flujo completo), RNF-2, RNF-4, RNF-6, RNF-7, RNF-10, RNF-11.
- **Verificación:** `./mvnw test -Dtest=BookingLifecycleIntegrationTest`

## T16 — Integración de la configuración de expiración
- [ ] Completada

- **Archivos:**
  - Crear `server/src/test/java/com/reservations/api/booking/api/BookingExpirationConfigIntegrationTest.java` (contextos con valor por defecto y `PT1M`, reloj mutable, verificación de vencimiento a 1 min/5 min, expiración fijada al crear sin recalcularse al cambiar propiedades, y contexto con `PT0S`/`PT-1M` que falla al arrancar).
- **Cubre:** RF-12 (CA-12.1–CA-12.6), RF-2 (CA-2.14), RF-4 (CA-4.1, CA-4.2), RNF-7, RNF-9.
- **Verificación:** `./mvnw test -Dtest=BookingExpirationConfigIntegrationTest`

## T17 — Integración de cambios de horario de verano
- [ ] Completada

- **Archivos:**
  - Crear `server/src/test/java/com/reservations/api/booking/api/BookingDstIntegrationTest.java` con recurso en `America/New_York` y fechas de cambio de horario: disponibilidad y creación en UTC, rechazo de hora local inexistente y aceptación solo de la primera ocurrencia de hora repetida, coherente con `SlotGenerator` y `BookingSlotMatcher`.
- **Cubre:** RF-1 (CA-1.1, CA-1.2, CA-1.9), RF-2 (CA-2.4, CA-2.5), RF-6 (CA-6.4), RF-9 (CA-9.1, CA-9.2, CA-9.3), RNF-2, RNF-6.
- **Verificación:** `./mvnw test -Dtest=BookingDstIntegrationTest`

## T18 — Concurrencia de reservas con hilos sincronizados
- [ ] Completada

- **Archivos:**
  - Crear `server/src/test/java/com/reservations/api/booking/service/BookingConcurrencyTest.java` (`@SpringBootTest`, sin `@Transactional`, `ExecutorService` + `CyclicBarrier` + `Future.get` con timeout acotado, limpieza de H2 y verificación de invariantes en transacción fresca; sin `Thread.sleep`). Escenarios de §8.6 del plan: (1) N creaciones simultáneas al mismo turno, (2) mismo email en turnos/recursos distintos, (3) creación vs confirmación vs reprogramación por el mismo turno, (4) dos reprogramaciones al mismo destino conservando la perdedora su original, (5) transiciones concurrentes sobre la misma reserva, (6) dos creaciones exitosas en turnos distintos del mismo recurso, (7) expiración en el borde vs creación/confirmación, (8) capacidad >1 sin dos ocupantes.
- **Cubre:** RF-2 (CA-2.6, CA-2.10, CA-2.11), RF-3, RF-4 (CA-4.1, CA-4.2), RF-5, RF-6 (CA-6.1, CA-6.9), RF-8 (CA-8.1–CA-8.9), RF-10 (CA-10.2), RNF-1, RNF-4, RNF-6.
- **Verificación:** `./mvnw test -Dtest=BookingConcurrencyTest`

## T19 — Concurrencia de desactivación con bloqueos vencidos y borde temporal
- [ ] Completada

- **Archivos:**
  - Modificar `server/src/test/java/com/reservations/api/resource/service/ResourceDeactivationConcurrencyTest.java`: añadir escenario con `PENDING` vencido que no bloquea la desactivación y queda `EXPIRED`, y borde `startAt == now` que no bloquea; conservar los escenarios existentes de desactivación concurrente y creación.
- **Cubre:** RF-4 (CA-4.5), RF-9 (CA-9.5), RNF-11, RNF-1, RNF-6.
- **Verificación:** `./mvnw test -Dtest=ResourceDeactivationConcurrencyTest`

## T20 — Prueba de rendimiento con 1.000 reservas
- [ ] Completada

- **Archivos:**
  - Crear `server/src/test/java/com/reservations/api/booking/service/BookingPerformanceTest.java` (`@Tag("performance")`, `@SpringBootTest`): siembra 1.000 reservas en un rango de 31 días, ejecuta tras calentamiento `availability` y `listByResource`, verifica consultas por rango sin N+1 y respuesta < 500 ms en el entorno local; si el umbral es sensible al ruido de CI, documentar la medición y dejar la prueba no bloqueante según §8.7 del plan.
- **Cubre:** RNF-5 (junto con RF-1, RF-7, RF-8).
- **Verificación:** `./mvnw test -Dtest=BookingPerformanceTest`

## Checklist de cierre final

Ejecutar y marcar antes de cerrar la spec 002:

- [ ] Suite completa del backend en verde: `cd server && ./mvnw test` (sin tests rojos ni omitidos inesperados).
- [ ] Revisión contra `docs/constitution.md`: fechas en UTC (`Instant`), colisiones siempre `409 Conflict`, operaciones críticas con `@Transactional` + bloqueo pesimista/`@Version` + restricción única en BD, DTOs `record` con `@Valid`, entidades JPA nunca expuestas, errores con formato único sin datos del ocupante, reservas nunca eliminadas físicamente, sin secretos ni `System.out.println`.
- [ ] `client/` intacto: sin archivos modificados ni nuevos (`git status`/`git diff --name-only -- client` vacío).
- [ ] Sin dependencias nuevas en `server/pom.xml` ni en `client/package.json`.
- [ ] `MEMORY.md` actualizado (≤50 líneas) con estado actual, decisiones de claves únicas/expiración perezosa/configuración y aprendizajes (H2/REQUIRES_NEW/relojes de test).
- [ ] Cobertura verificada contra `spec.md`: RF-1 a RF-12 y RNF-1 a RNF-11 implementados y probados; casos límite y criterios de finalización revisados.
- [ ] `sqlserver-migration.sql` revisado como migración manual para BD existente (no ejecutado por la app) y sin archivos fuera de la spec activa.
- [ ] Commits por tarea en Conventional Commits en inglés, con `git add` solo de archivos de la tarea; sin `git push`.
- [ ] `specs/002-booking-concurrency/tasks.md` marcado/actualizado con el estado de las tareas completadas.
