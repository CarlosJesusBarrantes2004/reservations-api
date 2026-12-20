# MEMORY.md - Reservations API

Memoria del proyecto entre sesiones. Máximo ~50 líneas: resume o elimina lo que ya no aporte.

## Estado actual

Monorepo inicializado (`client/` con React + TypeScript + Vite y `server/` con Java 21 + Spring Boot + Maven + SQL Server). Estructura SDD creada (`AGENTS.md`, `MEMORY.md`, `docs/`, `specs/`).

Spec 001 (`spec.md`, `plan.md`, `tasks.md`) aprobada. **T1–T7 completadas:** paquete base `com.reservations.api`, H2 solo en tests, datasource SQL Server por variables de entorno y `hibernate.jdbc.time_zone=UTC`; `SlotGenerator` puro con `ScheduleWindow`, `Slot` y tests (DST incluido); `shared/error` y `TimeConfig` con `Clock`; dominio `Resource`/`Booking` mínimo, repositorios (`findByIdForUpdate` pesimista, `existsBlockingFuture`) y tests H2; `ResourceNameNormalizer`, DTOs `record`, `ResourceMapper` y validadores con 17 tests; `ResourceService` (crear/listar/consultar/desactivar/reactivar, `@Transactional`, bloqueo pesimista, captura de `DataIntegrityViolationException`, CA-5.4) con 16 tests Mockito; `ResourceCreationConcurrencyTest` (`@SpringBootTest`, dos altas simultáneas `"Cancha 1"`/`"cancha 1"`: exactamente un éxito, un 409 y un único registro); `GlobalExceptionHandler` (mapeo §3.4 con `Clock`, path, errores de Jackson 3), `ResourceController` (5 endpoints, `201` + `Location`) y `ResourceControllerTest` (15 tests `@WebMvcTest` + `@MockitoBean`); `ResourceDeactivationConcurrencyTest` (20 iteraciones desactivación vs. alta de reserva con bloqueo del recurso, invariante inactivo-sin-reservas y dos desactivaciones simultáneas idempotentes); `ResourceApiIntegrationTest` (`@SpringBootTest` + `@AutoConfigureMockMvc`, flujo completo crear → consultar → listar → desactivar → listar → reactivar → listar). Siguiente: checklist de cierre de la spec 001.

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
- Comparar marcas de tiempo entre respuesta en memoria y valor releído de BD truncando a `ChronoUnit.MICROS` (H2/SQL Server no conservan nanosegundos).

## Próximos pasos

- Completar checklist de cierre de la spec 001: suite completa `cd server && ./mvnw test`, revisión final contra `docs/constitution.md` y verificar que `client/` no se modificó.
