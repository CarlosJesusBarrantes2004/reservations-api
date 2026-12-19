# Constitución del Proyecto - Reservations API

Principios innegociables que toda especificación (`specs/`), plan y cambio de código debe respetar.

## 1. Cero dobles reservas (Concurrencia estricta)

Dos usuarios nunca pueden reservar el mismo recurso en horarios que se solapen. Toda operación de bloqueo temporal o confirmación debe ejecutarse dentro de `@Transactional`, protegida por bloqueo en base de datos (`@Version` optimista o `PESSIMISTIC_WRITE`) y restricción de integridad en SQL Server. Cualquier colisión responde siempre `409 Conflict`.

## 2. Integridad temporal en UTC

Todas las fechas y horas se almacenan, procesan y validan en UTC (`Instant` u `OffsetDateTime`) en el backend. La conversación a la zona horaria del usuario ocurre en el cliente (`client/`). Un horario pasado o con `fin <= inicio` siempre se rechaza con `400 Bad Request`.

## 3. Contratos REST claros y estables

Los endpoints siguen convenciones REST estándar con códigos HTTP correctos (`200`, `201`, `400`, `404`, `409`). Nunca se exponen entidades JPA directamente: toda entrada y salida usa DTOs inmutables (`record`) validados con `@Valid`. Todos los errores devueltos al frontend usan un **único formato JSON uniforme** (por ejemplo: `timestamp`, `status`, `code`, `message` y, cuando aplique, `errors` por campo) gestionado de forma centralizada con `@RestControllerAdvice` (o `ProblemDetail` estándar).

## 4. Trazabilidad y ciclo de vida explícito

Las reservas siguen transiciones válidas (por ejemplo: `PENDING` -> `CONFIRMED` / `CANCELLED` / `EXPIRED`). No se elimina físicamente las reservas canceladas o vencidas, se conserva el historial para auditoría y consultas.

## 5. Pruebas obligatorias para la lógica crítica

Toda funcionalidad del backend debe incluir tests automatizados (JUnit 5 / Mockito). La lógica de concurrencia y colisión de horarios no se da por terminada sin una prueba que simule peticiones simultáneas. Ninguna tarea se cierra con tests en rojo.

## 6. Alcance mínimo y sin secretos

Solo se implementa lo definido en la spec activa (nada de funcionalidades extra no pedidas). Las notificaciones iniciales se simulan mediante logs o interfaz desacoplada sin depender de servicios externos pagos. Prohibo hardcodear credenciales, tokens o contraseñas en el repositorio.
