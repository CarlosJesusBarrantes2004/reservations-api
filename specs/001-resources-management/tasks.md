# Tareas de implementación 001 — Administración de recursos reservables

> Derivado de `specs/001-resources-management/plan.md` (orden de §8). Solo backend (`server/`). Cada tarea se ejecuta en orden y no se cierra con tests en rojo.

## Tareas

- [x] **T1 — Configuración base, paquete `com.reservations.api` y H2 de tests**
  - **Archivos:**
    - Modificar `server/pom.xml` (añadir dependencia `com.h2database:h2` en scope `test`, sin más cambios).
    - Modificar `server/src/main/resources/application.yaml` (datasource SQL Server por variables de entorno, `ddl-auto: update`, `hibernate.jdbc.time_zone: UTC`, sin credenciales por defecto).
    - Crear `server/src/test/resources/application.yaml` (H2 en memoria `MODE=MSSQLServer`, `LOCK_TIMEOUT=10000`, `ddl-auto: create-drop`, `jdbc.time_zone: UTC`).
    - Mover `server/src/main/java/com/reservations/reservations/ReservationsApiApplication.java` → `server/src/main/java/com/reservations/api/ReservationsApiApplication.java` (cambio de paquete D-1).
    - Mover `server/src/test/java/com/reservations/reservations/ReservationsApiApplicationTests.java` → `server/src/test/java/com/reservations/api/ReservationsApiApplicationTests.java`.
  - **Cubre:** RNF-2, RNF-4, RNF-7; D-1; constitución §6 (sin secretos).
  - **Verificación:** `cd server && ./mvnw test -Dtest=ReservationsApiApplicationTests` y `cd server && ./mvnw -q -DskipTests compile`.

- [x] **T2 — `SlotGenerator` puro y pruebas unitarias**
  - **Archivos:**
    - Crear `server/src/main/java/com/reservations/api/resource/domain/ScheduleWindow.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/domain/Slot.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/domain/SlotGenerator.java`.
    - Crear `server/src/test/java/com/reservations/api/resource/domain/SlotGeneratorTest.java`.
  - **Cubre:** RF-3 (CA-3.1, CA-3.4), RF-4 (CA-4.3–CA-4.5), RF-5 (CA-5.3, CA-5.4), RF-6 (CA-6.1–CA-6.4), RNF-2, RNF-7.
  - **Verificación:** `cd server && ./mvnw test -Dtest=SlotGeneratorTest`.

- [x] **T3 — Base de errores en `shared/` y reloj inyectable**
  - **Archivos:**
    - Crear `server/src/main/java/com/reservations/api/shared/error/ErrorCode.java`.
    - Crear `server/src/main/java/com/reservations/api/shared/error/ApiError.java`.
    - Crear `server/src/main/java/com/reservations/api/shared/error/FieldViolation.java`.
    - Crear `server/src/main/java/com/reservations/api/shared/error/ApiException.java`.
    - Crear `server/src/main/java/com/reservations/api/shared/config/TimeConfig.java` (bean `Clock.systemUTC()`).
  - **Cubre:** RF-11 (base de códigos y formato), RNF-2, RNF-3, RNF-8; D-12, D-14, D-16.
  - **Verificación:** `cd server && ./mvnw -q -DskipTests compile`.

- [x] **T4 — Dominio `resource/` y `booking/` mínimo**
  - **Archivos:**
    - Crear `server/src/main/java/com/reservations/api/resource/domain/ResourceType.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/domain/Resource.java` (agregado JPA, `@Version`, horarios, marcas UTC y métodos `deactivate`/`activate`).
    - Crear `server/src/main/java/com/reservations/api/resource/domain/DuplicateResourceNameException.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/domain/InvalidScheduleException.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/domain/ResourceHasFutureBookingsException.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/domain/ResourceNotFoundException.java`.
    - Crear `server/src/main/java/com/reservations/api/booking/domain/BookingStatus.java`.
    - Crear `server/src/main/java/com/reservations/api/booking/domain/Booking.java`.
  - **Cubre:** RF-1, RF-2 (CA-2.4, CA-2.6), RF-3, RF-4, RF-5, RF-9 (CA-9.2–CA-9.5), RF-10, RF-12, RNF-2, RNF-4, RNF-10; D-2, D-3, D-5, D-6, D-7, D-10.
  - **Verificación:** `cd server && ./mvnw -q -DskipTests compile`.

- [x] **T5 — Repositorios y persistencia con H2**
  - **Archivos:**
    - Crear `server/src/main/java/com/reservations/api/resource/repository/ResourceRepository.java` (consultas por nombre normalizado, listados ordenados y `findByIdForUpdate` con `@Lock(PESSIMISTIC_WRITE)`).
    - Crear `server/src/main/java/com/reservations/api/booking/repository/BookingRepository.java` (`existsBlockingFuture` con `startAt >= :now` y estados `PENDING`/`CONFIRMED`; documentar contrato de bloqueo para futuras reservas).
    - Crear `server/src/test/java/com/reservations/api/resource/repository/ResourceRepositoryTest.java`.
    - Crear `server/src/test/java/com/reservations/api/booking/repository/BookingRepositoryTest.java` (verifica `existsBlockingFuture`: futuras `PENDING`/`CONFIRMED`, borde `startAt == now`, ignora `CANCELLED`/`EXPIRED` y pasadas).
  - **Cubre:** RF-2 (CA-2.6), RF-3 (CA-3.2, CA-3.5), RF-7, RF-9 (CA-9.2–CA-9.4), RNF-1, RNF-5, RNF-6, RNF-7, RNF-10; D-4, D-9.
  - **Verificación:** `cd server && ./mvnw test -Dtest=ResourceRepositoryTest,BookingRepositoryTest`.

- [x] **T6 — Normalizador de nombre, DTOs, validadores y test de validación**
  - **Archivos:**
    - Crear `server/src/main/java/com/reservations/api/resource/service/ResourceNameNormalizer.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/dto/CreateResourceRequest.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/dto/ScheduleWindowRequest.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/dto/ResourceResponse.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/dto/ScheduleWindowResponse.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/dto/ResourceSummaryResponse.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/dto/ResourceMapper.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/validation/ValidTimeZone.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/validation/TimeZoneValidator.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/validation/ClosingAfterOpening.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/validation/ClosingAfterOpeningValidator.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/validation/UniqueDays.java`.
    - Crear `server/src/main/java/com/reservations/api/resource/api/validation/UniqueDaysValidator.java`.
    - Crear `server/src/test/java/com/reservations/api/resource/api/dto/CreateResourceRequestValidationTest.java`.
  - **Cubre:** RF-1 (CA-1.2–CA-1.4), RF-2 (CA-2.1–CA-2.5), RF-3 (CA-3.2, CA-3.3, CA-3.5), RF-4 (CA-4.1, CA-4.2), RF-5 (CA-5.1, CA-5.2), RF-8, RF-11, RNF-4, RNF-8.
  - **Verificación:** `cd server && ./mvnw test -Dtest=CreateResourceRequestValidationTest`.

- [x] **T7 — `ResourceService` y pruebas unitarias con Mockito**
  - **Archivos:**
    - Crear `server/src/main/java/com/reservations/api/resource/service/ResourceService.java` (casos de uso `@Transactional`: crear, listar, consultar, desactivar y reactivar; inyección por constructor; bloqueo pesimista en desactivación/reactivación; captura de `DataIntegrityViolationException` en alta).
    - Crear `server/src/test/java/com/reservations/api/resource/service/ResourceServiceTest.java`.
  - **Cubre:** RF-1–RF-12 (casos de uso, validación de negocio de CA-5.4, reglas de desactivación/reactivación, idempotencia y marcas de tiempo), RNF-1, RNF-2, RNF-4, RNF-5; D-12, D-14.
  - **Verificación:** `cd server && ./mvnw test -Dtest=ResourceServiceTest`.

- [ ] **T8 — Prueba de alta concurrente con nombre duplicado**
  - **Archivos:**
    - Crear `server/src/test/java/com/reservations/api/resource/service/ResourceCreationConcurrencyTest.java` (`@SpringBootTest`, dos hilos con nombres `"Cancha 1"` / `"cancha 1"`; exactamente un éxito y un `DuplicateResourceNameException`; un único registro en BD).
  - **Cubre:** RF-2 (CA-2.6), RF-11 (CA-11.4), RNF-5, RNF-7; constitución §1 y §5.
  - **Verificación:** `cd server && ./mvnw test -Dtest=ResourceCreationConcurrencyTest`.

- [ ] **T9 — Manejo global de errores y `ResourceController`**
  - **Archivos:**
    - Crear `server/src/main/java/com/reservations/api/shared/error/GlobalExceptionHandler.java` (`@RestControllerAdvice` con el mapeo completo de §3.4).
    - Crear `server/src/main/java/com/reservations/api/resource/api/ResourceController.java` (5 endpoints de §3.1, delegación en `ResourceService`, `201` + `Location` en alta).
    - Crear `server/src/test/java/com/reservations/api/resource/api/ResourceControllerTest.java` (`@WebMvcTest` + `@MockitoBean ResourceService`).
  - **Cubre:** RF-1, RF-7, RF-8, RF-9, RF-10, RF-11 (CA-11.1–CA-11.4), RNF-1 (mapeo de `RESOURCE_BUSY`), RNF-3, RNF-8; D-8, D-16.
  - **Verificación:** `cd server && ./mvnw test -Dtest=ResourceControllerTest`.

- [ ] **T10 — Prueba de concurrencia de desactivación**
  - **Archivos:**
    - Crear `server/src/test/java/com/reservations/api/resource/service/ResourceDeactivationConcurrencyTest.java` (`@SpringBootTest` sin `@Transactional` en el test; hilos con `CyclicBarrier`; servicio y repositorios reales; invariante: nunca recurso inactivo con reserva futura `PENDING`/`CONFIRMED`; dos desactivaciones simultáneas idempotentes).
  - **Cubre:** RF-9 (CA-9.2, CA-9.3, CA-9.5), RNF-1, RNF-7; constitución §1 y §5.
  - **Verificación:** `cd server && ./mvnw test -Dtest=ResourceDeactivationConcurrencyTest`.

- [ ] **T11 — Prueba de integración de la API**
  - **Archivos:**
    - Crear `server/src/test/java/com/reservations/api/resource/api/ResourceApiIntegrationTest.java` (`@SpringBootTest` + `@AutoConfigureMockMvc`; flujo crear → consultar → listar → desactivar → listar por defecto → listar con `includeInactive=true` → reactivar → listar).
  - **Cubre:** RF-1, RF-7, RF-8, RF-9, RF-10, RF-12 de punta a punta, RNF-2, RNF-4, RNF-7.
  - **Verificación:** `cd server && ./mvnw test -Dtest=ResourceApiIntegrationTest`.

## Checklist de cierre

- [ ] Suite completa del backend en verde: `cd server && ./mvnw test` (RNF-7, constitución §5).
- [ ] Revisión final contra `docs/constitution.md` §1–§6: UTC, `409 Conflict` en colisiones/duplicados, DTOs `record` validados, errores uniformes, trazabilidad de reservas sin borrado físico, tests de concurrencia y ausencia de secretos.
- [ ] Verificar que no hay credenciales hardcodeadas ni datos sensibles en el repositorio y que no se modificó `client/`.
- [ ] Actualizar `MEMORY.md` con estado actual, decisiones relevantes, aprendizajes/errores a evitar y próximos pasos (máximo ~50 líneas, sin datos sensibles).
