# MEMORY.md - Reservations API

Memoria del proyecto entre sesiones. Máximo ~50 líneas: resume o elimina lo que ya no aporte.

## Estado actual

Monorepo inicializado (`client/` con React + TypeScript + Vite y `server/` con Java 21 + Spring Boot + Maven + SQL Server). Estructura SDD creada (`AGENTS.md`, `MEMORY.md`, `docs/`, `specs/`). Sin lógica de negocio aún.

Spec `specs/001-resources-management/spec.md` redactada y aprobada (alta, listado, consulta, desactivación y reactivación de recursos reservables). Falta `plan.md` e implementación.

## Decisiones (y por qué)

- **Monorepo (`client/` + `server/`):** OpenCode trabaja desde la raíz compartiendo specs y contratos JSON entre backend y frontend.
- **SQL Server en lugar de SQLite:** necesario para demostrar concurrencia real (transacciones, `@Version` / `PESSIMISTIC_WRITE` y restricciones únicas).
- **Java 21 LTS:** estándar compatible para despliegues y entrevistas.
- **Sin Docker por ahora:** priorizar terminar rápido el MVP con concurrencia real y tests en verde.
- **Recursos (spec 001):** nombre único global sin distinguir mayúsculas (409), tipo como lista cerrada (cancha/consultorio/barbero/taller/otro), una sola franja horaria por día y zona horaria por recurso. Se evita edición y excepciones de horario para acotar el alcance.
- **Desactivación bloqueada por reservas futuras PENDING/CONFIRMED (409)** en lugar de cancelarlas o permitir reservas huérfanas: mantiene la coherencia entre recurso y reservas sin efectos automáticos destructivos.
- **Duración fija + margen no reservable por recurso:** modela el tiempo real de limpieza/transición sin introducir múltiples duraciones por recurso.

## Aprendizajes y errores a evitar

- (vacío por ahora)

## Próximos pasos

- Escribir `specs/001-resources-management/plan.md` (stack, entidades, endpoints, estrategia de unicidad normalizada y concurrencia).
- Implementar spec 001 con tests y `./mvnw test` en verde.
