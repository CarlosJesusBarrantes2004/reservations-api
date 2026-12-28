# Especificación 004 — Interfaz web de gestión de recursos y reservas

## Contexto y objetivo

Las especificaciones 001, 002 y 003 dejaron disponible una API REST completa para administrar recursos reservables, consultar disponibilidad, crear bloqueos temporales `PENDING`, confirmarlos, cancelarlos, reprogramarlos, listar reservas por recurso y rango de fechas, consultar el detalle individual y revisar el historial cronológico de eventos. Sin embargo, el cliente web (`client/`) sigue siendo una plantilla inicial sin funcionalidad de negocio: no permite operar ninguna de esas capacidades ni presentar al usuario los resultados, errores o estados del ciclo de vida.

Esta funcionalidad convierte al cliente web en una interfaz usable, clara y responsiva conectada exclusivamente a la API existente, sin modificar el backend ni duplicar sus reglas de negocio. Su objetivo es cubrir el recorrido completo de un negocio de reservas:

1. Gestionar recursos reservables: listarlos, consultar su detalle, crearlos y desactivarlos, mostrando de forma inequívoca sus horarios y su zona horaria.
2. Consultar la disponibilidad de un recurso en un rango de fechas y presentar los turnos libres u ocupados en la hora local del recurso, sin exponer datos del ocupante, además de permitir crear una reserva temporal `PENDING` con una cuenta regresiva visible de expiración.
3. Traducir a mensajes claros y accionables los errores de conflicto (`409`), incluidos el turno ocupado con turno sugerido cuando exista y el límite de una reserva pendiente por email, así como los errores de validación (`400`) y de recurso no encontrado (`404`).
4. Permitir confirmar, cancelar y reprogramar una reserva con retroalimentación visual clara, prevención de envíos duplicados y comportamiento coherente ante respuestas idempotentes o errores.
5. Consultar las reservas de un recurso por rango de fechas, abrir el detalle individual de una reserva y mostrar su historial cronológico de eventos, destacando `CREATED`, `CONFIRMED`, `CANCELLED`, `RESCHEDULED` con turno anterior y nuevo, y `EXPIRED`, sin mostrar datos personales en el historial.
6. Ofrecer estados de carga, vacío, error de red y reintento en todas las vistas, con pruebas automatizadas de cliente y un diseño limpio, responsivo y orientado a portafolio.

A los efectos de esta especificación, «el sistema» se refiere a la interfaz web del cliente. El backend es la única fuente de verdad sobre disponibilidad, estados, expiraciones, conflictos y validaciones de negocio.

## Usuarios

- **Administrador del negocio:** gestiona recursos reservables, consulta disponibilidad, listado de reservas e historial, y supervisa el estado de la agenda desde el navegador.
- **Cliente final:** consulta turnos disponibles, crea un bloqueo temporal, confirma, cancela o reprograma su reserva y sigue el estado de su reserva desde la interfaz.
- **Operador o responsable del negocio:** necesita entender qué ocurrió cuando una operación es rechazada o cuando una reserva cambia de estado, mediante mensajes claros y un historial comprensible.
- **Responsable técnico del proyecto:** requiere que la interfaz consuma la API existente sin lógica de negocio duplicada, que sea mantenible, responsiva, accesible y que cuente con pruebas automatizadas.

## Historias de usuario

- **HU-1** — Como administrador quiero listar y consultar los recursos reservables con sus horarios y zona horaria para saber qué ofrece el negocio y cómo está configurado.
- **HU-2** — Como administrador quiero crear un recurso completando sus datos, horario semanal, duración de turno y margen para incorporarlo a la agenda.
- **HU-3** — Como administrador quiero desactivar un recurso con confirmación previa y recibir una explicación clara si no es posible para dejar de ofrecerlo sin perder su información.
- **HU-4** — Como cliente quiero consultar los turnos libres y ocupados de un recurso en un rango de fechas, expresados en la hora local del recurso, para elegir un horario sin ver quién ocupa los demás turnos.
- **HU-5** — Como cliente quiero crear una reserva temporal `PENDING` y ver cuánto tiempo queda antes de que expire para decidir si la confirmo.
- **HU-6** — Como cliente quiero entender de inmediato si un turno se ocupó, si ya tengo otra reserva pendiente o si algún dato es inválido, y saber qué puedo hacer a continuación.
- **HU-7** — Como cliente quiero confirmar, cancelar o reprogramar mi reserva con confirmación visual clara y sin miedo a duplicar la operación al pulsar varias veces.
- **HU-8** — Como administrador quiero consultar las reservas de un recurso en un rango de fechas y abrir el detalle individual de cualquiera de ellas para gestionar la agenda.
- **HU-9** — Como administrador o cliente quiero ver el historial cronológico de una reserva, incluidos los cambios de turno y su expiración, para comprender cómo llegó a su estado actual sin exponer datos personales en el historial.
- **HU-10** — Como usuario quiero que la interfaz me indique claramente cuándo está cargando, cuándo no hay resultados y cuándo falló la conexión, con opción de reintentar, para no confundir ausencia de datos con errores.

## Requisitos funcionales

### RF-1 — Listado de recursos reservables

La interfaz deberá mostrar los recursos reservables disponibles desde la API existente, con su estado visible, un filtro simple por estado y acceso a su detalle.

- **CA-1.1** — Cuando el usuario acceda a la gestión de recursos, el sistema deberá solicitar y mostrar el listado de recursos con al menos nombre, tipo, capacidad y estado activo o inactivo, ofreciendo un filtro simple para ver recursos activos, inactivos o todos y mostrando los activos por defecto.
- **CA-1.2** — El sistema deberá mostrar cada recurso como una tarjeta o fila claramente seleccionable que permita abrir su detalle.
- **CA-1.3** — Cuando el usuario cambie el filtro entre activos, inactivos o todos, el sistema deberá actualizar el listado según la opción seleccionada, diferenciar visualmente el estado de cada recurso y no presentar un recurso inactivo como disponible para nuevas reservas.
- **CA-1.4** — Cuando el listado no contenga recursos para el filtro seleccionado, el sistema deberá mostrar un estado vacío con un mensaje explicativo y una acción para crear un recurso.
- **CA-1.5** — Mientras el listado se esté cargando, el sistema deberá mostrar un indicador de carga y no presentar datos incompletos o de una carga anterior como si fueran actuales.
- **CA-1.6** — Si la carga del listado falla por un error de red o del servidor, entonces el sistema deberá mostrar un mensaje de error comprensible y una acción para reintentar la carga.

### RF-2 — Detalle de recurso

La interfaz deberá mostrar toda la información relevante de un recurso, haciendo especial énfasis en sus horarios y zona horaria.

- **CA-2.1** — Cuando el usuario seleccione un recurso existente, el sistema deberá mostrar su nombre, tipo, capacidad, ubicación y descripción cuando existan, estado activo o inactivo, zona horaria, duración de turno, margen entre turnos y fechas de gestión disponibles.
- **CA-2.2** — El sistema deberá presentar el horario semanal en español, indicando para cada día si está cerrado o, si está abierto, su hora de apertura y cierre en la zona horaria del recurso.
- **CA-2.3** — El sistema deberá mostrar de forma explícita el identificador de la zona horaria del recurso junto a sus horarios, de modo que el usuario no confunda la hora local del recurso con la hora de su propio dispositivo.
- **CA-2.4** — Cuando el recurso esté inactivo, el sistema deberá indicarlo claramente y no ofrecer acciones de reserva o desactivación sobre él.
- **CA-2.5** — El sistema deberá ofrecer accesos directos a las vistas de disponibilidad y de reservas del recurso cuando la API permita operar sobre él en el contexto mostrado.
- **CA-2.6** — Si el recurso solicitado no existe, entonces el sistema deberá mostrar un estado de recurso no encontrado con un mensaje claro y una acción para volver al listado, sin presentar datos de otro recurso.

### RF-3 — Alta de recurso reservable

La interfaz deberá permitir crear un recurso reservable mediante un formulario comprensible y conectado a la API existente.

- **CA-3.1** — Cuando el usuario solicite crear un recurso, el sistema deberá mostrar un formulario con los campos nombre, tipo, capacidad, ubicación, descripción, zona horaria, duración de turno, margen entre turnos y horario semanal.
- **CA-3.2** — El formulario deberá permitir seleccionar el tipo entre las opciones admitidas por la API y configurar cada día de la semana como abierto con hora de apertura y cierre, o como cerrado.
- **CA-3.3** — El formulario deberá indicar los campos obligatorios y las restricciones básicas de formato y longitud antes del envío, sin sustituir la validación del servidor.
- **CA-3.4** — Mientras el envío esté en curso, el sistema deberá mostrar un indicador de progreso y evitar envíos duplicados del mismo formulario.
- **CA-3.5** — Cuando la creación finalice correctamente, el sistema deberá mostrar una confirmación visual del recurso creado y permitir acceder a su detalle.
- **CA-3.6** — Si la creación es rechazada por datos inválidos, entonces el sistema deberá conservar los valores introducidos, mostrar el mensaje general y asociar cada error de campo al campo correspondiente.
- **CA-3.7** — Si la creación es rechazada porque ya existe un recurso con el mismo nombre, entonces el sistema deberá mostrar un mensaje claro de conflicto, conservar el formulario y no presentar el recurso como creado.
- **CA-3.8** — Si la creación falla por un error de red o del servidor, entonces el sistema deberá conservar los datos introducidos, informar que no se pudo completar la operación y permitir reintentar.

### RF-4 — Desactivación de recurso

La interfaz deberá permitir desactivar un recurso activo con confirmación previa y manejo explícito de conflictos.

- **CA-4.1** — Cuando el usuario solicite desactivar un recurso activo, el sistema deberá solicitar una confirmación explícita antes de enviar la operación.
- **CA-4.2** — Mientras la desactivación esté en curso, el sistema deberá mostrar un indicador de progreso y evitar envíos duplicados.
- **CA-4.3** — Cuando la desactivación finalice correctamente, el sistema deberá actualizar el estado del recurso a inactivo y mostrar una confirmación visual.
- **CA-4.4** — Si la desactivación es rechazada porque el recurso tiene reservas futuras `PENDING` o `CONFIRMED`, entonces el sistema deberá explicar el motivo en lenguaje comprensible, conservar el recurso como activo y no sugerir que la operación se completó.
- **CA-4.5** — Si el recurso ya estaba inactivo o la operación resulta idempotente, entonces el sistema deberá mostrar el estado inactivo resultante y una retroalimentación coherente sin duplicar acciones ni errores.
- **CA-4.6** — Si la desactivación falla por un error de red o del servidor, entonces el sistema deberá informar que no se pudo completar y permitir reintentar sin asumir que el recurso quedó inactivo.

### RF-5 — Consulta de disponibilidad en hora local del recurso

La interfaz deberá consultar y presentar la disponibilidad de un recurso para un rango de fechas, expresada en la zona horaria del recurso y sin datos del ocupante.

- **CA-5.1** — Cuando el usuario acceda a la disponibilidad de un recurso, el sistema deberá solicitar un rango de fechas inicial y final y mostrar la zona horaria en la que se interpretan y presentan los turnos.
- **CA-5.2** — Cuando el rango sea válido, el sistema deberá mostrar los turnos devueltos por la API agrupados o identificados por día local del recurso, con su hora de inicio y fin en la zona horaria del recurso y su estado como libre u ocupado.
- **CA-5.3** — El sistema deberá diferenciar visualmente los turnos libres de los ocupados y permitir seleccionar únicamente turnos libres para iniciar una reserva.
- **CA-5.4** — Mientras el rango se esté consultando, el sistema deberá mostrar un indicador de carga y no mezclar resultados de una consulta anterior con los de la nueva.
- **CA-5.5** — Si el rango no contiene turnos, el día está cerrado o no hay turnos futuros, entonces el sistema deberá mostrar un estado vacío explicativo sin tratarlo como error.
- **CA-5.6** — Si el rango es inválido, el recurso está inactivo o el recurso no existe, entonces el sistema deberá mostrar el error correspondiente de forma clara, sin presentar turnos como disponibles.
- **CA-5.7** — El sistema deberá mostrar los turnos ocupados sin nombre, email, teléfono, nota, identificador de reserva ni ningún dato del ocupante.
- **CA-5.8** — Cuando el usuario cambie de recurso o de rango de fechas, el sistema deberá descartar visualmente los resultados anteriores y reflejar el nuevo contexto consultado.
- **CA-5.9** — Si la consulta de disponibilidad falla por un error de red o del servidor, entonces el sistema deberá mostrar un mensaje comprensible y una acción para reintentar la consulta.

### RF-6 — Creación de reserva temporal con cuenta regresiva

La interfaz deberá permitir crear una reserva temporal `PENDING` a partir de un turno libre y mostrar de forma visible su expiración.

- **CA-6.1** — Cuando el usuario seleccione un turno libre y solicite reservarlo, el sistema deberá mostrar un formulario con los datos del recurso y del turno en la hora local del recurso, y los campos nombre, email, teléfono y nota.
- **CA-6.2** — El formulario deberá indicar que nombre y email son obligatorios, que teléfono y nota son opcionales y mostrar las restricciones básicas de formato y longitud.
- **CA-6.3** — Mientras la creación esté en curso, el sistema deberá mostrar un indicador de progreso y evitar envíos duplicados.
- **CA-6.4** — Cuando la reserva se cree correctamente, el sistema deberá mostrar una confirmación visual con el identificador de la reserva, el estado `PENDING`, el turno reservado en la hora local del recurso y el momento de expiración.
- **CA-6.5** — Mientras la reserva permanezca en estado `PENDING` y vigente, el sistema deberá mostrar una cuenta regresiva visible que indique el tiempo restante hasta la expiración, actualizada de forma continua al menos cada segundo y basada en el momento de expiración informado por el servidor.
- **CA-6.6** — El sistema deberá mostrar la fecha y hora de expiración de forma explícita en la zona horaria del recurso además de la cuenta regresiva.
- **CA-6.7** — Cuando la cuenta regresiva llegue a cero, el sistema deberá indicar que el bloqueo temporal venció y no presentar la confirmación como una acción exitosa garantizada; cualquier acción posterior deberá reflejar la respuesta real del servidor.
- **CA-6.8** — Si la creación es rechazada por un conflicto, una validación o un error de recurso, entonces el sistema deberá aplicar el manejo de errores definido en RF-7 y RF-8, conservar los datos introducidos y no mostrar la reserva como creada.
- **CA-6.9** — Si la creación falla por un error de red o del servidor, entonces el sistema deberá informar que no se pudo confirmar el resultado, conservar los datos introducidos y permitir reintentar sin asumir que la reserva existe.

### RF-7 — Manejo claro de conflictos `409`

La interfaz deberá traducir los conflictos devueltos por la API a mensajes claros y acciones útiles, sin exponer datos del ocupante.

- **CA-7.1** — Cuando una operación reciba `409 Conflict` por turno ocupado, el sistema deberá mostrar un mensaje comprensible de que el turno ya no está disponible y no mostrar ningún dato del ocupante.
- **CA-7.2** — Donde la respuesta de conflicto por turno ocupado incluya un turno sugerido `suggestedSlot`, el sistema deberá mostrarlo convertido a la hora local del recurso, identificarlo como sugerencia informativa no garantizada y ofrecer una acción para seleccionarlo; cuando el usuario seleccione la sugerencia, el sistema deberá precargar directamente ese turno en el formulario de reserva.
- **CA-7.3** — El sistema no deberá crear ni modificar una reserva automáticamente al recibir, mostrar o precargar un turno sugerido.
- **CA-7.4** — Si el turno sugerido ya no está disponible en un intento posterior, entonces el sistema deberá mostrar el nuevo conflicto con el mismo tratamiento, incluyendo una nueva sugerencia solo si el servidor la devuelve.
- **CA-7.5** — Cuando una operación reciba `409 Conflict` por límite de reserva pendiente por email, el sistema deberá explicar que el email ya tiene una reserva `PENDING` vigente y que debe confirmarla, cancelarla o esperar su expiración antes de crear otra.
- **CA-7.6** — Cuando una operación reciba `409 Conflict` por recurso inactivo, recurso duplicado, desactivación bloqueada por reservas futuras, reserva vencida, turno ya iniciado o estado no permitido, el sistema deberá mostrar un mensaje específico y comprensible para esa causa, conservar el estado visual coherente con la respuesta y ofrecer la acción de reintento o actualización que corresponda.
- **CA-7.7** — Después de un conflicto que pueda haber dejado desactualizada la vista, el sistema deberá ofrecer o ejecutar la actualización de los datos afectados para reflejar el estado real del servidor, sin presentar datos obsoletos como vigentes.
- **CA-7.8** — El sistema nunca deberá mostrar mensajes técnicos crudos, trazas, códigos internos ilegibles ni datos personales del ocupante como explicación de un conflicto.

### RF-8 — Manejo de errores de validación y recurso no encontrado

La interfaz deberá presentar los errores `400` y `404` de forma comprensible y asociada al contexto del usuario.

- **CA-8.1** — Cuando una operación reciba `400 Bad Request` por validación, el sistema deberá mostrar el mensaje general devuelto por la API y asociar cada error de campo al campo correspondiente del formulario.
- **CA-8.2** — Cuando un error de validación afecte a un campo no visible en el formulario, el sistema deberá mostrar el mensaje como error general para que no pase desapercibido.
- **CA-8.3** — Después de un error de validación, el sistema deberá conservar los valores introducidos por el usuario para que pueda corregirlos sin volver a escribirlos.
- **CA-8.4** — Cuando una consulta de recurso, disponibilidad, reserva, historial o listado reciba `404 Not Found`, el sistema deberá mostrar un estado de no encontrado claro, sin datos inventados ni resultados de otra entidad, y ofrecer una acción para volver al contexto anterior.
- **CA-8.5** — Si la API devuelve un error con un formato inesperado o sin detalle de campos, entonces el sistema deberá mostrar un mensaje general comprensible y no interpretar la operación como exitosa.
- **CA-8.6** — El sistema deberá mostrar los errores en español y con un lenguaje orientado al usuario, sin exponer detalles internos del servidor.

### RF-9 — Consulta de reservas por recurso y rango de fechas

La interfaz deberá listar las reservas de un recurso en un rango de fechas para apoyar la gestión y la auditoría de la agenda.

- **CA-9.1** — Cuando el usuario acceda a las reservas de un recurso, el sistema deberá solicitar un rango de fechas inicial y final y consultar las reservas correspondientes.
- **CA-9.2** — El sistema deberá mostrar cada reserva con su turno en la hora local del recurso, su estado (`PENDING`, `CONFIRMED`, `CANCELLED` o `EXPIRED`), los datos de contacto disponibles y las fechas de gestión relevantes, ordenadas de forma coherente con la respuesta de la API.
- **CA-9.3** — El sistema deberá diferenciar visualmente los estados de reserva y ofrecer acceso al detalle individual y al historial de cada reserva.
- **CA-9.4** — Cuando el rango sea inválido, el recurso no exista o la consulta falle, el sistema deberá mostrar el error correspondiente; si el recurso está inactivo, deberá permitir el listado cuando la API lo permita y señalar su estado inactivo.
- **CA-9.5** — Si no hay reservas en el rango, el sistema deberá mostrar un estado vacío explicativo sin tratarlo como error.
- **CA-9.6** — Mientras el listado se esté cargando, el sistema deberá mostrar un indicador de carga y no mezclar resultados de rangos o recursos distintos.
- **CA-9.7** — Si la consulta falla por un error de red o del servidor, entonces el sistema deberá mostrar un mensaje comprensible y permitir reintentar.

### RF-10 — Detalle individual de la reserva

La interfaz deberá mostrar el detalle individual de una reserva consultada por su identificador.

- **CA-10.1** — Cuando el usuario abra el detalle de una reserva, el sistema deberá consultar la reserva por su identificador y mostrar su estado, turno, datos de contacto disponibles, fechas de gestión, expiración cuando exista y turno anterior cuando haya sido reprogramada.
- **CA-10.2** — Cuando el detalle se abra desde el contexto de un recurso, el sistema deberá presentar las fechas y horas en la zona horaria local del recurso; cuando se acceda directamente por el identificador de la reserva sin contexto de recurso, el sistema deberá presentar las fechas y horas en UTC, indicar explícitamente la zona horaria UTC y no inventar datos del recurso.
- **CA-10.3** — El sistema deberá ofrecer las acciones de confirmar, cancelar o reprogramar solo cuando el estado de la reserva y el contexto lo permitan; la reprogramación solo estará disponible cuando se haya navegado desde el contexto del recurso, y el sistema deberá explicar por qué no está disponible en los estados `CANCELLED` o `EXPIRED` o cuando falte el contexto del recurso.
- **CA-10.4** — El sistema deberá ofrecer acceso al historial cronológico de la reserva y permitir actualizar el detalle después de una acción o de un conflicto.
- **CA-10.5** — Mientras el detalle se esté cargando, el sistema deberá mostrar un indicador de carga; si la reserva no existe, deberá mostrar un estado de no encontrado; si falla la red o el servidor, deberá mostrar un error con reintento.
- **CA-10.6** — Si la reserva pertenece a un recurso inactivo, el sistema deberá seguir mostrando su detalle y su historial cuando la API los devuelva, indicando que el recurso está inactivo y limitando las acciones no permitidas.
- **CA-10.7** — Cuando se acceda directamente al detalle de una reserva sin contexto de recurso, el sistema deberá indicar que la reprogramación no está disponible por falta de contexto y ofrecer una acción para volver al listado de recursos y realizarla desde el recurso correspondiente.

### RF-11 — Acciones sobre la reserva: confirmar, cancelar y reprogramar

La interfaz deberá permitir ejecutar las transiciones válidas de una reserva con retroalimentación visual clara, prevención de duplicados y manejo explícito de errores e idempotencia.

- **CA-11.1** — Cuando el usuario solicite confirmar una reserva `PENDING`, el sistema deberá solicitar el email registrado en la reserva y mostrar una acción clara para completar la confirmación.
- **CA-11.2** — Cuando el usuario solicite cancelar una reserva `PENDING` o `CONFIRMED`, el sistema deberá solicitar el email registrado y una confirmación explícita de la acción antes de enviarla.
- **CA-11.3** — Cuando el usuario solicite reprogramar una reserva `CONFIRMED` desde el contexto del recurso, el sistema deberá solicitar el email registrado y permitir elegir un turno libre del mismo recurso dentro de la disponibilidad actual, mostrando el turno original y el nuevo turno en la hora local del recurso antes de enviar la acción; si el detalle se abrió directamente sin contexto de recurso, la reprogramación no deberá ofrecerse.
- **CA-11.4** — Mientras una acción esté en curso, el sistema deberá mostrar un indicador de progreso, deshabilitar el envío repetido de esa acción y no presentar el nuevo estado como aplicado hasta recibir una respuesta exitosa.
- **CA-11.5** — Cuando una acción finalice correctamente, el sistema deberá mostrar una confirmación visual, actualizar el estado y los datos de la reserva conforme a la respuesta del servidor y refrescar el historial cuando corresponda.
- **CA-11.6** — Si la confirmación de una reserva ya `CONFIRMED` o la cancelación de una reserva ya `CANCELLED` responde con éxito de forma idempotente, entonces el sistema deberá mostrar el estado resultante y una confirmación visual sin duplicar la reserva ni generar acciones adicionales.
- **CA-11.7** — Si la reprogramación al mismo turno responde con éxito, entonces el sistema deberá mostrar la confirmación sin presentar el turno como cambiado.
- **CA-11.8** — Si una acción es rechazada por email que no coincide, validación, recurso inexistente o estado/turno no permitido, entonces el sistema deberá mostrar el error correspondiente de forma clara, conservar el contexto de la reserva y no mostrar el estado rechazado como aplicado.
- **CA-11.9** — Si una reprogramación es rechazada porque el turno destino está ocupado, entonces el sistema deberá mostrar el conflicto y, cuando exista `suggestedSlot`, la sugerencia en hora local, conservar el turno original como vigente; al seleccionar la sugerencia, deberá precargarla como turno destino de la reprogramación sin aplicarla automáticamente y ofrecer actualizar la disponibilidad.
- **CA-11.10** — Si la acción falla por un error de red o del servidor, entonces el sistema deberá informar que no se pudo confirmar el resultado, no asumir el nuevo estado y permitir consultar de nuevo el detalle antes de reintentar.
- **CA-11.11** — El sistema deberá impedir visualmente iniciar acciones incompatibles con el estado actual mostrado de la reserva, sin dejar de manejar de forma coherente un conflicto de estado devuelto por el servidor por una vista desactualizada.

### RF-12 — Historial cronológico de eventos de la reserva

La interfaz deberá mostrar el historial de una reserva en orden cronológico ascendente, destacando cada tipo de evento y sin exponer datos personales.

- **CA-12.1** — Cuando el usuario abra el historial de una reserva existente, el sistema deberá consultar y mostrar todos los eventos en el orden cronológico ascendente devuelto por la API, conservando el orden relativo cuando dos eventos compartan marca de tiempo.
- **CA-12.2** — El sistema deberá identificar claramente cada evento con una etiqueta en español y un elemento visual diferenciado para `CREATED`, `CONFIRMED`, `CANCELLED`, `RESCHEDULED` y `EXPIRED`.
- **CA-12.3** — Cada evento deberá mostrar su fecha y hora con la zona horaria explícita, sus estados origen y destino cuando correspondan y el turno asociado en la hora local del recurso cuando el historial se abra desde el contexto del recurso; si se accede directamente por el identificador sin contexto de recurso, las fechas y horas se mostrarán en UTC con esa zona indicada explícitamente.
- **CA-12.4** — Para un evento `RESCHEDULED`, el sistema deberá mostrar de forma destacada el turno anterior y el turno nuevo, ambos en la hora local del recurso cuando exista contexto de recurso o en UTC con esa zona indicada explícitamente en acceso directo.
- **CA-12.5** — El sistema deberá mostrar de forma destacada la transición asociada a `CREATED` (sin estado origen, destino `PENDING`), `CONFIRMED` (`PENDING` a `CONFIRMED`), `CANCELLED` (origen correspondiente a `CANCELLED`) y `EXPIRED` (`PENDING` a `EXPIRED`).
- **CA-12.6** — El historial no deberá mostrar nombre, email, teléfono ni nota de la reserva, incluso si la vista de detalle los muestra en otra sección; si la respuesta del historial contuviera campos personales inesperados, el sistema deberá ignorarlos y no renderizarlos.
- **CA-12.7** — Si el historial de una reserva existente está vacío, el sistema deberá mostrar un estado vacío explicativo sin tratarlo como error ni reconstruir eventos.
- **CA-12.8** — Si la reserva no existe, el sistema deberá mostrar un estado de no encontrado; si la consulta falla por red o servidor, deberá mostrar un error con opción de reintentar.

### RF-13 — Estados de carga, vacío, error de red y reintento transversales

La interfaz deberá manejar de forma consistente los estados de carga, vacío y error en todas las vistas que consultan o modifican datos.

- **CA-13.1** — Mientras cualquier vista espere una respuesta de la API, el sistema deberá mostrar un indicador de carga identificable y evitar mostrar contenido desactualizado como si correspondiera a la nueva solicitud.
- **CA-13.2** — Cuando una consulta exitosa no devuelva elementos, el sistema deberá mostrar un estado vacío específico para la vista, con un mensaje comprensible y, cuando aplique, una acción siguiente.
- **CA-13.3** — Cuando una solicitud falle sin respuesta HTTP, por timeout o por un error del servidor, el sistema deberá diferenciarlo de los errores de validación o conflicto, mostrar un mensaje de error de conexión o servicio y ofrecer una acción para reintentar.
- **CA-13.4** — Al reintentar una consulta, el sistema deberá mostrar de nuevo el estado de carga y reflejar el resultado exitoso o fallido de la nueva solicitud.
- **CA-13.5** — Cuando una persona navegue o cambie filtros mientras una solicitud anterior sigue pendiente, el sistema deberá evitar que la respuesta antigua sobrescriba los datos de la nueva vista.
- **CA-13.6** — El sistema deberá anunciar los cambios relevantes de estado, errores y éxito mediante texto visible y, cuando aplique, regiones accesibles para lectores de pantalla.

## Requisitos no funcionales

- **RNF-1 — Alcance y contrato.** La funcionalidad se implementa únicamente en `client/`; no se modifica `server/`, ni se alteran endpoints, contratos, errores o reglas de negocio del backend. La interfaz consume la API existente y tolera los campos opcionales y códigos de error ya definidos.
- **RNF-2 — Sin lógica de negocio duplicada.** El cliente no calculará disponibilidad, transiciones de estado, expiraciones ni sugerencias de turno por su cuenta. La cuenta regresiva presenta el momento de expiración informado por el servidor y el estado final siempre prevalece según las respuestas de la API. La conversión y el formato de fechas son responsabilidad de la interfaz.
- **RNF-3 — Zona horaria y claridad temporal.** Todas las fechas y horas mostradas en la interfaz deberán indicar o hacer evidente su zona horaria. Los horarios de recursos, la disponibilidad, las reservas, los detalles y el historial se presentarán en la zona horaria local del recurso cuando esté disponible en el contexto; los valores recibidos en UTC se convertirán solo para su presentación.
- **RNF-4 — Privacidad y mínimos datos.** La disponibilidad y los mensajes de conflicto nunca mostrarán datos del ocupante. El historial solo renderizará metadatos de eventos y nunca datos personales. La interfaz no deberá registrar datos personales en consola ni almacenar secretos o credenciales.
- **RNF-5 — Manejo uniforme de errores.** Todos los errores de API se traducirán a mensajes en español orientados al usuario; los `400` mostrarán errores de campo cuando existan, los `404` estados de no encontrado, los `409` mensajes específicos de conflicto y los fallos de red o servidor mensajes diferenciados con reintento.
- **RNF-6 — Idempotencia percibida y prevención de duplicados.** Las acciones de crear, confirmar, cancelar, reprogramar y desactivar evitarán envíos duplicados mientras estén en curso y reflejarán de forma coherente las respuestas idempotentes del servidor sin duplicar elementos en pantalla.
- **RNF-7 — Pruebas automatizadas del cliente.** Deben existir pruebas unitarias y de componentes que verifiquen, sin llamadas reales de red ni esperas reales, la carga de recursos, creación, desactivación, disponibilidad en hora local, cuenta regresiva y vencimiento, errores `400`/`404`/`409` (incluidos turno ocupado con y sin `suggestedSlot` y límite de pendientes), acciones de ciclo de vida e idempotencia, listado, detalle, historial sin datos personales, estados de carga/vacío/error de red y reintento. No se cierra la funcionalidad con pruebas en rojo ni omitidas inesperadamente.
- **RNF-8 — Calidad de compilación y verificación.** El cliente deberá compilar y pasar las verificaciones de tipado, lint y pruebas definidas en el plan. La suite completa del backend deberá permanecer en verde sin cambios en `server/`. Cualquier dependencia npm nueva deberá limitarse a lo estrictamente necesario, proponerse de forma explícita en el plan y contar con aprobación antes de incorporarse.
- **RNF-9 — Diseño responsivo, accesible y de portafolio.** La interfaz deberá ser usable en anchos de pantalla desde 320 px hasta escritorio sin desplazamiento horizontal no intencionado, con jerarquía visual clara, tipografía y contrastes legibles, estados interactivos visibles, navegación por teclado, etiquetas accesibles y mensajes de retroalimentación claros. No deberá conservar contenido de la plantilla inicial como texto principal de la aplicación.
- **RNF-10 — Rendimiento percibido y estabilidad.** Las acciones del usuario no deberán bloquearse innecesariamente mientras se esperan respuestas; las vistas deberán evitar parpadeos y resultados obsoletos, y las listas y formularios deberán mantener una interacción fluida con volúmenes compatibles con la API existente.
- **RNF-11 — Mantenibilidad y organización.** La lógica de llamadas HTTP deberá permanecer aislada de las vistas, con componentes tipados, reutilizables y sin lógica de negocio dispersa en la presentación, respetando la estructura y convenciones del proyecto.
- **RNF-12 — Idioma y contenido.** Toda la interfaz, mensajes de error, estados vacíos y etiquetas de estado se presentarán en español; los identificadores de código y nombres técnicos permanecerán en inglés. Los estados se traducirán a etiquetas legibles (`PENDIENTE`, `CONFIRMADA`, `CANCELADA`, `VENCIDA` o equivalentes claros) sin ocultar el valor original cuando sea útil para soporte.

## Casos límite

- Listado de recursos sin elementos → estado vacío con acción para crear un recurso.
- Filtro de recursos en activos, inactivos o todos → el listado muestra solo los recursos del filtro seleccionado y conserva una diferenciación visual del estado.
- Recurso inexistente al abrir detalle, disponibilidad, reservas o historial → estado `404` claro con retorno al contexto anterior.
- Creación de recurso con errores de validación en varios campos → formulario conserva valores y muestra cada error junto a su campo y un mensaje general.
- Creación de recurso con nombre duplicado, incluidas diferencias de mayúsculas o espacios → `409` comprensible, formulario conservado y recurso no mostrado como creado.
- Horario semanal con días cerrados y días abiertos → cada día se presenta con su estado y horas; no se muestran horas para días cerrados.
- Desactivación de recurso con reserva futura `PENDING` o `CONFIRMED` → `409` explicativo y recurso sigue activo.
- Desactivación repetida de un recurso ya inactivo → resultado idempotente coherente sin error confuso.
- Disponibilidad en rango con día cerrado → día sin turnos, sin error.
- Disponibilidad en rango válido de 31 días → se consulta y presenta; rango con más de 31 días o fecha final anterior a la inicial → `400` claro, sin resultados como si fueran válidos.
- Disponibilidad en rango pasado → solo se muestran los turnos que devuelva la API, sin inventar turnos pasados.
- Disponibilidad de recurso inactivo → error de conflicto claro, sin turnos seleccionables.
- Turno ocupado en disponibilidad → se muestra como ocupado sin ningún dato del ocupante.
- Turno libre que se ocupa antes de completar la reserva → `409` por turno ocupado; si la respuesta trae `suggestedSlot`, se muestra en hora local como sugerencia no garantizada y, al seleccionarla, se precarga directamente en el formulario de reserva sin crear la reserva automáticamente.
- Turno sugerido que se ocupa antes de seleccionarlo → al seleccionarlo se precarga en el formulario; el envío posterior recibe un nuevo `409` con o sin nueva sugerencia y sin datos del ocupante.
- Mismo email con una reserva `PENDING` vigente → `409` específico de límite de reserva pendiente por email, explicando cómo liberar el límite.
- Bloqueo `PENDING` cuya cuenta regresiva llega a cero → se muestra como vencido, se deshabilita la confirmación exitosa y una acción posterior refleja el `409` o estado real del servidor.
- Doble clic en crear, confirmar, cancelar, reprogramar o desactivar → solo una solicitud en curso y resultado único coherente.
- Confirmar una reserva ya `CONFIRMED` → éxito idempotente, sin reserva ni evento duplicado en la vista.
- Cancelar una reserva ya `CANCELLED` → éxito idempotente y estado `CANCELLED` mostrado una sola vez.
- Reprogramar al mismo turno → éxito sin mostrar cambio de turno.
- Email distinto del registrado → `400` asociado al campo email, sin cambiar el estado mostrado.
- Confirmación o cancelación rechazada por estado no permitido, reserva vencida o turno ya iniciado → mensaje específico y actualización del estado real.
- Reprogramación a turno ocupado → `409`, turno original conservado; si hay `suggestedSlot`, se muestra en hora local y puede seleccionarse para precargar el turno destino sin aplicarlo automáticamente.
- Reprogramación exitosa → se muestran el nuevo turno y el estado `CONFIRMED`, y el historial refleja `RESCHEDULED` con turno anterior y nuevo al actualizarse.
- Reserva con recurso inactivo → detalle e historial consultables; acciones no permitidas limitadas o explicadas.
- Historial de reserva existente sin eventos → estado vacío sin error ni reconstrucción de eventos.
- Historial con varios eventos en la misma marca de tiempo → se conserva el orden ascendente estable de la API.
- Historial con `RESCHEDULED` → se destacan turno anterior y turno nuevo; no se muestran datos personales.
- Reserva `PENDING` vencida consultada antes de que una operación del ciclo de vida la expire → se muestra el estado devuelto por la API y la cuenta regresiva en cero, sin inventar un estado `EXPIRED` no persistido.
- Error de red durante una consulta → estado de error con reintento, sin resultados obsoletos presentados como actuales.
- Error de red durante una acción → no se asume éxito ni nuevo estado; se informa y se permite actualizar el detalle antes de reintentar.
- Cambio rápido de recurso o rango mientras hay una consulta pendiente → la respuesta antigua no sobrescribe la vista nueva.
- Acceso directo al detalle de una reserva sin contexto de recurso → se muestra lo que devuelve la API con fechas y horas en UTC indicadas explícitamente, sin opción de reprogramar, sin inventar recurso ni disponibilidad y ofreciendo volver al listado de recursos para realizar la reprogramación desde el contexto del recurso.
- Acceso al detalle o historial de una reserva desde el contexto de un recurso → fechas y horas en la zona horaria local del recurso, con la reprogramación disponible en el detalle cuando el estado y el recurso lo permitan.
- Acceso directo al historial de una reserva sin contexto de recurso → eventos en orden cronológico con fechas y horas en UTC indicadas explícitamente y sin datos personales.

## Fuera de alcance

- Cualquier cambio en el backend (`server/`), en sus endpoints, contratos, validaciones, códigos de error, esquema o reglas de concurrencia y ciclo de vida.
- Implementar lógica de negocio en el cliente, como calcular disponibilidad, sugerir turnos, decidir transiciones de estado, expirar reservas o recalcular la ventana de anticipación.
- Autenticación, inicio de sesión, roles, permisos o cuentas de usuario; se mantiene el supuesto de entorno controlado de las especificaciones anteriores.
- Edición de recursos, reactivación de recursos inactivos, eliminación física o programación de excepciones de horario.
- Pagos, señas, facturación, recordatorios, notificaciones reales o integración con calendarios externos.
- Reservas recurrentes, lista de espera, múltiples recursos por reserva, reprogramación entre recursos distintos o gestión de múltiples sucursales.
- Listado global de reservas, búsqueda por cliente, filtros avanzados, paginación, exportación o reportes no soportados por la API existente.
- Modo offline, aplicación móvil nativa, PWA, internacionalización a idiomas distintos del español o soporte de navegadores obsoletos.
- Persistencia local de reservas, carrito de compras o recuperación de formularios entre sesiones.
- Sustituir o simular el backend en producción; las pruebas de cliente podrán simular respuestas de red, pero la aplicación real consumirá la API configurada.

## Criterios de finalización

- La especificación está aprobada.
- Todos los requisitos funcionales y no funcionales están implementados y verificados.
- Existen pruebas automatizadas de cliente que cubren listado con filtro de activos, inactivos o todos, detalle, creación y desactivación de recursos; disponibilidad con turnos libres y ocupados en hora local sin datos del ocupante; creación de reserva `PENDING`, cuenta regresiva y vencimiento; precarga de `suggestedSlot` en el formulario de reserva; errores `400`, `404` y `409`, incluidos turno ocupado con y sin `suggestedSlot` y límite de reserva pendiente por email; confirmar, cancelar y reprogramar con idempotencia y conflictos; listado de reservas por recurso y rango; detalle individual con acceso directo limitado en UTC sin reprogramación y acceso desde recurso en hora local; historial cronológico con todos los tipos de evento y sin datos personales; estados de carga, vacío, error de red y reintento.
- Las pruebas del cliente se ejecutan sin llamadas reales de red ni esperas reales y no dejan pruebas rojas u omitidas inesperadamente.
- La interfaz compila, pasa las verificaciones de tipado y lint definidas en el plan y no conserva la pantalla de plantilla inicial como experiencia principal.
- La interfaz es usable en viewport móvil y escritorio, con navegación por teclado y mensajes de retroalimentación claros.
- Los errores respetan el formato uniforme de la API y se presentan en español sin exponer datos del ocupante en disponibilidad o conflictos ni datos personales en el historial.
- `server/` permanece intacto y la suite completa del backend sigue en verde: `cd server && ./mvnw test`.
- Las dependencias npm propuestas en el plan se limitaron a lo estrictamente necesario y fueron aprobadas explícitamente antes de incorporarse; no se modificaron archivos fuera del alcance acordado.
- `MEMORY.md` está actualizado con el estado y las decisiones tomadas.
