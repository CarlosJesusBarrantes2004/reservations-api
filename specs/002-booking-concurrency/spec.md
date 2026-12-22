# Especificación 002 — Disponibilidad y reservas con concurrencia estricta

## Contexto y objetivo

La especificación 001 dejó definido qué se puede reservar y cuándo: un recurso activo con zona horaria, horario semanal, duración fija de turno, margen entre turnos y los turnos que de ello se derivan. Todavía no existe, sin embargo, forma de saber qué turnos están **realmente** libres ni de quedarse con uno.

Esta funcionalidad cubre la consulta de disponibilidad real de un recurso y el ciclo de vida de una reserva sobre sus turnos generados: crear un bloqueo temporal que expira, confirmarlo, cancelar un bloqueo o una reserva confirmada, reprogramar una reserva confirmada dentro del mismo recurso y listar las reservas de un recurso en un rango de fechas. La garantía central es que **dos personas nunca pueden ocupar el mismo turno**, aunque lo soliciten exactamente en el mismo instante.

Se elige un flujo de **bloqueo temporal con expiración y confirmación posterior** (en lugar de reserva directa) porque permite al cliente asegurar el turno mientras completa su decisión sin retenerlo indefinidamente si abandona: al vencer, el turno se libera solo y sin intervención manual. Esto reutiliza los estados `PENDING`, `CONFIRMED`, `CANCELLED` y `EXPIRED` ya fijados en la constitución.

Decisiones de alcance que condicionan el resto de la especificación:

- **Un único ocupante por turno.** La capacidad del recurso se conserva como dato informativo y no habilita varias reservas simultáneas en el mismo turno.
- **Ventana de 31 días naturales** para consultar disponibilidad y para reservar, contada desde la fecha local actual del recurso.
- **Un solo bloqueo `PENDING` vigente por email**, para evitar acaparamiento de turnos; las reservas `CONFIRMED` no tienen límite en esta versión.
- **Duración del bloqueo configurable** como valor global leído al iniciar la aplicación (5 minutos por defecto), sin recarga en caliente.
- **Bloqueos acotados al turno:** la expiración de un bloqueo nunca supera el inicio del turno; solo se confirman o cancelan reservas cuyo turno aún no ha iniciado.

## Usuarios

- **Cliente final:** consulta disponibilidad, crea bloqueos temporales, confirma, cancela y reprograma reservas; se identifica con su nombre y email declarados.
- **Administrador del negocio:** consulta la disponibilidad de un recurso y lista sus reservas en un rango de fechas, incluidas canceladas y vencidas, para operar y auditar la agenda. No crea ni modifica reservas en esta funcionalidad.
- **Operador del sistema:** define el valor global de duración de los bloqueos temporales, sin interfaz ni roles en esta versión.
- **Sistema de reservas (consumidor interno):** deriva los turnos de la configuración vigente del recurso (spec 001), aplica la expiración de los bloqueos y garantiza la exclusividad de cada turno.

## Historias de usuario

- **HU-1** — Como cliente final quiero consultar qué turnos de un recurso están libres en un rango de fechas para elegir uno que me sirva.
- **HU-2** — Como cliente final quiero apartar temporalmente un turno con mis datos para asegurarlo mientras decido.
- **HU-3** — Como cliente final quiero confirmar mi bloqueo antes de que venza para convertirlo en reserva firme.
- **HU-4** — Como cliente final quiero que un bloqueo abandonado se libere solo al vencer para no bloquear la agenda.
- **HU-5** — Como cliente final quiero cancelar un bloqueo o una reserva confirmada para liberar el turno si ya no puedo asistir.
- **HU-6** — Como cliente final quiero reprogramar una reserva confirmada a otro turno libre del mismo recurso sin perderla si el nuevo turno se ocupa.
- **HU-7** — Como administrador quiero listar las reservas de un recurso en un rango de fechas, con su estado, para saber cómo está ocupada la agenda.
- **HU-8** — Como operador del sistema quiero ajustar la duración de los bloqueos temporales sin cambiar el comportamiento del resto del flujo.

## Requisitos funcionales

### RF-1 — Consulta de disponibilidad

- **CA-1.1** — Cuando se consulta un recurso activo con una fecha inicial y una fecha final, el sistema deberá devolver todos los turnos generados por la configuración vigente del recurso dentro de ese rango, cada uno con su inicio y fin en UTC y su estado como disponible u ocupado.
- **CA-1.2** — El sistema deberá interpretar las fechas inicial y final del rango en la zona horaria del recurso, como días naturales completos, y expresar los turnos resultantes en UTC.
- **CA-1.3** — Mientras un turno esté ocupado por un bloqueo `PENDING` vigente o por una reserva `CONFIRMED`, el sistema deberá marcarlo como ocupado.
- **CA-1.4** — El sistema deberá marcar como disponible todo turno cuyo único antecedente sea una reserva `CANCELLED`, una reserva `EXPIRED` o un bloqueo `PENDING` cuya expiración ya se cumplió.
- **CA-1.5** — Cuando un turno figure como ocupado, el sistema deberá omitir cualquier dato de la reserva que lo ocupa (identificador, nombre, email, estado o fechas de gestión); solo mostrará su inicio, su fin y el estado de ocupación.
- **CA-1.6** — El sistema deberá excluir de la disponibilidad los turnos cuyo inicio ya ocurrió o coincide con el momento de la consulta, aunque el rango solicitado incluya días pasados; un rango con fechas pasadas no deberá producir error.
- **CA-1.7** — Si la fecha final es anterior a la fecha inicial, entonces el sistema deberá rechazar la consulta con error de solicitud inválida.
- **CA-1.8** — Si el rango comprende más de 31 días naturales en la zona horaria del recurso, es decir, si la fecha final está más de 30 días naturales después de la fecha inicial, entonces el sistema deberá rechazar la consulta con error de solicitud inválida.
- **CA-1.9** — Si algún día del rango está cerrado en el horario del recurso, entonces el sistema deberá no devolver turnos para ese día sin producir error.
- **CA-1.10** — Si el recurso está inactivo, entonces el sistema deberá rechazar la consulta con error de conflicto, porque un recurso inactivo no ofrece turnos reservables.
- **CA-1.11** — Cuando el rango es válido y no hay turnos, el sistema deberá devolver una lista vacía, no un error.

### RF-2 — Creación de bloqueo temporal

- **CA-2.1** — Cuando un cliente solicita un turno indicando recurso, inicio del turno, nombre y email, el sistema deberá crear un bloqueo en estado `PENDING` con identificador único y registrar el momento de creación y de expiración.
- **CA-2.2** — El sistema deberá derivar el fin del bloqueo como su inicio más la duración fija vigente del recurso; nunca aceptará un fin distinto propuesto por el cliente.
- **CA-2.3** — El sistema deberá exigir nombre y email como obligatorios (email con formato válido) y aceptar teléfono y nota como opcionales. Deberá rechazar con error de solicitud inválida, señalando los campos afectados y sin crear nada, un nombre vacío o compuesto solo por espacios, un nombre de más de 100 caracteres, un email de más de 150 caracteres, un teléfono de más de 30 caracteres o una nota de más de 500 caracteres.
- **CA-2.4** — El sistema deberá exigir que la hora de inicio coincida exactamente con el inicio de un turno generado por la configuración vigente del recurso para la fecha local correspondiente; si no coincide, rechazará con error de solicitud inválida.
- **CA-2.5** — Si el turno solicitado ya inició o su inicio no es posterior al momento de la solicitud, entonces el sistema deberá rechazar la creación con error de solicitud inválida.
- **CA-2.6** — Si el turno está ocupado por otro bloqueo `PENDING` vigente o por una reserva `CONFIRMED`, entonces el sistema deberá rechazar la creación con error de conflicto, sin crear nada y sin modificar la ocupación existente.
- **CA-2.7** — Si el recurso no existe, el sistema deberá responder con error de recurso no encontrado; si está inactivo, con error de conflicto; en ambos casos sin crear nada.
- **CA-2.8** — El bloqueo `PENDING` deberá ocupar el turno desde su creación y hasta que sea confirmado, cancelado o expire.
- **CA-2.9** — Al crear el bloqueo, el sistema deberá devolver su identificador, su estado `PENDING`, su inicio y fin en UTC y su momento de expiración.
- **CA-2.10** — El sistema deberá permitir que coexistan reservas `CONFIRMED` en turnos distintos del mismo recurso, aunque pertenezcan al mismo cliente, y bloqueos de clientes distintos en turnos distintos, sin que la exclusividad por turno lo impida.
- **CA-2.11** — Si el email ya tiene un bloqueo `PENDING` vigente, el sistema deberá rechazar la creación con error de conflicto, sin crear nada y sin afectar el bloqueo existente.
- **CA-2.12** — Un bloqueo `PENDING` vencido, `CANCELLED` o `EXPIRED` no deberá contar para el límite de CA-2.11.
- **CA-2.13** — El sistema deberá comparar el email sin distinguir mayúsculas de minúsculas y sin espacios al inicio o al final, tanto para el límite de bloqueos como para confirmar, cancelar y reprogramar.
- **CA-2.14** — La expiración de un bloqueo nunca deberá ser posterior al inicio de su turno; si la duración configurada supera el tiempo que falta hasta el inicio del turno, el bloqueo deberá expirar en el instante de inicio del turno y registrarlo así.

### RF-3 — Confirmación del bloqueo

- **CA-3.1** — Cuando el cliente confirma un bloqueo indicando su identificador y el email registrado en él, el sistema deberá cambiar su estado a `CONFIRMED`, conservar el mismo turno y registrar el momento de la confirmación.
- **CA-3.2** — Si el email indicado no coincide, según CA-2.13, con el registrado en el bloqueo, entonces el sistema deberá rechazar la operación con error de solicitud inválida señalando el email, sin modificar el bloqueo.
- **CA-3.3** — Si la expiración del bloqueo ya se cumplió o coincide con el momento de la confirmación, o si el turno ya comenzó (su inicio no es posterior al momento de la confirmación), entonces el sistema deberá rechazar la confirmación con error de conflicto y dejar el bloqueo en estado `EXPIRED`.
- **CA-3.4** — Si el bloqueo ya está `CONFIRMED` y el email coincide, entonces el sistema deberá responder con éxito y el mismo estado sin producir cambios adicionales.
- **CA-3.5** — Si el bloqueo está `CANCELLED` o `EXPIRED`, entonces el sistema deberá rechazar la confirmación con error de conflicto y sin cambios.
- **CA-3.6** — La confirmación nunca deberá alterar el inicio, el fin, el recurso ni los datos del cliente del bloqueo.

### RF-4 — Expiración de bloqueos

- **CA-4.1** — Cuando el momento actual alcance o supere la expiración de un bloqueo `PENDING`, el sistema deberá tratarlo como `EXPIRED` y liberar el turno, de modo que vuelva a mostrarse disponible y pueda ser bloqueado de nuevo.
- **CA-4.2** — La liberación deberá ser efectiva sin depender de un proceso periódico: ninguna operación (consulta de disponibilidad, creación de bloqueo, confirmación, cancelación, reprogramación, listado o desactivación de recurso) podrá seguir considerando ocupado un turno cuyo bloqueo `PENDING` ya expiró.
- **CA-4.3** — Cuando el sistema detecte un bloqueo `PENDING` ya vencido con motivo de una operación, deberá conservarlo en estado `EXPIRED` con su historial intacto, nunca eliminarlo.
- **CA-4.4** — Un bloqueo `EXPIRED` no podrá confirmarse ni reprogramarse; su turno queda libre para un bloqueo nuevo.
- **CA-4.5** — Al desactivar el recurso (spec 001, RF-9), los bloqueos `PENDING` ya vencidos no deberán bloquear la desactivación; los bloqueos `PENDING` vigentes y las reservas `CONFIRMED` futuras seguirán bloqueándola con conflicto.
- **CA-4.6** — La expiración no deberá aplicarse a reservas `CONFIRMED`: una reserva confirmada nunca vence por sí sola.

### RF-5 — Cancelación

- **CA-5.1** — Cuando el cliente cancela un bloqueo `PENDING` o una reserva `CONFIRMED` indicando su identificador y el email registrado, siempre que el turno aún no haya iniciado, el sistema deberá cambiar el estado a `CANCELLED`, liberar el turno de inmediato y conservar el registro con todos sus datos.
- **CA-5.2** — Si el email indicado no coincide, según CA-2.13, con el registrado, el sistema deberá rechazar la cancelación con error de solicitud inválida señalando el email, sin modificar la reserva.
- **CA-5.3** — Si la reserva ya está `CANCELLED`, el sistema deberá responder con éxito y el mismo estado sin cambios adicionales.
- **CA-5.4** — Si la reserva está `EXPIRED`, incluido un bloqueo `PENDING` cuya expiración ya se cumplió, el sistema deberá rechazar la cancelación con error de conflicto, conservando su estado `EXPIRED`.
- **CA-5.5** — Cuando un turno queda libre por cancelación, deberá mostrarse como disponible de inmediato y admitir un nuevo bloqueo en la siguiente solicitud.
- **CA-5.6** — La cancelación deberá seguir permitiéndose aunque el recurso esté inactivo.
- **CA-5.7** — Si el turno ya inició o su inicio no es posterior al momento de la cancelación, el sistema deberá rechazar la cancelación con error de conflicto sin modificar la reserva; un bloqueo `PENDING` en esa situación queda `EXPIRED` por expiración.

### RF-6 — Reprogramación de reserva confirmada

- **CA-6.1** — Cuando el cliente solicita reprogramar una reserva `CONFIRMED` cuyo turno aún no ha iniciado, indicando su identificador, su email y el inicio de otro turno generado del mismo recurso, el sistema deberá liberar el turno anterior y ocupar el nuevo en una sola operación atómica: si el turno nuevo no puede ocuparse, el turno original permanece `CONFIRMED` y ocupado sin cambios.
- **CA-6.2** — La reserva deberá conservar su identificador, su estado `CONFIRMED` y los datos del cliente; solo cambiará su turno y se registrarán el momento del cambio y el turno anterior.
- **CA-6.3** — Si el email no coincide, según CA-2.13, con el registrado, el sistema deberá rechazar la operación con error de solicitud inválida señalando el email, sin modificar nada.
- **CA-6.4** — El nuevo turno deberá ser un turno generado vigente del mismo recurso, futuro respecto del momento de la solicitud y dentro de la ventana de anticipación de CA-9.6; si no cumple, el sistema deberá rechazar la operación con error de solicitud inválida.
- **CA-6.5** — Si el nuevo turno pertenece a otro recurso, el sistema deberá rechazar la operación con error de solicitud inválida; la reprogramación solo opera dentro del mismo recurso.
- **CA-6.6** — Si el nuevo turno está ocupado por otro bloqueo `PENDING` vigente o reserva `CONFIRMED`, el sistema deberá rechazar la operación con error de conflicto (con la sugerencia de RF-8 cuando aplique), sin liberar el turno original.
- **CA-6.7** — Si el nuevo turno coincide con el turno actual de la reserva, el sistema deberá responder con éxito sin cambios.
- **CA-6.8** — Solo podrá reprogramarse una reserva `CONFIRMED`; si está `PENDING`, `CANCELLED` o `EXPIRED`, el sistema deberá rechazar la operación con error de conflicto.
- **CA-6.9** — Si dos reprogramaciones simultáneas apuntan al mismo turno destino, como máximo una deberá ocuparlo; la otra deberá recibir error de conflicto y conservar su turno original.
- **CA-6.10** — Si el turno actual de la reserva ya inició o su inicio no es posterior al momento de la solicitud, el sistema deberá rechazar la reprogramación con error de conflicto sin modificar la reserva, preservando el historial.

### RF-7 — Listado de reservas de un recurso

- **CA-7.1** — Cuando el administrador consulta un recurso con una fecha inicial y una fecha final, el sistema deberá devolver todas las reservas cuyo turno se solape con el rango, en cualquier estado (`PENDING`, `CONFIRMED`, `CANCELLED` o `EXPIRED`), ordenadas por inicio ascendente de forma estable.
- **CA-7.2** — Cada reserva del listado deberá incluir su turno (inicio y fin en UTC), su estado, los datos de contacto del cliente (nombre y email; teléfono y nota cuando existan) y las fechas de gestión disponibles.
- **CA-7.3** — El sistema deberá interpretar el rango en la zona horaria del recurso y rechazar con error de solicitud inválida si la fecha final es anterior a la inicial o si la fecha final está más de 30 días naturales después de la fecha inicial.
- **CA-7.4** — Un bloqueo `PENDING` vencido deberá aparecer como `EXPIRED` en el listado.
- **CA-7.5** — Si el recurso no existe, el sistema deberá responder con error de recurso no encontrado; si está inactivo, deberá permitir el listado para conservar la auditoría de su historial.
- **CA-7.6** — Si no hay reservas en el rango, el sistema deberá devolver una lista vacía, no un error.
- **CA-7.7** — El listado no deberá exponer información distinta de la descrita en CA-7.2.

### RF-8 — Exclusividad de turno y colisiones simultáneas

- **CA-8.1** — En todo momento, un turno de un recurso podrá estar ocupado por como máximo un bloqueo `PENDING` vigente o una reserva `CONFIRMED`. La ocupación se determina por solapamiento de intervalos `[inicio, fin)`. La capacidad del recurso es informativa y no habilita más de un ocupante por turno.
- **CA-8.2** — Cuando dos o más solicitudes intentan ocupar el mismo turno en el mismo instante (crear bloqueo, confirmar o reprogramar), como máximo una deberá conseguir la ocupación; las demás deberán recibir error de conflicto sin crear ni modificar reservas.
- **CA-8.3** — La exclusividad no deberá depender de una comprobación previa aislada: deberá sostenerse aunque las solicitudes se crucen entre la verificación y el registro, y ante cualquier fallo del control de concurrencia la persistencia deberá seguir impidiendo dos ocupantes vigentes del mismo turno.
- **CA-8.4** — La respuesta de conflicto por turno ocupado deberá usar el formato uniforme de error, indicar que el turno ya no está disponible y nunca identificar a la persona ni a la reserva que lo ocupa.
- **CA-8.5** — Cuando el turno en conflicto pertenezca a un día local del recurso con al menos un turno disponible de inicio posterior al turno en conflicto, la respuesta de conflicto deberá incluir como sugerencia informativa el turno disponible más próximo en orden cronológico dentro de ese mismo día, con su inicio y fin en UTC. La sugerencia considera únicamente turnos posteriores, nunca anteriores.
- **CA-8.6** — La sugerencia es solo informativa: no crea bloqueo ni reserva, no garantiza disponibilidad y puede devolver conflicto si otro cliente ocupa ese turno antes del reintento; si no existe un turno disponible posterior en ese día, el conflicto se devuelve igualmente sin sugerencia. La sugerencia solo aplica a conflictos por turno ocupado; un conflicto por recurso inactivo se devuelve sin sugerencia.
- **CA-8.7** — Cuando dos solicitudes simultáneas piden turnos distintos del mismo recurso, ambas deberán poder tener éxito; la exclusividad es por turno, no por recurso.
- **CA-8.8** — Cuando dos transiciones compiten sobre la misma reserva existente, el sistema deberá aplicar como máximo una transición válida y las demás deberán recibir conflicto o respuesta idempotente según el estado resultante, nunca un estado intermedio ni dos ocupantes del turno.
- **CA-8.9** — El límite de un bloqueo `PENDING` vigente por email (CA-2.11) deberá sostenerse aunque dos solicitudes simultáneas del mismo email pidan turnos distintos: como máximo una deberá crear bloqueo y la otra deberá recibir error de conflicto.

### RF-9 — Elegibilidad del turno y del recurso

- **CA-9.1** — El sistema deberá derivar los turnos ofrecidos siempre desde la configuración vigente del recurso conforme a la spec 001 (horario semanal, zona horaria, duración fija, margen y reglas de cambio de horario), sin almacenar turnos que puedan quedar desactualizados.
- **CA-9.2** — Cuando el inicio solicitado caiga en el margen entre turnos, fuera de la franja de atención, en un día cerrado, en una hora local inexistente por cambio de horario de verano o no coincida con un turno generado, el sistema deberá rechazarlo con error de solicitud inválida.
- **CA-9.3** — Cuando una hora local se repita por cambio de horario de verano, solo la primera ocurrencia constituirá turno reservable, coherente con la spec 001 (CA-4.5).
- **CA-9.4** — Si el recurso no existe, el sistema deberá responder con error de recurso no encontrado en cualquier operación que lo referencie (consulta de disponibilidad, creación de bloqueo, confirmación, reprogramación o listado).
- **CA-9.5** — Mientras el recurso esté inactivo, el sistema deberá rechazar con error de conflicto la consulta de disponibilidad, la creación de bloqueos, la confirmación y la reprogramación; la cancelación y el listado de reservas seguirán permitidos conforme a RF-5 y RF-7.
- **CA-9.6** — El sistema deberá rechazar con error de solicitud inválida todo turno cuyo inicio quede fuera de la ventana de 31 días naturales contada desde la fecha local actual del recurso, tomando el día actual como primer día de la ventana. La ventana deberá coincidir con la de la consulta de disponibilidad (CA-1.8).

### RF-10 — Estados e historial de la reserva

- **CA-10.1** — Los únicos estados de una reserva son `PENDING`, `CONFIRMED`, `CANCELLED` y `EXPIRED`.
- **CA-10.2** — Las transiciones válidas son: `PENDING → CONFIRMED`, `PENDING → EXPIRED`, `PENDING → CANCELLED`, `CONFIRMED → CANCELLED` y `CONFIRMED → CONFIRMED` (reprogramación). Cualquier otra transición deberá rechazarse con error de conflicto o responderse de forma idempotente según RF-3 y RF-5.
- **CA-10.3** — El sistema deberá registrar en UTC la fecha y hora de creación, la expiración (cuando corresponda), la confirmación, la cancelación y la última reprogramación junto con el turno anterior. Solo se conserva el turno anterior de la última reprogramación; no se mantiene el historial completo de reprogramaciones sucesivas.
- **CA-10.4** — El sistema nunca deberá eliminar físicamente una reserva; las reservas `CANCELLED` y `EXPIRED` se conservan y son consultables mediante el listado.
- **CA-10.5** — Los datos del cliente registrados en la reserva nunca cambian por confirmar, cancelar ni reprogramar.

### RF-11 — Errores uniformes

- **CA-11.1** — Todo error de esta funcionalidad deberá devolverse con el formato único de error definido en la constitución, con código y mensaje legibles.
- **CA-11.2** — Cuando la causa sea un dato inválido, un turno no elegible, pasado o fuera de la ventana de anticipación, un rango inválido o un email que no coincide, el sistema deberá responder con error de solicitud inválida e identificar los campos afectados.
- **CA-11.3** — Cuando la causa sea un recurso o una reserva inexistente, el sistema deberá responder con error de no encontrado.
- **CA-11.4** — Cuando la causa sea un turno ocupado, un recurso inactivo, un bloqueo vencido o un turno ya iniciado al confirmar, reprogramar o cancelar, una reprogramación o cancelación de una reserva cuyo turno ya inició, un bloqueo `PENDING` vigente ya existente para el mismo email, o una transición de estado no permitida, el sistema deberá responder con error de conflicto.
- **CA-11.5** — La respuesta de conflicto por turno ocupado nunca deberá incluir datos personales ni el identificador de la reserva que ocupa el turno.

### RF-12 — Configuración de la expiración de los bloqueos

- **CA-12.1** — La duración de un bloqueo `PENDING` deberá ser de 5 minutos por defecto, contados desde su creación.
- **CA-12.2** — El sistema deberá permitir configurar un único valor global de duración de bloqueo, leído al iniciar la aplicación, sin roles, interfaz de administración ni recarga en caliente en esta versión.
- **CA-12.3** — El valor configurado deberá ser mayor que cero; un valor menor o igual a cero deberá rechazarse y no podrá quedar activo.
- **CA-12.4** — Al crearse cada bloqueo, el sistema deberá fijar y registrar su expiración con el valor vigente en ese momento, sin que pueda superar el inicio del turno según CA-2.14; los cambios posteriores de configuración solo afectarán a bloqueos creados después de reiniciar la aplicación.
- **CA-12.5** — Un cambio de configuración no deberá alterar, acortar ni alargar bloqueos ya existentes ni reservas confirmadas.
- **CA-12.6** — Un cambio del valor configurado deberá aplicarse al reiniciar la aplicación, nunca durante su ejecución.

## Requisitos no funcionales

- **RNF-1 — Concurrencia estricta.** Nunca pueden coexistir dos ocupantes vigentes del mismo turno. Toda creación de bloqueo, confirmación, cancelación, reprogramación y expiración efectiva debe ser atómica respecto de las demás operaciones sobre el mismo turno o la misma reserva. El límite de un bloqueo `PENDING` vigente por email también debe sostenerse ante solicitudes simultáneas. La garantía no debe depender solo de la validación previa: necesita control de concurrencia y una restricción de integridad en la persistencia.
- **RNF-2 — Tiempo en UTC.** Toda fecha y hora se almacena, procesa y valida en UTC; la conversión a la zona del usuario ocurre en el cliente. Las fechas de rango se interpretan en la zona horaria del recurso.
- **RNF-3 — Contrato de errores.** Todos los errores usan el formato JSON uniforme de la constitución; nunca se expone la representación interna de los datos ni la identidad de un ocupante.
- **RNF-4 — Atomicidad.** Ninguna operación (en especial la reprogramación) puede quedar parcialmente aplicada.
- **RNF-5 — Rendimiento.** La consulta de disponibilidad de hasta 31 días y las operaciones de creación, confirmación, cancelación, reprogramación y listado deben responder en menos de 500 ms con hasta 1.000 reservas existentes en el rango consultado.
- **RNF-6 — Pruebas obligatorias.** Deben existir pruebas automatizadas de: consulta de disponibilidad (disponible, ocupado, pasado excluido, rango inválido, recurso inactivo), expiración y liberación del turno, expiración acotada al inicio del turno, confirmación antes y después del vencimiento, confirmación de un turno ya iniciado, cancelación y reprogramación de turnos ya iniciados, cancelación idempotente, reprogramación atómica (destino ocupado conserva el original), listado por rango, límite de un bloqueo `PENDING` vigente por email, ventana de anticipación de 31 días, colisiones simultáneas de solicitudes sobre el mismo turno (con hilos sincronizados) y comportamiento ante cambios de horario de verano. No se cierra la funcionalidad con pruebas en rojo.
- **RNF-7 — Tiempo verificable.** El comportamiento dependiente del tiempo (expiración, turnos pasados, ventana de anticipación) debe poder verificarse de forma determinista con reloj controlado, sin esperas reales.
- **RNF-8 — Idioma.** Interfaz y documentación en español; identificadores de código en inglés.
- **RNF-9 — Sin dependencias externas.** No se requieren pagos, notificaciones ni servicios externos para esta funcionalidad.
- **RNF-10 — Datos personales mínimos.** Solo se almacenan nombre, email y, opcionalmente, teléfono y nota del cliente. El email no se verifica en esta versión. Los datos del cliente solo se muestran en el listado del administrador; en disponibilidad y respuestas de conflicto nunca se exponen.
- **RNF-11 — Coherencia con la spec 001.** La configuración y desactivación de recursos siguen rigiendo igual; los bloqueos `PENDING` vigentes y las reservas `CONFIRMED` futuras cuentan como reservas futuras para bloquear la desactivación. La capacidad del recurso no limita ocupantes por turno en esta versión.

## Casos límite

- Rango con fecha final igual a la fecha inicial + 30 días → aceptado; + 31 días → rechazo por solicitud inválida.
- Rango con fecha final anterior a la fecha inicial → rechazo.
- Rango que comienza en el pasado → se devuelven solo los turnos futuros, sin error.
- Consulta de un día cerrado → lista vacía sin error.
- Turno generado cuyo inicio ya pasó o coincide con el momento de la consulta → se excluye de la disponibilidad; intentar bloquearlo → rechazo.
- Inicio que no coincide con la grilla (por ejemplo 09:15 cuando los turnos son 09:00 y 09:30) → rechazo.
- Inicio dentro del margen entre turnos → rechazo.
- Turno en hora local inexistente por cambio de horario de verano → no es turno, rechazo; hora repetida → solo la primera ocurrencia es reservable.
- Turno con inicio exactamente igual al momento de la solicitud → se considera pasado y se rechaza.
- Turno dentro de la ventana de 31 días → aceptado; turno a 32 días de anticipación → rechazo.
- Recurso inexistente → error de no encontrado en disponibilidad, bloqueo, confirmación, reprogramación y listado.
- Recurso inactivo → conflicto en disponibilidad, creación de bloqueo, confirmación y reprogramación; permitido en cancelación y listado; el conflicto se devuelve sin sugerencia de turno.
- Disponibilidad de un turno ocupado → aparece como ocupado sin ningún dato de la reserva que lo ocupa.
- Turno con único antecedente `CANCELLED` o `EXPIRED` → aparece disponible y admite nuevo bloqueo.
- Recurso con capacidad mayor que uno y turno ya ocupado → el segundo intento recibe conflicto; la capacidad no permite dos ocupantes.
- Nombre de 100 caracteres → aceptado; 101 → rechazo.
- Email de 150 caracteres → aceptado; 151 → rechazo.
- Teléfono de 30 caracteres → aceptado; 31 → rechazo.
- Nota de 500 caracteres → aceptada; 501 → rechazo.
- Nombre compuesto solo por espacios → rechazo.
- Bloqueo `PENDING` con expiración cumplida y aún sin marca explícita → aparece disponible y no bloquea la desactivación; al detectarlo queda `EXPIRED`.
- Confirmar un bloqueo en el instante exacto de su expiración o del inicio de su turno → conflicto y queda `EXPIRED`.
- Confirmar un bloqueo cuyo turno ya inició aunque la expiración configurada no se haya alcanzado → conflicto y queda `EXPIRED`.
- Bloqueo creado con una duración configurada mayor que el tiempo hasta el inicio del turno → su expiración se fija en el inicio del turno.
- Cancelar un bloqueo o reserva cuyo turno ya inició o inicia en el instante de la solicitud → conflicto sin cambios; el bloqueo `PENDING` queda `EXPIRED`.
- Reprogramar una reserva `CONFIRMED` cuyo turno ya inició → conflicto sin cambios.
- Confirmar un bloqueo `PENDING` vigente → `CONFIRMED`.
- Confirmar dos veces el mismo bloqueo → éxito idempotente con el mismo estado.
- Confirmar un bloqueo `CANCELLED` o `EXPIRED` → conflicto.
- Confirmar, cancelar o reprogramar con email distinto del registrado → rechazo sin cambios.
- Confirmar, cancelar o reprogramar con el mismo email escrito con otras mayúsculas o con espacios al inicio o al final → se considera el mismo email.
- Crear un segundo bloqueo `PENDING` vigente con el mismo email → conflicto; tras vencer o cancelar el primero → permitido.
- Dos solicitudes simultáneas del mismo email a turnos distintos → como máximo una crea bloqueo.
- Cancelar un bloqueo `PENDING` → libera el turno de inmediato y admite nuevo bloqueo.
- Cancelar una reserva `CONFIRMED` → libera el turno y conserva la reserva `CANCELLED`.
- Cancelar dos veces → éxito idempotente sin cambios.
- Cancelar una reserva `EXPIRED` → conflicto conservando `EXPIRED`.
- Dos bloqueos simultáneos sobre el mismo turno → como máximo uno se crea; los demás reciben conflicto.
- Creación de bloqueo, confirmación y reprogramación compitiendo por el mismo turno → un solo ocupante vigente.
- Dos solicitudes simultáneas sobre turnos distintos del mismo recurso → ambas pueden tener éxito.
- Conflicto en un turno con un turno libre posterior en el mismo día local → conflicto con sugerencia del más próximo; sin turnos libres posteriores → conflicto sin sugerencia; con turnos libres solo anteriores → conflicto sin sugerencia.
- La sugerencia de un conflicto es tomada por otro cliente antes del reintento → el reintento recibe conflicto normal.
- Bloqueo `PENDING` que vence a los 5 minutos por defecto.
- Cambio de la configuración de expiración → los bloqueos ya creados conservan la expiración con la que nacieron; el nuevo valor aplica tras reiniciar.
- Valor configurado de expiración igual a cero o negativo → rechazado.
- Reprogramar una reserva `CONFIRMED` a un turno libre → sigue `CONFIRMED`, libera el turno anterior y ocupa el nuevo.
- Reprogramar a un turno ocupado → conflicto, conserva el turno original.
- Reprogramar a un turno a más de 31 días de anticipación → rechazo, conserva el turno original.
- Reprogramar al mismo turno → éxito sin cambios.
- Reprogramar una reserva `PENDING`, `CANCELLED` o `EXPIRED` → conflicto.
- Reprogramar a un turno de otro recurso → rechazo.
- Dos reprogramaciones simultáneas al mismo turno destino → una gana; la otra recibe conflicto y conserva su turno original.
- Listado en rango sin reservas → lista vacía.
- Listado con reservas `CANCELLED`, `EXPIRED` y `PENDING` vencido → se incluyen, el vencido como `EXPIRED`.
- Desactivar un recurso con bloqueo `PENDING` vigente o reserva `CONFIRMED` futura → conflicto (spec 001).
- Desactivar un recurso cuyo único bloqueo futuro es un `PENDING` ya vencido → permitido; el bloqueo queda `EXPIRED`.

## Fuera de alcance

- Autenticación, cuentas de usuario y roles; verificación de email. La identidad del cliente es el email declarado en la reserva. El listado del administrador no está protegido por control de acceso en esta versión; se asume un despliegue en entorno controlado.
- Pagos, señas, reembolsos y facturación.
- Recordatorios, notificaciones o correos de confirmación.
- Múltiples ocupantes simultáneos por turno, incluso si la capacidad del recurso es mayor que uno.
- Reprogramación a otro recurso distinto del original.
- Reprogramación de bloqueos `PENDING` (solo se reprograman reservas `CONFIRMED`).
- Historial completo de reprogramaciones; solo se conserva el turno anterior de la última.
- Listado global de reservas, búsqueda por cliente, filtros por estado, paginación y ordenamiento configurable.
- Interfaz de administración, gestión de roles o recarga en caliente para la configuración global de expiración.
- Cancelación por parte del administrador en nombre del cliente.
- Auto-confirmación de bloqueos, expiración de reservas `CONFIRMED` o lista de espera.
- Cancelación o reprogramación de reservas cuyo turno ya inició (rechazadas para preservar la integridad del historial).
- Reservas recurrentes, turnos de duración variable o grupos.
- Feriados, cierres por mantenimiento, vacaciones y cualquier excepción al horario base (siguen fuera de alcance de la spec 001).
- Cambios de horario, duración, margen o zona horaria del recurso (siguen fuera de alcance de la spec 001).

## Criterios de finalización

- La especificación está aprobada.
- Todos los requisitos funcionales están implementados y verificados.
- Existen pruebas automatizadas de: consulta de disponibilidad con turnos libres, ocupados, pasados excluidos, rangos inválidos y recurso inactivo; creación de bloqueo con datos válidos e inválidos; rechazo de turnos fuera de grilla, pasados, en margen, en hora local inexistente o fuera de la ventana de 31 días; límite de un bloqueo `PENDING` vigente por email; confirmación antes y después del vencimiento e idempotencia; expiración y liberación del turno; cancelación idempotente y liberación; reprogramación atómica con destino libre y ocupado; listado por rango con todos los estados; errores uniformes con los códigos definidos; configuración de la expiración.
- Existe una prueba que simula solicitudes simultáneas de bloqueo sobre el mismo turno y demuestra que solo una ocupa el turno y las demás reciben conflicto.
- Existe una prueba que demuestra que dos solicitudes simultáneas del mismo email no crean dos bloqueos `PENDING` vigentes.
- Existe una prueba que simula confirmación/reprogramación compitiendo con otro intento de ocupar el mismo turno y demuestra que nunca hay dos ocupantes vigentes.
- Existe una prueba que demuestra que la reprogramación fallida conserva íntegro el turno original.
- Existe una prueba que demuestra que un bloqueo vencido no bloquea la desactivación del recurso.
- Existe una prueba que demuestra que un bloqueo con expiración configurada mayor que el tiempo hasta el turno expira en el inicio del turno, y que no puede confirmarse ni cancelarse una reserva cuyo turno ya inició.
- Existe una prueba que demuestra que la capacidad mayor que uno no habilita dos ocupantes del mismo turno.
- Existe una prueba que demuestra que la expiración se fija al crear el bloqueo y no cambia con modificaciones posteriores de configuración.
- La suite completa de pruebas del backend está en verde.
- `MEMORY.md` está actualizado con el estado y las decisiones tomadas.
