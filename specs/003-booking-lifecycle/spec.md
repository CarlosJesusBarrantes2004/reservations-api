# Especificación 003 — Historial de reservas y notificaciones desacopladas

## Contexto y objetivo

La especificación 002 dejó implementado el ciclo de vida completo de una reserva con estados `PENDING`, `CONFIRMED`, `CANCELLED` y `EXPIRED`, sus reglas de concurrencia estricta, la expiración perezosa de bloqueos temporales, la consulta de disponibilidad y el listado de reservas de un recurso. Sin embargo, el historial de una reserva solo puede inferirse parcialmente de sus marcas de gestión actuales: no existe un registro inmutable y cronológico de cada evento del ciclo de vida, no es posible consultar el detalle individual de una reserva por su identificador y no existe un mecanismo desacoplado que dé constancia de las transiciones efectivas.

Esta funcionalidad amplía el ciclo de vida ya existente sin duplicar ni modificar las operaciones de confirmar, cancelar, reprogramar, expirar ni el listado por recurso. Su objetivo es aportar tres capacidades acotadas:

1. Un registro inmutable de eventos de cada reserva (`CREATED`, `CONFIRMED`, `CANCELLED`, `RESCHEDULED`, `EXPIRED`) con marca de tiempo UTC, estado origen y estado destino, junto con una consulta REST del historial de una reserva y el detalle individual de una reserva.
2. Un mecanismo de notificaciones desacoplado del ciclo de vida, con una implementación simulada mediante registros estructurados sin datos personales, que se invoca de forma síncrona justo después del commit de cada evento persistido (incluido `CREATED`), sin asincronía ni colas, y cuyo fallo no revierte la reserva.
3. Pruebas automatizadas que demuestren la consistencia del historial, el orden cronológico en UTC, el disparo de notificaciones solo tras confirmarse la persistencia y la ausencia de duplicados en operaciones idempotentes.

El alcance es exclusivamente backend y no incorpora dependencias, servicios externos ni cambios en el cliente.

## Usuarios

- **Administrador del negocio:** consulta el detalle individual de una reserva y su historial completo para auditar su evolución, incluidas reservas canceladas o vencidas y recursos inactivos.
- **Cliente final:** se beneficia de que cada evento efectivo de su reserva quede registrado y pueda dar lugar a una notificación, sin que un fallo de esta afecte su reserva.
- **Operador del sistema:** observa las notificaciones simuladas en el registro estructurado de la aplicación para verificar la actividad del ciclo de vida sin exponer datos personales.
- **Sistema de reservas (consumidor interno):** conserva la coherencia entre el estado persistido de la reserva, su historial inmutable y la emisión de notificaciones después de confirmarse cada cambio.

## Historias de usuario

- **HU-1** — Como administrador quiero consultar el detalle individual de una reserva por su identificador para revisar su turno, estado, datos de contacto y fechas de gestión sin depender de un listado por rango.
- **HU-2** — Como administrador quiero consultar el historial cronológico de eventos de una reserva para auditar cómo llegó a su estado actual y qué transiciones efectivas ocurrieron.
- **HU-3** — Como operador del sistema quiero que cada evento persistido de una reserva genere una notificación simulada y estructurada, sin datos personales, para comprobar la actividad del ciclo de vida.
- **HU-4** — Como cliente final quiero que un fallo o demora en la notificación nunca revierta ni haga fallar una reserva ya confirmada.
- **HU-5** — Como responsable técnico quiero que el mecanismo de notificaciones esté desacoplado del ciclo de vida para poder sustituir la implementación simulada sin alterar las reglas de reservas.

## Requisitos funcionales

### RF-1 — Registro inmutable de eventos del ciclo de vida

El sistema deberá conservar un historial append-only de los eventos efectivos de cada reserva, con marcas de tiempo en UTC, estado origen y estado destino.

- **CA-1.1** — Cuando una reserva se crea correctamente, el sistema deberá registrar un evento `CREATED` asociado a esa reserva, con marca de tiempo en UTC, sin estado origen y con estado destino `PENDING`.
- **CA-1.2** — Cuando se confirma un bloqueo `PENDING`, el sistema deberá registrar un evento `CONFIRMED` con marca de tiempo en UTC y estados origen `PENDING` y destino `CONFIRMED`.
- **CA-1.3** — Cuando se cancela un bloqueo `PENDING` o una reserva `CONFIRMED`, el sistema deberá registrar un evento `CANCELLED` con marca de tiempo en UTC y estados origen `PENDING` o `CONFIRMED`, respectivamente, y destino `CANCELLED`.
- **CA-1.4** — Cuando se reprograma una reserva `CONFIRMED` a un turno distinto, el sistema deberá registrar un evento `RESCHEDULED` con marca de tiempo en UTC, estados origen `CONFIRMED` y destino `CONFIRMED`, y los turnos anterior y nuevo expresados en UTC con sus respectivos inicio y fin.
- **CA-1.5** — Cuando una reserva `PENDING` pasa a `EXPIRED`, ya sea por expiración perezosa detectada durante cualquier operación o por la comprobación de vencimiento al confirmar o cancelar, el sistema deberá registrar un evento `EXPIRED` con marca de tiempo en UTC y estados origen `PENDING` y destino `EXPIRED`.
- **CA-1.6** — El evento deberá registrarse de forma atómica con el cambio de estado que lo origina: si la operación es rechazada o la persistencia no se completa, no deberá quedar ningún evento; si el nuevo estado queda persistido de forma definitiva, el evento correspondiente deberá existir.
- **CA-1.7** — Si la expiración perezosa de un bloqueo `PENDING` queda persistida de forma definitiva aunque la operación que la detectó termine rechazada, el sistema deberá conservar el evento `EXPIRED` correspondiente, en coherencia con la persistencia independiente de la expiración definida en la especificación 002.
- **CA-1.8** — Cuando una operación resulte rechazada sin cambiar el estado de la reserva, el sistema deberá no registrar ningún evento nuevo, salvo la expiración perezosa efectiva indicada en CA-1.7.
- **CA-1.9** — Cuando una operación idempotente no produzca cambios —confirmar una reserva ya `CONFIRMED`, cancelar una reserva ya `CANCELLED` o reprogramar al mismo turno actual— el sistema deberá no registrar ningún evento nuevo ni duplicar eventos existentes.
- **CA-1.10** — Cuando varias operaciones compitan sobre la misma reserva o turno, el sistema deberá registrar como máximo un evento por cada transición efectivamente persistida, sin eventos duplicados ni eventos correspondientes a operaciones perdedoras.
- **CA-1.11** — El sistema deberá conservar todos los eventos aunque la reserva sea cancelada o expirada; los eventos nunca podrán modificarse, sobrescribirse ni eliminarse mediante operaciones de la aplicación.
- **CA-1.12** — La marca de tiempo de cada evento deberá expresarse en UTC y corresponder al instante efectivo de la transición determinado por el reloj del sistema, sin usar hora local de la zona del recurso.

### RF-2 — Consulta del detalle individual y del historial de una reserva

El sistema deberá ofrecer consultas REST de solo lectura para obtener el detalle individual de una reserva y su historial de eventos.

- **CA-2.1** — Cuando se consulta el detalle individual de una reserva existente por su identificador, el sistema deberá devolver su turno con inicio y fin en UTC, su estado, sus datos de contacto (nombre, email y, cuando existan, teléfono y nota) y sus fechas de gestión disponibles, en coherencia con el listado de reservas de la especificación 002.
- **CA-2.2** — Cuando se consulta el historial de una reserva existente por su identificador, el sistema deberá devolver todos sus eventos en orden cronológico ascendente por marca de tiempo UTC; ante eventos con la misma marca de tiempo, deberá conservar un orden estable según el orden en que fueron registrados.
- **CA-2.3** — Cada evento devuelto en el historial deberá identificar su tipo (`CREATED`, `CONFIRMED`, `CANCELLED`, `RESCHEDULED` o `EXPIRED`), su marca de tiempo en UTC y sus estados origen y destino; para `CREATED` el estado origen deberá expresarse como ausente o nulo; para `RESCHEDULED` deberá incluir además los turnos anterior y nuevo con inicio y fin en UTC.
- **CA-2.4** — El historial no deberá incluir nombre, email, teléfono ni nota del cliente; solo contendrá metadatos de los eventos de la reserva.
- **CA-2.5** — Si el identificador consultado no corresponde a una reserva existente, tanto el detalle individual como el historial deberán responder con error de recurso no encontrado usando el formato uniforme de errores.
- **CA-2.6** — El detalle individual y el historial deberán estar disponibles para reservas en cualquier estado (`PENDING`, `CONFIRMED`, `CANCELLED` o `EXPIRED`) y aunque el recurso asociado esté inactivo, conservando la trazabilidad de auditoría.
- **CA-2.7** — Si una reserva existe pero no tiene eventos registrados (por ejemplo, una reserva creada antes de esta funcionalidad), el historial deberá devolver una lista vacía con éxito, no un error y sin reconstrucción retroactiva de eventos.
- **CA-2.8** — Las consultas de detalle individual y de historial deberán ser estrictamente de solo lectura: no ejecutarán expiración perezosa, no modificarán el estado de la reserva, no registrarán eventos ni dispararán notificaciones.

### RF-3 — Notificaciones simuladas, desacopladas y no sensibles

El sistema deberá disponer de un mecanismo de notificación desacoplado del ciclo de vida, con una implementación simulada que deje constancia estructurada sin exponer datos personales.

- **CA-3.1** — Cuando un evento de historial quede persistido de forma definitiva, incluido el evento `CREATED`, el sistema deberá invocar de forma síncrona justo después del commit una notificación simulada correspondiente a ese evento, sin asincronía ni colas.
- **CA-3.2** — Si la operación que origina el evento es rechazada o su persistencia no se completa, el sistema deberá no emitir notificación alguna por ese evento.
- **CA-3.3** — Si la expiración perezosa queda persistida de forma definitiva en una operación que después resulta rechazada, el sistema deberá emitir la notificación del evento `EXPIRED` persistido.
- **CA-3.4** — La notificación deberá identificar el tipo de evento, el identificador de la reserva, el identificador del recurso, los estados origen y destino, la marca de tiempo UTC del evento y el turno con inicio y fin en UTC; para `RESCHEDULED` deberá incluir además el turno anterior y el nuevo, ambos en UTC.
- **CA-3.5** — La notificación y su registro estructurado deberán omitir siempre el nombre, email, teléfono y nota del cliente, así como cualquier dato personal o contenido completo de la solicitud.
- **CA-3.6** — Cuando una operación idempotente no genere evento nuevo, el sistema deberá no emitir notificaciones adicionales ni duplicar notificaciones previas.
- **CA-3.7** — Si la notificación falla por cualquier causa, el sistema deberá conservar la reserva y su historial persistidos, mantener la respuesta exitosa de la operación original y no revertir ni alterar la transacción de reserva.
- **CA-3.8** — El sistema deberá registrar el fallo de notificación sin datos personales y sin propagar el error al cliente de la operación de reserva.
- **CA-3.9** — El mecanismo de notificación deberá estar desacoplado de las reglas del ciclo de vida: sustituir la implementación simulada por otra no deberá requerir cambiar las operaciones de reserva, sus transiciones ni sus respuestas exitosas.
- **CA-3.10** — En esta versión, cada evento persistido deberá originar como máximo un intento de notificación; no se realizarán reintentos automáticos tras un fallo.

### RF-4 — Compatibilidad con el ciclo de vida existente

La ampliación deberá conservar sin cambios el comportamiento ya definido en la especificación 002.

- **CA-4.1** — El sistema deberá mantener los mismos estados y transiciones válidas de la especificación 002; esta funcionalidad no añadirá estados, transiciones ni operaciones de cambio de estado.
- **CA-4.2** — Las operaciones existentes de disponibilidad, creación, confirmación, cancelación, reprogramación, expiración, listado por recurso y desactivación de recursos deberán conservar sus contratos, códigos de respuesta, reglas de error y garantías de concurrencia.
- **CA-4.3** — El historial y las notificaciones no deberán modificar el resultado de las operaciones existentes ni exigir nuevos campos en sus solicitudes.
- **CA-4.4** — Las nuevas consultas REST deberán respetar el contrato uniforme de errores y exponer únicamente datos de salida inmutables, nunca representaciones internas de persistencia.

## Requisitos no funcionales

- **RNF-1 — Consistencia auditable e inmutabilidad.** Para cada reserva, la secuencia de eventos en orden debe encadenar el estado destino de cada evento con el estado origen del siguiente y el último estado destino debe coincidir con el estado actual persistido de la reserva; los eventos no se eliminan ni se modifican.
- **RNF-2 — Tiempo en UTC y verificable.** Todas las marcas de tiempo del historial y de las notificaciones se expresan en UTC y se obtienen de un reloj inyectable, de modo que las pruebas puedan verificar orden y contenido de forma determinista sin esperas reales.
- **RNF-3 — Atomicidad y concurrencia.** El registro de cada evento y el cambio de estado asociado forman una unidad atómica; en operaciones concurrentes no puede existir un evento duplicado ni un evento de una transición que no quedó persistida.
- **RNF-4 — Aislamiento de fallos de notificación.** La notificación se invoca de forma síncrona justo después del commit (AFTER_COMMIT), cuando la transacción de reserva ya está confirmada; ni su fallo ni su demora pueden revertir la reserva, impedir la persistencia de su evento, mantener abierta la transacción de reserva o convertir una operación exitosa en error para el cliente.
- **RNF-5 — Privacidad y mínimos datos.** Las notificaciones, los registros estructurados y las respuestas de historial no exponen datos personales del cliente; solo el detalle individual, en coherencia con el listado administrativo de 002, muestra los datos de contacto. No se usan secretos ni credenciales embebidas ni salidas de consola no estructuradas.
- **RNF-6 — Pruebas obligatorias.** Deben existir pruebas unitarias y de integración que verifiquen: creación y transiciones válidas con sus eventos y estados origen/destino; consistencia y orden cronológico UTC del historial; inmutabilidad; rollback sin evento ni notificación; expiración perezosa persistida con su evento y notificación; operaciones idempotentes sin eventos ni notificaciones duplicadas; notificaciones emitidas solo después de la persistencia definitiva; fallo de notificación sin revertir la reserva ni la respuesta; ausencia de datos personales en notificaciones e historial; y concurrencia de transiciones sin duplicados. No se cierra la funcionalidad con pruebas en rojo.
- **RNF-7 — Alcance y compatibilidad.** Solo se modifica el backend (`server/`); no se modifica `client/`, no se añaden dependencias nuevas y las pruebas existentes deben seguir en verde. Los errores nuevos o reutilizados respetan el formato uniforme.
- **RNF-8 — Simulación observable.** La implementación simulada de notificaciones deja constancia en el registro de la aplicación con campos estructurados fácilmente identificables por tipo de evento, reserva, estados y marca de tiempo, sin depender de servicios externos.

## Casos límite

- Crear una reserva correctamente → evento `CREATED` con origen ausente y destino `PENDING`, más una notificación simulada.
- Confirmar un bloqueo `PENDING` vigente → evento `CONFIRMED` (`PENDING` → `CONFIRMED`) y notificación; confirmar de nuevo el mismo bloqueo → respuesta idempotente exitosa sin evento ni notificación nuevos.
- Cancelar un bloqueo `PENDING` o una reserva `CONFIRMED` → evento `CANCELLED` con el origen correspondiente y notificación; cancelar de nuevo → respuesta idempotente sin evento ni notificación nuevos.
- Reprogramar a un turno distinto → evento `RESCHEDULED` (`CONFIRMED` → `CONFIRMED`) con turno anterior y nuevo en UTC, y notificación con `resourceId` y turnos; reprogramar al mismo turno → respuesta exitosa sin evento ni notificación nuevos; reprogramación fallida → sin evento ni notificación y turno original intacto.
- Expiración perezosa detectada en disponibilidad, creación, confirmación, cancelación, reprogramación, listado o desactivación → evento `EXPIRED` una sola vez por reserva y notificación tras persistirse; si la operación que detectó la expiración luego responde con error, la expiración, su evento y su notificación se conservan.
- Confirmar o cancelar un bloqueo `PENDING` vencido que ya fue expirado o que expira en la misma operación → un único evento `EXPIRED`, sin eventos adicionales por la operación rechazada.
- Operación rechazada por datos inválidos, email incorrecto, recurso inexistente o inactivo, turno ilegible u ocupado, límite de bloqueos, estado no permitido o turno ya iniciado → sin evento ni notificación, salvo la expiración perezosa ya persistida.
- Notificador que lanza excepción después de persistir el evento → reserva y evento permanecen, la operación responde éxito y el fallo queda registrado sin datos personales.
- Rollback de una operación que había alcanzado a registrar un evento o notificación en memoria → ni el evento ni la notificación perduran.
- Historial de una reserva con varios eventos en el mismo instante UTC → orden estable y sin duplicados.
- Reserva existente sin eventos previos (creada antes de esta funcionalidad) → detalle disponible y historial vacío con éxito, sin backfill retroactivo.
- Reserva inexistente → `404` uniforme en detalle e historial, sin filtrar información adicional.
- Reserva en estado `CANCELLED` o `EXPIRED`, o con recurso inactivo → detalle e historial consultables; la consulta es estrictamente de solo lectura: no ejecuta expiración perezosa, no modifica la reserva ni genera eventos ni notificaciones.
- Reserva `PENDING` ya vencida consultada por detalle o historial → permanece `PENDING` hasta que una operación del ciclo de vida ejecute la expiración perezosa.
- Dos transiciones concurrentes sobre la misma reserva → como máximo una transición efectiva según las reglas de 002, con su único evento y notificación; la perdedora no deja evento ni notificación.
- Falla de notificación en una expiración perezosa persistida → el evento `EXPIRED` y la reserva `EXPIRED` se conservan aunque la notificación falle.

## Fuera de alcance

- Reimplementar, duplicar o cambiar las transiciones, reglas de concurrencia, expiración perezosa, disponibilidad o listado por recurso de la especificación 002.
- Envío real de correos, SMS, notificaciones push, webhooks o integración con proveedores externos.
- Reintentos automáticos, cola persistente de notificaciones, garantía de entrega al menos una vez o acuses de recibo.
- Preferencias de notificación por cliente, plantillas, idiomas o personalización del contenido.
- Autenticación, autorización, roles o registro de la identidad de quien realizó cada transición; se mantiene el supuesto de entorno controlado de 002.
- Edición, eliminación, paginación, filtrado o exportación del historial.
- Auditoría de entidades distintas de la reserva (recursos, horarios o configuración).
- Reconstrucción retroactiva de eventos para reservas creadas antes de esta funcionalidad.
- Cambios en `client/`, nuevas dependencias Maven/npm o detalles de esquema y migración, que se definirán en la fase de planificación.

## Criterios de finalización

- La especificación está aprobada.
- Todos los requisitos funcionales y no funcionales están implementados y verificados.
- Existen pruebas unitarias y de integración que cubren la creación y transiciones del historial, su consistencia e inmutabilidad, el orden cronológico en UTC, el rollback sin efectos, la expiración perezosa con evento persistido, la ausencia de duplicados en operaciones idempotentes y concurrentes, el disparo de notificaciones solo tras la persistencia definitiva y el fallo de notificación sin revertir la reserva.
- Las consultas de detalle e historial respetan el formato uniforme de errores, no exponen entidades internas y no filtran datos personales donde no corresponde.
- La implementación de notificaciones es simulada, estructurada, desacoplada y no expone datos personales.
- La suite completa del backend está en verde: `cd server && ./mvnw test`.
- `MEMORY.md` está actualizado con el estado y las decisiones tomadas.
- No se modificaron archivos fuera del alcance acordado (incluido `client/`) ni se añadieron dependencias sin aprobación.
