# MEMORY.md - Reservations API

Memoria del proyecto entre sesiones. Máximo ~50 líneas: resume o elimina lo que ya no aporte.

## Estado actual

Monorepo inicializado (`client/` con React + TypeScript + Vite y `server/` con Java 21 + Spring Boot + Maven + SQL Server). Estructura SDD creada (`AGENTS.md`, `MEMORY.md`, `docs/`, `specs/`).

Spec 001 (`spec.md`, `plan.md`, `tasks.md`) aprobada. **T1–T5 completadas:** paquete base `com.reservations.api`, H2 solo en tests (`MODE=MSSQLServer`, `LOCK_TIMEOUT=10000`), datasource SQL Server por variables de entorno y `hibernate.jdbc.time_zone=UTC`; `SlotGenerator` puro con `ScheduleWindow`, `Slot` y tests (DST incluido); `shared/error` (`ErrorCode`, `ApiError`, `FieldViolation`, `ApiException`) y `TimeConfig` con bean `Clock.systemUTC()`; dominio `Resource` (UUID, `@Version`, horarios, marcas UTC, `deactivate`/`activate`), `ResourceType`, excepciones de dominio y `Booking`/`BookingStatus` mínimo; `ResourceRepository` (búsqueda normalizada, listados ordenados, `findByIdForUpdate` con bloqueo pesimista y timeout) y `BookingRepository.existsBlockingFuture`, con tests de persistencia en H2 (unicidad, checks, colección de horarios y borde `startAt == now`). Siguiente: T6 (normalizador, DTOs, validadores y test de validación).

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

## Próximos pasos

- Continuar spec 001 según `specs/001-resources-management/tasks.md` desde T6: normalizador/DTOs/validadores, servicio, controller/errores, tests de concurrencia y cierre.
