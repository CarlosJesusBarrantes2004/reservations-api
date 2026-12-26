# MEMORY.md - Reservations API

Memoria del proyecto entre sesiones. Máximo ~50 líneas: resume o elimina lo que ya no aporte.

## Estado actual

Monorepo inicializado (`client/` con React + TypeScript + Vite y `server/` con Java 21 + Spring Boot + Maven + SQL Server). Estructura SDD creada (`AGENTS.md`, `MEMORY.md`, `docs/`, `specs/`).

Spec 001 (`specs/001-resources-management/`) **completada (T1–T11 + checklist de cierre)**: backend de recursos con dominio `Resource`/`Booking` mínimo, `SlotGenerator` puro (DST incluido), `ResourceService` transaccional con bloqueo pesimista, `ResourceController` + `GlobalExceptionHandler` uniforme, DTOs `record`/validadores, H2 solo en tests y SQL Server por variables de entorno con `jdbc.time_zone=UTC`. **Suite completa en verde: 78 tests** (`cd server && ./mvnw test`). `client/` sin cambios.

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

- Spec 002 en progreso: T1–T9 completadas. T3 añadió `BookingDateRules` (rango común con disponibilidad/listado/reprogramación: hasta 30 días de diferencia; ventana de 31 días locales con hoy como día 1), `BookingSlotMatcher` (delega en `SlotGenerator`, por lo que hereda grilla, margen y DST) y `BookingEmailNormalizer` (`strip` + minúsculas con `Locale.ROOT`, sin colapsar espacios internos; componente inyectable que rechaza null/blank). T4 añadió `BookingKeys` (`occupancyKey` = `resourceId|Instant` UTC, `terminalKey` = `#id`) y `SlotSuggestionResolver` puro (turnos del día local con `SlotGenerator.generate(true, ...)`, solo inicios estrictamente posteriores al turno en conflicto y a `now`, descarta solapes `[inicio, fin)` y devuelve el primero o `Optional.empty()`). T5 amplió `Booking` (datos de cliente, marcas UTC, `expiresAt` acotado a `startAt` en el constructor, claves únicas `occupancyKey`/`pendingEmailKey`, `@Version`, restricciones `@Check`/únicas e índices), `BookingStatus` (`isActive`/`isTerminal`) y creó `sqlserver-migration.sql` manual idempotente; transiciones de dominio asumen estado validado por servicio y las terminales usan `#id` en ambas claves. T6 añadió a `BookingRepository`: `findResourceIdById`, `findByIdForUpdate`, `findOverlappingByResource` (orden `startAt asc, id asc`), `existsOverlappingByResource`/`...ExcludingId` con intervalos `[inicio, fin)`, `existsByEmailNormalizedAndStatus`, `findExpiredPendingByResourceForUpdate`/`...ByEmailForUpdate` (`expiresAt <= now`, PENDING fijo en JPQL) y `existsBlockingFuture` con `startAt > now` estricto. T7 creó DTOs `record` en `booking/api/dto/` (requests con `strip`, opcionales vacíos→`null`, email sin normalizar; `BookingResponse` exacto sin `updatedAt`/`resourceId`; `AvailabilityResponse`/`SlotAvailabilityResponse` sin datos de ocupante) y `BookingMapper.toResponse` estático. T8 creó `PendingBookingExpirationService` (`@Transactional(REQUIRES_NEW)`) con `expireForResource`/`expireForEmail` usando los selectores con lock de `PENDING` vencidos (`expiresAt <= now`); expirar conserva la fila/historial y libera claves, y el commit independiente se verificó con `TransactionTemplate` + `setRollbackOnly`. T9 creó `BookingService` con constructor `(ResourceRepository, BookingRepository, PendingBookingExpirationService, Clock)` y `@Transactional` en `availability`/`listByResource`: lock de recurso (404), inactivo 409 solo en disponibilidad, rango validado antes de expirar, ventana local `[from 00:00, to+1d 00:00)` en zona del recurso, expiración perezosa previa, disponibilidad con `SlotGenerator` excluyendo `startAt <= now` y solapes `[inicio,fin)` solo contra `PENDING`/`CONFIRMED`, listado con todos los estados vía `findOverlappingByResource` + `BookingMapper`; `BookingServiceTest` con 16 casos Mockito. Siguiente: T10 (creación de bloqueo y sugerencia).

## Próximos pasos

- Implementar spec 002 tarea a tarea reutilizando `ResourceRepository.findByIdForUpdate` y `BookingRepository.existsBlockingFuture`.
