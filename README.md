# Reservations API

Aplicación full stack para gestionar recursos reservables y sus reservas —clínicas, canchas, talleres, barberías o cualquier negocio con turnos— con una regla innegociable: **dos personas nunca pueden reservar el mismo recurso en horarios que se solapen**.

El repositorio incluye una API REST transaccional en Spring Boot y un cliente web en React que consume esa API sin duplicar reglas de negocio.

## Qué resuelve

- **Administración de recursos:** alta, consulta, listado y desactivación de recursos con horario semanal, zona horaria, duración de turno y margen entre turnos.
- **Disponibilidad y reservas:** consulta de turnos libres/ocupados, creación de bloqueos temporales `PENDING`, confirmación, cancelación y reprogramación.
- **Concurrencia estricta:** garantía de exclusividad ante solicitudes simultáneas, respaldada por transacciones, bloqueos en base de datos y restricciones de integridad.
- **Ciclo de vida auditable:** historial inmutable de eventos por reserva y notificaciones desacopladas que nunca exponen datos personales.
- **Interfaz completa:** gestión de recursos, disponibilidad, reservas, acciones de ciclo de vida e historial, con estados de carga, vacío, error y reintento.

## Stack técnico

| Capa | Tecnología |
| --- | --- |
| Backend | Java 21, Spring Boot 4.2, Spring Web MVC, Spring Data JPA, Bean Validation, Maven |
| Base de datos | SQL Server 2022 (H2 exclusivamente en tests) |
| Frontend | React 19, TypeScript, Vite, React Router |
| Pruebas | JUnit 5, Mockito, Vitest, Testing Library |
| Entorno local | Docker Compose |

## Decisiones técnicas clave

- **Tiempo en UTC y reglas de DST:** todas las fechas y horas se almacenan, procesan y validan en UTC (`Instant`/`OffsetDateTime`), con `hibernate.jdbc.time_zone=UTC`. Cada recurso define su propia zona horaria (`ZoneId`); los turnos se generan en hora local del recurso y se exponen en UTC. Las horas locales inexistentes por cambio de horario de verano se omiten y, si una hora se repite, solo la primera ocurrencia es reservable. El cliente convierte y muestra en la zona del recurso o indica explícitamente UTC cuando no hay contexto.
- **Concurrencia optimista y pesimista:** las operaciones críticas son `@Transactional`, toman bloqueos pesimistas (`PESSIMISTIC_WRITE`) siguiendo un orden estable recurso → reserva y usan `@Version` para concurrencia optimista. Además, SQL Server impone claves únicas (`occupancy_key`, `pending_email_key`) y restricciones `CHECK` como última línea de defensa. Los conflictos responden siempre `409 Conflict`.
- **Conflicto con turno sugerido (`suggestedSlot`):** cuando un turno está ocupado, la respuesta `409` puede incluir el próximo turno disponible del mismo día local como sugerencia informativa, siempre en UTC. El frontend lo traduce a la hora local del recurso, lo identifica como no garantizado y permite precargarlo sin enviarlo automáticamente. Nunca se revela quién ocupa el turno.
- **Ciclo de vida y expiración perezosa:** las reservas pasan por `PENDING`, `CONFIRMED`, `CANCELLED` o `EXPIRED`. Los bloqueos `PENDING` vencen a los 5 minutos (configurable con `BOOKING_PENDING_EXPIRATION`) y la expiración se resuelve de forma perezosa y atómica en una transacción `REQUIRES_NEW`. Ninguna reserva se elimina físicamente.
- **Historial inmutable (`booking_events`):** entidad `@Immutable` append-only con eventos `CREATED`, `CONFIRMED`, `CANCELLED`, `RESCHEDULED` y `EXPIRED`, marcas de tiempo UTC, estados origen/destino y turnos anterior/nuevo cuando aplica. Cada transición efectiva registra su evento en la misma transacción; las notificaciones se disparan solo tras el commit (`AFTER_COMMIT`), aislando fallos del puerto de notificación y sin incluir datos personales en logs ni historial.
- **Errores uniformes y contratos estables:** un `@RestControllerAdvice` centraliza todas las respuestas de error con un único formato JSON (`timestamp`, `status`, `code`, `message` y, cuando aplica, `errors` y `suggestedSlot`). Los endpoints usan DTOs inmutables (`record`) validados con `@Valid`; las entidades JPA nunca se exponen directamente.
- **Cobertura de pruebas:** 411 pruebas en el backend (unitarias, de integración HTTP y de concurrencia real con hilos sincronizados) y 163 pruebas en el frontend (19 archivos con Vitest y Testing Library, con red simulada y sin esperas reales), además de compilación de tipos y lint.

## Cómo levantarlo en local

### Requisitos

- Docker con Docker Compose
- Java 21
- Node.js `^20.19.0` o `>=22.12.0` y npm

### 1. Configurar variables de entorno

Copia el archivo de ejemplo y define una contraseña local fuerte para SQL Server (mayúsculas, minúsculas, números y símbolos; mínimo 8 caracteres):

```bash
cp .env.example .env
# Edita .env y cambia DB_PASSWORD por una contraseña local segura
```

> `.env` está ignorado por Git. No versiones credenciales reales.

### 2. Levantar SQL Server con Docker Compose

```bash
set -a
source .env
set +a

docker compose up -d
```

Espera a que el servicio esté sano (`docker compose ps`). La primera vez, crea manualmente la base de datos `reservations` (Hibernate crea/actualiza las tablas, pero no crea la base):

```bash
docker compose exec sqlserver /opt/mssql-tools18/bin/sqlcmd \
  -S localhost -U "$DB_USERNAME" -P "$DB_PASSWORD" -C \
  -Q "IF DB_ID('reservations') IS NULL CREATE DATABASE reservations;"
```

### 3. Arrancar el backend

Con las variables de entorno ya cargadas en la terminal (`source .env`), ejecuta:

```bash
cd server
./mvnw spring-boot:run
```

La API queda disponible en `http://localhost:8080`. `DB_URL` por defecto apunta a `jdbc:sqlserver://localhost:1433;databaseName=reservations;encrypt=true;trustServerCertificate=true`.

> Alternativa en una sola línea:
> ```bash
> DB_USERNAME=sa DB_PASSWORD='tu_password_local' ./mvnw spring-boot:run
> ```

### 4. Arrancar el frontend

En otra terminal:

```bash
cd client
npm install
npm run dev
```

Vite expone la aplicación (normalmente en `http://localhost:5173`) y redirige las peticiones `/api` hacia `http://localhost:8080`. Para apuntar a otro backend, define `VITE_API_BASE_URL` en el entorno o en `client/.env.local` (nunca incluyas secretos en variables `VITE_*`).

## Cómo correr las pruebas

Backend (JUnit 5 + Mockito, H2 en tests):

```bash
cd server
./mvnw test
```

Frontend (Vitest + Testing Library), además de lint y build:

```bash
cd client
npm test
npm run lint
npm run build
```

## Estructura del repositorio

```text
.
├── server/                 # API REST Spring Boot (Java 21, SQL Server)
│   └── src/main/java/com/reservations/api/
│       ├── resource/       # Recursos, horarios y generación de turnos
│       ├── booking/        # Reservas, concurrencia, historial y notificaciones
│       └── shared/         # Errores uniformes, configuración y utilidades
├── client/                 # SPA React + TypeScript + Vite
│   └── src/
│       ├── features/       # resources/ y bookings/
│       └── shared/         # Cliente HTTP, hooks y componentes compartidos
├── docs/                   # Constitución del proyecto y principios
├── specs/                  # Especificaciones SDD (001–004): spec, plan y tasks
├── docker-compose.yml      # SQL Server 2022 local con volumen persistente
├── .env.example            # Variables de entorno de ejemplo
└── README.md
```

Las especificaciones en `specs/` documentan el alcance funcional y técnico de cada iteración: administración de recursos, reservas con concurrencia estricta, historial de ciclo de vida y cliente web.
