---
name: SDD Reservations API
description: Flujo Spec-Driven Development (SDD) para Reservations API. Usar para crear o actualizar spec.md, plan.md y tasks.md, implementar una única tarea Tn con tests primero y validar una especificación completa respetando docs/constitution.md, AGENTS.md y MEMORY.md.
---

# SDD en Reservations API

## Propósito

Guiar el desarrollo de Reservations API mediante especificaciones aprobadas antes de escribir código. Cada fase produce un artefacto en `specs/NNN-nombre/` y termina con una puerta de aprobación explícita del usuario.

## Cuándo usar esta skill

- Crear o clarificar una especificación (`spec.md`).
- Diseñar el plan técnico (`plan.md`) y su trazabilidad de pruebas.
- Desglosar el plan en tareas atómicas (`tasks.md`).
- Implementar exactamente una tarea `Tn`.
- Validar una especificación completa o consultar su estado.
- Gestionar un cambio solicitado después de aprobar la especificación, el plan o las tareas.

## Lecturas obligatorias antes de cada fase

1. `AGENTS.md`: convenciones, comandos, reglas de dominio y política de commits.
2. `docs/constitution.md`: principios innegociables (UTC, `409 Conflict`, DTOs `record`, errores uniformes, tests obligatorios, alcance mínimo, sin secretos).
3. `MEMORY.md`: estado actual, decisiones y aprendizajes del proyecto.
4. Según la fase: `specs/NNN-nombre/spec.md`, `plan.md` y/o `tasks.md`.

## Convenciones del repositorio

- **Backend:** Java 21, Spring Boot, Maven, Spring Data JPA, Validation, SQL Server y H2 en tests, JUnit 5, Mockito y AssertJ.
- **Comandos:** se ejecutan desde `server/`. Verificación de una tarea: `./mvnw test -Dtest=...`. Suite completa: `./mvnw test`. En `tasks.md` se escribe el comando exacto `./mvnw test -Dtest=...` y se indica que se ejecuta desde `server/`.
- **Idioma:** código, nombres de clases/variables, endpoints y commits en inglés; especificaciones, planes, tareas, documentación, mensajes de error de usuario y `MEMORY.md` en español.
- **Tiempo:** siempre UTC con `Instant` u `OffsetDateTime`. Nunca `LocalDateTime` para citas o reservas reales. Usar un `Clock` inyectable para todo cálculo temporal testeable.
- **Concurrencia:** toda creación, bloqueo, confirmación, reprogramación o cambio de estado crítico va dentro de `@Transactional`, protegida por bloqueo de base de datos (`PESSIMISTIC_WRITE` o `@Version` según el caso) y, cuando corresponda, restricción única en BD. Las colisiones responden siempre `409 Conflict`.
- **Contratos:** arquitectura `Controller -> Service -> Repository`; DTOs inmutables con `record` y `@Valid`; entidades JPA nunca expuestas; errores centralizados con `@RestControllerAdvice` y un único formato JSON uniforme.
- **Persistencia:** H2 solo en tests (`MODE=MSSQLServer`, `LOCK_TIMEOUT`, `jdbc.time_zone=UTC`); SQL Server en producción. Si un cambio de esquema requiere migración manual, incluir el script aprobado y documentar su compatibilidad con H2.
- **Alcance:** solo lo definido en la spec activa. `client/` no se modifica salvo que la spec aprobada lo indique expresamente.
- **Dependencias y esquema:** preguntar y obtener aprobación explícita antes de añadir dependencias Maven/npm o cambiar el esquema de BD.
- **Prohibiciones:** nunca usar `System.out.println`, exponer entidades JPA, hardcodear credenciales/tokens/contraseñas, eliminar físicamente reservas o avanzar con tests en rojo.

## Flujo SDD y puertas de aprobación

No se avanza de una fase a la siguiente sin una aprobación explícita del usuario. Al terminar una fase, presentar un resumen breve, los archivos tocados y los puntos que requieren aprobación; después **detenerse**.

| Fase              | Comando                            | Entrada                                          | Salida                                   | Puerta                                                                  |
| ----------------- | ---------------------------------- | ------------------------------------------------ | ---------------------------------------- | ----------------------------------------------------------------------- |
| 0. Contexto       | —                                  | `AGENTS.md`, `MEMORY.md`, `docs/constitution.md` | Restricciones y estado conocidos         | —                                                                       |
| 1. Spec           | `/sdd-spec <NNN-nombre> <idea>`    | Idea inicial                                     | `specs/NNN-nombre/spec.md`               | Aprobación explícita de la spec                                         |
| 2. Clarificación  | `/sdd-clarify <NNN-nombre>`        | `spec.md`                                        | Preguntas resueltas y `spec.md` ajustado | Aprobación explícita de la spec clarificada                             |
| 3. Plan           | `/sdd-plan <NNN-nombre>`           | Spec aprobada                                    | `specs/NNN-nombre/plan.md`               | Aprobación explícita del plan (incluido esquema/dependencias si aplica) |
| 4. Tareas         | `/sdd-tasks <NNN-nombre>`          | Plan aprobado                                    | `specs/NNN-nombre/tasks.md`              | Aprobación explícita de las tareas                                      |
| 5. Implementación | `/sdd-implement <NNN-nombre> <Tn>` | Tarea aprobada y pendiente                       | Código, tests, tarea marcada y commit    | Una tarea por invocación; detenerse                                     |
| 6. Validación     | `/sdd-validate <NNN-nombre>`       | Todas las tareas completadas                     | Informe de validación y cierre           | Aprobación antes de cerrar o cambiar                                    |
| 7. Cambio         | Según el documento afectado        | Cambio solicitado                                | Artefactos actualizados y re-aprobados   | Aprobación antes de implementar                                         |
| Transversal       | `/sdd-status <NNN-nombre>`         | Artefactos existentes                            | Informe de estado sin cambios            | Solo lectura                                                            |

### 1. Spec

- Crear `spec.md` describiendo **qué** y **para quién**, no **cómo** implementarlo.
- Incluir contexto, usuarios, historias de usuario, requisitos funcionales con criterios de aceptación en EARS en español, requisitos no funcionales medibles, casos límite, fuera de alcance y criterios de finalización.
- No incluir código, nombres de clases, tablas ni decisiones técnicas.
- Si la idea es ambigua, dejar las dudas para la fase de clarificación; no inventar reglas de negocio.

### 2. Clarificación

- Detectar ambigüedades, contradicciones, límites, precedencias de errores, idempotencia, concurrencia, zonas horarias y criterios no verificables.
- Hacer preguntas concretas, agrupadas por impacto y con una opción recomendada cuando sea útil.
- Esperar las respuestas del usuario antes de editar `spec.md`.
- No escribir `plan.md` ni `tasks.md` en esta fase.

### 3. Plan

- Diseñar la solución técnica a partir de la spec aprobada, respetando la constitución y `AGENTS.md`.
- Incluir arquitectura y archivos, modelo de datos y restricciones, concurrencia/transacciones/bloqueos, contratos REST, DTOs y catálogo de errores, decisiones con alternativas descartadas, estrategia de pruebas, orden de implementación y **matriz de trazabilidad RF → componente/endpoint → prueba**.
- Pedir aprobación explícita para cualquier dependencia nueva o cambio de esquema antes de implementarlo.
- No escribir código ni `tasks.md`.

### 4. Tareas

- Dividir el plan aprobado en tareas atómicas, secuenciales y verificables (`T1`, `T2`, ...).
- Cada tarea debe indicar archivos exactos a crear/modificar, RF/CA y RNF que cubre, y un comando exacto de verificación `./mvnw test -Dtest=...` (ejecutado desde `server/`).
- Incluir una tarea de tests de concurrencia cuando la spec toque reservas, bloqueos o colisiones; incluir tests de integración y casos límite relevantes.
- Terminar con un checklist de cierre final.
- No implementar nada durante esta fase.

### 5. Implementación

- Ejecutar **una sola tarea por invocación** y detenerse al terminarla.
- Seguir la regla de implementación de la sección siguiente.

### 6. Validación

- Comprobar que todas las tareas están marcadas, ejecutar la suite completa y revisar el cumplimiento de la constitución, cobertura, alcance, `client/`, dependencias, migraciones y `MEMORY.md`.
- Si algo falla, reportar la evidencia y no cerrar la spec.
- No implementar funcionalidades nuevas ni iniciar la fase de cambio.

### 7. Cambio

- Si aparece un cambio después de aprobar spec, plan o tareas, detenerse y clasificarlo:
  - Si afecta comportamiento, alcance, contrato, esquema o RF/CA: actualizar primero `spec.md`, someterlo a aprobación; después actualizar `plan.md` y `tasks.md` y volver a aprobarlos. No tocar código hasta tener los artefactos aprobados.
  - Si solo corrige una errata o detalle interno sin cambiar RF/CA, contrato ni esquema, puede resolverse dentro de la tarea vigente y anotarse en `MEMORY.md` si aporta una decisión.
- Si el cambio amplía el alcance de una spec ya cerrada, proponer una nueva carpeta `specs/NNN-nombre/` enlazada a la anterior.

## Regla de implementación de una tarea

Aplicar siempre que se ejecute `/sdd-implement <NNN-nombre> <Tn>`:

1. **Verificar contexto:** leer `AGENTS.md`, `MEMORY.md`, `docs/constitution.md`, `spec.md`, `plan.md` y `tasks.md`. Confirmar que la tarea `Tn` existe, está pendiente (`- [ ] Completada`) y que las tareas anteriores están completas; si no, detenerse y reportar el bloqueo.
2. **Aislar el alcance:** implementar únicamente `Tn`. Si hace falta una dependencia nueva, un cambio de esquema no aprobado, modificar `client/` sin que la spec lo pida o crear archivos fuera de la spec activa, preguntar antes.
3. **Tests primero:** crear o actualizar primero los tests que cubren los RF/CA/RNF de la tarea; ejecutarlos y confirmar el fallo esperado cuando aplique (rojo). Luego escribir la implementación mínima para ponerlos en verde.
4. **Verificar en verde:** ejecutar desde `server/` el comando exacto de la tarea (`./mvnw test -Dtest=...`). Corregir hasta que pase. Si sigue en rojo, no marcar la tarea ni hacer commit.
5. **Revisar cambios:** ejecutar `git status` y revisar el diff; confirmar que solo están los archivos de la tarea, sin secretos ni `System.out.println`.
6. **Marcar tarea:** cambiar su checkbox en `tasks.md` a `- [x] Completada` antes del commit.
7. **Actualizar memoria:** si la tarea aporta una decisión, aprendizaje o error a evitar, actualizar `MEMORY.md` (máximo ~50 líneas, sin datos sensibles).
8. **Commit:** hacer `git add` solo de los archivos de esa tarea, incluidos `tasks.md` y `MEMORY.md` si se actualizaron, y commit con Conventional Commits en inglés (`feat:`, `fix:`, `test:`, `docs:`, `chore:`). No hacer `git push`.
9. **Parar:** reportar archivos, comando ejecutado, resultado, hash del commit y bloqueos/observaciones. No iniciar la siguiente tarea hasta que el usuario lo pida.

## Plantillas exactas

Las plantillas siguientes son la estructura canónica para este repositorio. Mantener los encabezados, el orden y los campos; reemplazar únicamente los marcadores `<...>` y las filas de ejemplo.

### Plantilla `spec.md`

Formato de los criterios de aceptación (EARS en español):

- **Ubicuo:** `El sistema deberá <respuesta>.`
- **Evento:** `Cuando <disparador>, el sistema deberá <respuesta>.`
- **Estado:** `Mientras <estado>, el sistema deberá <respuesta>.`
- **Condición:** `Si <condición>, entonces el sistema deberá <respuesta>.`
- **Característica opcional:** `Donde <característica>, el sistema deberá <respuesta>.`
- **Combinado:** `Mientras <estado>, cuando <evento>, el sistema deberá <respuesta>.`

Cada CA debe ser verificable, atómico y no describir implementación.

```markdown
# Especificación NNN — <Título>

## Contexto y objetivo

<Problema actual, objetivo de la funcionalidad y valor aportado. Sin decisiones técnicas.>

## Usuarios

- **<Rol 1>:** <qué necesita y cómo interactúa con la funcionalidad>.
- **<Rol 2>:** <...>.

## Historias de usuario

- **HU-1** — Como <rol> quiero <acción> para <beneficio>.
- **HU-2** — Como <rol> quiero <acción> para <beneficio>.

## Requisitos funcionales

### RF-1 — <Nombre del requisito>

<Intención breve del requisito en lenguaje de negocio.>

- **CA-1.1** — El sistema deberá <respuesta verificable>.
- **CA-1.2** — Cuando <evento>, el sistema deberá <respuesta verificable>.
- **CA-1.3** — Mientras <estado>, el sistema deberá <respuesta verificable>.
- **CA-1.4** — Si <condición>, entonces el sistema deberá <respuesta verificable>.
- **CA-1.5** — Donde <característica>, el sistema deberá <respuesta verificable>.

### RF-2 — <Nombre del requisito>

<Intención breve.>

- **CA-2.1** — <EARS en español.>
- **CA-2.2** — <EARS en español.>

## Requisitos no funcionales

- **RNF-1 — <Nombre>.** <Criterio medible y verificable; indicar cómo se comprueba cuando aplique.>
- **RNF-2 — <Nombre>.** <...>.
- **RNF-3 — Pruebas.** <Qué pruebas automatizadas son obligatorias y que no se cierra con tests en rojo.>

## Casos límite

- <Entrada o situación límite> → <resultado esperado>.
- <...>.

## Fuera de alcance

- <Funcionalidad o decisión explícitamente excluida>.
- <...>.

## Criterios de finalización

- La especificación está aprobada.
- Todos los requisitos funcionales y no funcionales están implementados y verificados.
- Existen pruebas automatizadas de <casos críticos, validaciones, concurrencia, DST, rendimiento, etc.>.
- Los errores respetan el formato uniforme y los códigos definidos.
- La suite completa del backend está en verde: `cd server && ./mvnw test`.
- `MEMORY.md` está actualizado con el estado y las decisiones tomadas.
- No se modificaron archivos fuera del alcance acordado (incluido `client/` si no aplica).
```

### Plantilla `plan.md`

```markdown
# Plan técnico NNN — <Título>

> Implementa `specs/NNN-nombre/spec.md` (RF-x a RF-y, RNF-x a RNF-y). Alcance: <solo backend `server/` / incluye `client/` / etc.>. **Sin dependencias Maven/npm nuevas** salvo aprobación explícita. Todo lo que sigue respeta `docs/constitution.md` (UTC, `409 Conflict`, DTOs `record` con `@Valid`, errores uniformes, tests obligatorios, mínimo alcance y sin secretos) y `AGENTS.md`.
> Los cambios de esquema descritos en §2 (incluida la migración SQL Server si aplica) requieren aprobación explícita antes de implementarse.

## 0. Alcance, supuestos y decisiones previas

- Cubre **RF-1 a RF-N** y **RNF-1 a RNF-N**.
- **Supuestos:** <supuestos tomados de la spec o el repositorio>.
- **Dependencias/esquema:** <ninguna / detalle de cambios de esquema y migración propuestos, pendientes de aprobación>.

## 1. Arquitectura y archivos

### 1.1 Archivos modificados

| Archivo               | Cambio            | Cubre       |
| --------------------- | ----------------- | ----------- |
| `server/src/main/...` | <cambio concreto> | RF-x, RNF-y |

### 1.2 Archivos nuevos — `<dominio/capa>/`

| Archivo                                 | Responsabilidad                                    | Cubre        |
| --------------------------------------- | -------------------------------------------------- | ------------ |
| `server/src/main/java/.../<Clase>.java` | <responsabilidad única, sin detalles innecesarios> | RF-x, CA-x.y |

### 1.3 Pruebas nuevas/modificadas

| Archivo                                | Escenario principal    | Cubre       |
| -------------------------------------- | ---------------------- | ----------- |
| `server/src/test/java/.../<Test>.java` | <tipo de test y casos> | RF-x, RNF-y |

## 2. Modelo de datos y restricciones (SQL Server + H2)

<Si no hay cambios de esquema: indicar "Sin cambios de esquema." y justificar.>

### 2.1 Tabla `<nombre>`

| Columna     | Tipo               | Restricción                           | Origen |
| ----------- | ------------------ | ------------------------------------- | ------ |
| `id`        | `UNIQUEIDENTIFIER` | PK                                    | RF-x   |
| `<columna>` | `<tipo>`           | NOT NULL / NULL / CHECK / FK / UNIQUE | RF-x   |

Índices: `<nombre (columnas)>` → <consulta que soporta>.

Restricciones de integridad: <únicas, CHECK, FKs y claves calculadas>. Explicar cómo se garantizan en SQL Server y cómo se mantiene la compatibilidad con H2 en tests.

### 2.2 Migración SQL Server

<Indicar si aplica script manual e idempotente (por ejemplo `specs/NNN-nombre/sqlserver-migration.sql`), su alcance sobre BD existentes y que no se ejecuta automáticamente por la aplicación. Si no aplica, indicarlo.>

### 2.3 Entidad y transiciones de estado

<Entidad, estados válidos, transiciones permitidas, invariantes y campos calculados. Para reservas, indicar explícitamente que no se eliminan físicamente.>

## 3. Concurrencia, atomicidad y casos de uso

### 3.1 Bloqueos y transacciones

- <`@Transactional`, tipo de lock (`PESSIMISTIC_WRITE`/`@Version`), orden de adquisición de locks, restricciones únicas de respaldo y manejo de timeout.>
- <Contrato con operaciones concurrentes y traducción de violaciones de integridad a `409 Conflict`.>

### 3.2 Algoritmo por caso de uso

- **`<casoDeUso>`:** <paso a paso, validaciones en orden, expiraciones perezosas si aplican, lock, escritura y respuesta.>

### 3.3 Precedencia de validaciones e idempotencia

<Orden exacto de comprobaciones y reglas de idempotencia/reintento. Si la spec define precedencia, reflejarla sin ambigüedad.>

### 3.4 Restricciones de BD como respaldo

<Qué restricciones cubren qué carrera y cómo se traduce cada violación a excepción/HTTP/código.>

### 3.5 Alternativas descartadas

- **<Alternativa>:** <por qué se descarta frente a la decisión tomada>.

## 4. Contrato REST, DTOs y errores

### 4.1 Endpoints

| Método y ruta     | Descripción   | Éxito                | Errores             | RF   |
| ----------------- | ------------- | -------------------- | ------------------- | ---- |
| `GET /api/v1/...` | <descripción> | `200` + `<Response>` | `400`, `404`, `409` | RF-x |

### 4.2 DTOs de entrada y validaciones `@Valid`

| DTO / campo | Validación / normalización                     | CA     |
| ----------- | ---------------------------------------------- | ------ |
| `<Request>` | `record` inmutable                             | RF-x   |
| `<campo>`   | `@NotBlank`, `@Size(max = N)`, `strip()`, etc. | CA-x.y |

### 4.3 DTOs de salida y mapper

<Campos exactos de cada `record` de respuesta, campos omitidos/nulos y reglas del mapper. Confirmar que ninguna entidad JPA se serializa.>

### 4.4 Formato uniforme de error y catálogo

Formato JSON uniforme: `timestamp`, `status`, `code`, `message`, `path` y, cuando aplique, `errors` y `suggestedSlot`.

| Excepción / causa | HTTP  | `code`         | Mensaje / campos / sugerencia           | CA     |
| ----------------- | ----- | -------------- | --------------------------------------- | ------ |
| `<Excepcion>`     | `409` | `<ERROR_CODE>` | <mensaje en español y datos opcionales> | CA-x.y |

## 5. Reglas de dominio y configuración

- <Reglas puras: fechas, zonas horarias, DST, ventanas, normalización, límites, etc.>
- <Configuración global y validación al arranque; uso de `Clock` inyectable; sin recarga en caliente si la spec no la pide.>

## 6. Decisiones técnicas (con alternativa descartada)

| ID  | Decisión   | Alternativa descartada y por qué |
| --- | ---------- | -------------------------------- |
| D-1 | <decisión> | <alternativa>; <motivo>          |
| D-2 | <decisión> | <alternativa>; <motivo>          |

## 7. Estrategia de pruebas

### 7.1 Pruebas unitarias puras (sin Spring) — `<Test>`

Cubre <RF/CA/RNF>:

- <caso>.
- <caso>.

### 7.2 Validación de DTO / contratos — `<Test>`

Cubre <RF/CA/RNF>:

- <caso>.

### 7.3 Servicio con Mockito — `<ServiceTest>`

Cubre <RF/CA/RNF>:

- <caso>.

### 7.4 Controlador — `<ControllerTest>` (`@WebMvcTest` + `@MockitoBean`)

Cubre <RF/CA/RNF>:

- <códigos HTTP, validaciones, forma JSON, errores uniformes y compatibilidad con `ApiError` existente>.
- Importar `TimeConfig` si el controlador/advice requiere `Clock`; usar `@MockitoBean` para el servicio.

### 7.5 Persistencia — `<RepositoryTest>` (`@DataJpaTest` + H2)

Cubre <RF/CA/RNF>:

- <restricciones únicas/CHECK/FK, consultas, orden estable, bloqueos, proyecciones>.

### 7.6 Integración — `<IntegrationTest>` (`@SpringBootTest` + `@AutoConfigureMockMvc`)

Cubre <RF/CA/RNF>:

- <flujo completo, limpieza de BD entre pruebas, reloj controlable cuando aplique>.

### 7.7 Concurrencia — `<ConcurrencyTest>` (`@SpringBootTest`, sin `@Transactional` en el test)

Cubre <RF/CA/RNF>:

- `<CyclicBarrier>` + `ExecutorService` + `Future.get` con timeout acotado, sin `Thread.sleep`; invariantes verificadas en transacción fresca.
- <escenarios de colisión, cupo, transiciones y desactivación simultánea>.

### 7.8 DST, configuración, rendimiento y migración — `<Tests>`

Cubre <RF/CA/RNF>:

- <cambios de horario de verano, configuración inválida al arrancar, rendimiento con volumen y validación de migración si aplica>.

## 8. Matriz de trazabilidad RF → componente/endpoint → prueba

| RF   | Componente / endpoint   | Prueba(s) exacta(s) | CA / RNF      |
| ---- | ----------------------- | ------------------- | ------------- |
| RF-1 | `<Clase>`, `<Endpoint>` | `<Test>`            | CA-1.1, RNF-3 |
| RF-2 | `<Clase>`, `<Endpoint>` | `<Test>`            | CA-2.1        |

### 8.1 Matriz resumida de RNF

| RNF   | Implementación / verificación            | Prueba(s)           |
| ----- | ---------------------------------------- | ------------------- |
| RNF-1 | <bloqueos, restricciones, transacciones> | `<ConcurrencyTest>` |
| RNF-2 | <UTC, `Clock` inyectable>                | `<Tests>`           |

## 9. Orden de implementación, riesgos y verificación

1. <Paso lógico y dependencia>.
2. <Paso lógico y dependencia>.

### 9.1 Riesgos y mitigaciones

| Riesgo                             | Mitigación               |
| ---------------------------------- | ------------------------ |
| <riesgo técnico o de concurrencia> | <mitigación verificable> |

### 9.2 Verificación final

- Durante cada tarea: `./mvnw test -Dtest=<...>` (desde `server/`).
- Cierre de la spec: `./mvnw test` (desde `server/`), en verde, más revisión contra `docs/constitution.md`.
```

### Plantilla `tasks.md`

```markdown
# Tareas de implementación NNN — <Título>

> Derivado de `specs/NNN-nombre/plan.md` (orden de §<n>). Alcance: <solo backend `server/` / etc.>. **Sin cambios en `client/` ni dependencias Maven/npm nuevas** salvo que la spec y el plan aprobados lo indiquen expresamente.
> Todos los comandos de verificación se ejecutan desde `server/`: `./mvnw test -Dtest=...`. Cada tarea se ejecuta en orden y no se cierra con tests en rojo.
> Al cerrar cada tarea con su verificación en verde, marcar su checkbox como `- [x]` antes del commit de esa tarea; revisar `git status`, actualizar `MEMORY.md` si aporta una decisión/aprendizaje (breve, ≤50 líneas), hacer `git add` **solo** de los archivos de esa tarea (incluidos `tasks.md` y `MEMORY.md` si se actualizaron) y commit con Conventional Commits en inglés. No hacer `git push`.

## T1 — <Título breve y concreto>

- [ ] Completada

- **Archivos:**
  - Crear `server/src/main/java/.../<Clase>.java`.
  - Crear `server/src/test/java/.../<Test>.java`.
  - Modificar `server/src/main/.../<Archivo>.java`.
- **Cubre:** RF-x (CA-x.y), RNF-z.
- **Verificación:** `./mvnw test -Dtest=<Test>`

## T2 — <Título breve y concreto>

- [ ] Completada

- **Archivos:**
  - Crear `...`.
  - Modificar `...`.
- **Cubre:** RF-x (CA-x.y), RNF-z.
- **Verificación:** `./mvnw test -Dtest=<Test1>,<Test2>`

## T3 — <Título breve y concreto>

- [ ] Completada

- **Archivos:**
  - Crear `...`.
  - Modificar `...`.
- **Cubre:** <RF/CA/RNF>.
- **Verificación:** `./mvnw test -Dtest=<Test>`

## Checklist de cierre final

- [ ] Suite completa del backend en verde: `./mvnw test` (desde `server/`), sin tests rojos ni omitidos inesperados.
- [ ] Revisión contra `docs/constitution.md`: UTC, `409 Conflict` en colisiones, `@Transactional` + bloqueo de BD/restricción única, DTOs `record` con `@Valid`, entidades JPA nunca expuestas, errores uniformes, reservas nunca eliminadas físicamente, sin secretos ni `System.out.println`.
- [ ] `client/` intacto: sin archivos modificados ni nuevos (`git status`/`git diff --name-only -- client` vacío), salvo que la spec aprobada incluyera cambios de frontend.
- [ ] Sin dependencias nuevas en `server/pom.xml` ni en `client/package.json` sin aprobación explícita.
- [ ] `MEMORY.md` actualizado (≤50 líneas) con estado actual, decisiones importantes y aprendizajes/errores a evitar.
- [ ] Cobertura verificada contra `spec.md`: todos los RF, RNF, casos límite y criterios de finalización implementados y probados.
- [ ] Migraciones SQL Server revisadas como scripts manuales/idempotentes (si aplica) y sin archivos fuera de la spec activa.
- [ ] Commits por tarea en Conventional Commits en inglés, con `git add` solo de los archivos de cada tarea; sin `git push`.
- [ ] `specs/NNN-nombre/tasks.md` actualizado con el estado de las tareas y este checklist.
```

## Ejemplo de uso

- `/sdd-spec 003-notificaciones "Permitir avisar a los clientes cuando cambie una reserva"`
- `/sdd-clarify 003-notificaciones`
- `/sdd-plan 003-notificaciones`
- `/sdd-tasks 003-notificaciones`
- `/sdd-implement 003-notificaciones T1`
- `/sdd-validate 003-notificaciones`
- `/sdd-status 003-notificaciones`
