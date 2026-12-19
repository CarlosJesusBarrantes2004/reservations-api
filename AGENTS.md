# AGENTS.md - Reservations API

Monorepo para getsionar reservas y turnos (clínicas, canchas, talleres, barberías) con control estricto de concurrencia: dos usuarios nunca pueden reservar el mismo recurso en el mismo horario.

## Stack y estructura

- `server/`: Java 21, Spring Boot, Maven, Spring Data JPA, Validation, SQL Server, JUnit 5 y Mockito. Organizado por dominio (`booking`, `resource`, `shared`).
- `client/`: React, TypeScript, Vite. Organizado por features (`src/features/<modulo>`) y `src/shared/`.
- `docs/constitution.md`: Principios innegociables. `specs/NNN-*/`: especificaciones SDD activas.

## Comandos

- Backend (test/compilar): `cd server && ./mvnw test`
- Backend (arrancar): `cd server && ./mvnw spring-boot:run`
- Frontend (dev/build): `cd client && npm run dev` | `cd client && npm run build`

## Convenciones y patrones

- **Idioma:** código, nombres de clases/variables, endpoints y commits en inglés; interfaz de usuario y documentación (`docs/`, `specs/`, `MEMORY.md`) en español.
- **Backend:** arquitectura en capas (`Controller -> Service -> Repository`). DTOs inmutables con Java `record`. Inyección de dependencias por constructor (sin `@Autowired` en campos). Manejo global de errores con `@RestControllerAdvice`.
- **Frontend:** componentes funcionales tipados; lógica de llamadas HTTP aislada en `api/` dentro de cada feature, nunca mezclada en la vista.
- **Commits:** Conventional Commits en inglés (`feat:`, `fix:`, `test:`, `docs:`, `chore:`). Al completar una tarea de `tasks.md` con su verificación en verde, revisa `git status`, haz `git add` **solo de los archivos de esa tarea** (incluido `tasks.md` y `MEMORY.md` si se actualizaron) y ejecuta `git commit`. No hagas `git push` salvo que el usuario lo pida.

## Reglas de dominio (trampas conocidas)

- **Fechas y zonas horarias:** trabajar siempre en UTC con `Instant` o `OffsetDateTime` en el backend (nunca `LocalDateTime` ambiguo para citas reales).
- **Concurrencia:** toda creación o bloqueo de reserva debe ejecutarse dentro de `@Transactional` con control de bloqueo (`@Version` optimista o `PESSIMISTIC_WRITE`) y restricción única en BD. Si hay colisión de horario, responder siempre `409 Conflict`.

## Memoria

- Al empezar, lee `MEMORY.md` para conocer el estado actual del proyecto y las decisiones tomadas.
- Al terminar cada tarea, actualízalo: estado actual, decisiones importantes (con su por qué) y errores a evitar.
- Mantenlo breve (máximo ~50 líneas): resume o elimina lo que ya no aporte.
- Si algo se convierte en una regla permanente, propón moverlo a `AGENTS.md` en lugar de dejarlo en la memoria.
- No guardes nunca datos sensibles (claves, tokens, contraseñas ni datos personales).

## Reglas

- Lee `docs/constitution.md` y la spec activa (`specs/NNN-*/`) antes de tocar el código.

## Límites

- ✅ **Siempre:** actualizar `MEMORY.md` al terminar cada tarea, respetar las reglas de concurrencia/UTC, escribir tests antes o junto al cambio y ejecutar `./mvnw test` antes de dar por cerrada una tarea del backend y hacer el commit correspondiente cuando quede en verde.
- ⚠️ **Pregunta antes:** añadir dependencias nuevas (Maven o npm), cambiar el esquema de BD o crear archivos fuera de la spec activa.
- 🚫 **Nunca:** usar `System.out.println`, exponer entidades JPA directamente en endpoints, hardcodear credenciales o avanzar con tests en rojo.
