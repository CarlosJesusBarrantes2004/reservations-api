# Especificación 001 — Administración de recursos reservables

## Contexto y objetivo

Reservations API permite gestionar reservas y turnos en negocios que comparten un recurso limitado (canchas, consultorios, barberos, talleres). Antes de poder reservar nada, el negocio necesita un catálogo confiable de **qué** se puede reservar y **cuándo** está disponible.

Esta funcionalidad cubre el ciclo de vida de administración de esos recursos: darlos de alta con su horario base de atención y la duración de cada turno, listarlos, consultarlos y retirarlos de circulación sin perder información.

El objetivo es que la disponibilidad de un recurso sea una regla explícita y única, definida una sola vez por el administrador, de la que dependan todas las reservas futuras. Sin esto no hay forma de garantizar que dos personas no reserven el mismo recurso en el mismo horario, ni de evitar turnos que caigan fuera del horario de atención.

## Usuarios

- **Administrador del negocio** (dueño o encargado): única persona que crea, consulta, desactiva y reactiva recursos.
- **Sistema de reservas** (consumidor interno): usa el horario base, la zona horaria, la duración de turno y el margen para calcular turnos disponibles y detectar solapamientos.
- **Cliente final**: no opera esta funcionalidad; solo percibe sus efectos al elegir entre recursos activos con horarios coherentes.

## Historias de usuario

- **HU-1** — Como administrador quiero dar de alta un recurso reservable con sus datos básicos para poder ofrecerlo a los clientes.
- **HU-2** — Como administrador quiero definir el horario de atención por día de la semana para que solo se ofrezcan turnos en los momentos en que el negocio atiende.
- **HU-3** — Como administrador quiero indicar la duración de cada turno y un margen entre turnos para que la agenda refleje cómo trabaja realmente el negocio.
- **HU-4** — Como administrador quiero ver la lista de recursos activos y el detalle de cualquiera de ellos para saber qué está disponible y con qué configuración.
- **HU-5** — Como administrador quiero desactivar un recurso que ya no ofrezco para que deje de recibir reservas nuevas sin borrar su historial.
- **HU-6** — Como administrador quiero reactivar un recurso desactivado para volver a ofrecerlo sin tener que cargarlo de nuevo.

## Requisitos funcionales

### RF-1 — Alta de recurso reservable

El sistema debe permitir crear un recurso reservable con: nombre, tipo, capacidad, zona horaria, horario semanal de atención, duración de turno y margen entre turnos (obligatorios); ubicación y descripción (opcionales).

- **CA-1.1** — Cuando el administrador envía datos válidos, el sistema deberá crear el recurso en estado **activo** y devolver un identificador único que permita consultarlo después.
- **CA-1.2** — El sistema deberá exigir nombre, tipo, capacidad, zona horaria, al menos un día de atención con apertura y cierre, duración de turno mayor que cero y margen mayor o igual que cero.
- **CA-1.3** — Si falta algún dato obligatorio, entonces el sistema deberá rechazar la creación y señalar cuáles campos son inválidos.
- **CA-1.4** — El sistema deberá aceptar ubicación y descripción vacías u omitidas, sin impedir la creación.

### RF-2 — Validación de los datos generales

- **CA-2.1** — El sistema deberá rechazar un nombre vacío o compuesto solo por espacios.
- **CA-2.2** — El sistema deberá rechazar un nombre de más de 100 caracteres.
- **CA-2.3** — El sistema deberá rechazar una capacidad menor que uno.
- **CA-2.4** — El sistema deberá aceptar únicamente los tipos de recurso **cancha, consultorio, barbero, taller y otro**; cualquier otro valor deberá rechazarse.
- **CA-2.5** — El sistema deberá rechazar una ubicación de más de 150 caracteres y una descripción de más de 500 caracteres.
- **CA-2.6** — Si ya existe un recurso con el mismo nombre, comparado sin distinguir mayúsculas de minúsculas y sin espacios al inicio o al final, entonces el sistema deberá rechazar la creación con un error de conflicto. La comparación incluye también los recursos inactivos.
- **CA-2.7** — Cuando el administrador envía un dato con formato inválido, el sistema deberá rechazar la operación indicando el campo afectado, sin crear ni modificar ningún registro.

### RF-3 — Horario base de atención

El horario base se define por día de la semana (lunes a domingo). Cada día está abierto con una hora de apertura y una hora de cierre, o cerrado sin franja. Se admite una sola franja por día.

- **CA-3.1** — Cuando un día se define como cerrado, el sistema deberá no ofrecer turnos ese día.
- **CA-3.2** — Si la hora de cierre de un día abierto no es posterior a su hora de apertura, entonces el sistema deberá rechazar la configuración.
- **CA-3.3** — Si ningún día de la semana queda abierto, entonces el sistema deberá rechazar la creación del recurso.
- **CA-3.4** — El sistema deberá interpretar las horas del horario base en la zona horaria del recurso, nunca en una zona implícita del servidor.
- **CA-3.5** — Si se informa más de una franja horaria para el mismo día, entonces el sistema deberá rechazar la configuración.

### RF-4 — Zona horaria del recurso

- **CA-4.1** — El sistema deberá exigir una zona horaria válida para cada recurso.
- **CA-4.2** — Si la zona horaria indicada no es válida, entonces el sistema deberá rechazar la operación.
- **CA-4.3** — Cuando el sistema calcule turnos, deberá expresarlos en UTC a partir del horario local del recurso.
- **CA-4.4** — Cuando un turno caiga en una hora local que no existe por un cambio de horario de verano, el sistema deberá omitirlo.
- **CA-4.5** — Cuando una hora local se repita por un cambio de horario de verano, el sistema deberá tomar la primera ocurrencia.

### RF-5 — Duración de turno y margen entre turnos

- **CA-5.1** — El sistema deberá exigir una duración de turno fija, única por recurso, mayor que cero.
- **CA-5.2** — El sistema deberá exigir un margen entre turnos mayor o igual que cero.
- **CA-5.3** — El sistema deberá tratar el margen como tiempo no reservable que separa un turno del siguiente.
- **CA-5.4** — Si la duración más el margen no cabe al menos una vez dentro de la franja de un día abierto, entonces el sistema deberá rechazar la configuración del recurso.

### RF-6 — Disponibilidad derivada del horario

- **CA-6.1** — Cuando se calculan los turnos de un día abierto, el sistema deberá generar turnos consecutivos de la duración fija, separados por el margen, comenzando en la hora de apertura.
- **CA-6.2** — Si el tramo restante antes del cierre no alcanza para un turno completo, entonces el sistema no deberá ofrecerlo.
- **CA-6.3** — Mientras un recurso esté inactivo, el sistema deberá no generar turnos reservables para él.
- **CA-6.4** — El sistema deberá derivar los turnos siempre desde la configuración vigente del recurso, sin almacenar turnos que puedan quedar desactualizados.

### RF-7 — Listado de recursos

- **CA-7.1** — Cuando el administrador solicita el listado, el sistema deberá devolver por defecto los recursos **activos** con al menos nombre, tipo, capacidad y estado.
- **CA-7.2** — El sistema deberá admitir un filtro opcional para incluir también los recursos inactivos en el listado.
- **CA-7.3** — El sistema deberá devolver el listado ordenado por nombre de forma estable.
- **CA-7.4** — Si no hay recursos que coincidan con el listado solicitado, entonces el sistema deberá devolver una lista vacía, no un error.

### RF-8 — Consulta de un recurso

- **CA-8.1** — Cuando el administrador consulta un recurso existente, el sistema deberá devolver todos sus datos, su estado, su horario semanal, su zona horaria, su duración de turno y su margen.
- **CA-8.2** — El sistema deberá permitir consultar recursos inactivos por identificador, mostrando su estado.
- **CA-8.3** — Si el recurso solicitado no existe, entonces el sistema deberá responder con error de recurso no encontrado.

### RF-9 — Desactivación de recurso

- **CA-9.1** — Cuando el administrador desactiva un recurso sin reservas futuras, el sistema deberá marcarlo como inactivo conservando todos sus datos e historial.
- **CA-9.2** — Si el recurso tiene reservas futuras en estado **PENDING** o **CONFIRMED**, entonces el sistema deberá rechazar la desactivación con un error de conflicto y no modificar nada.
- **CA-9.3** — El sistema deberá considerar futura toda reserva en estado **PENDING** o **CONFIRMED** cuyo inicio sea posterior o igual al momento de la solicitud.
- **CA-9.4** — El sistema deberá ignorar las reservas en estado **CANCELLED** o **EXPIRED**, sin importar su fecha.
- **CA-9.5** — Si el recurso ya está inactivo, entonces el sistema deberá responder con el mismo estado inactivo sin producir error ni cambios adicionales.
- **CA-9.6** — Mientras un recurso esté inactivo, el sistema deberá impedir que se le asignen nuevas reservas.
- **CA-9.7** — La desactivación nunca deberá eliminar físicamente el recurso ni sus datos.

### RF-10 — Reactivación de recurso

- **CA-10.1** — Cuando el administrador reactiva un recurso inactivo, el sistema deberá volver a marcarlo como activo y permitir nuevas reservas.
- **CA-10.2** — Si el recurso ya está activo, entonces el sistema deberá responder con el mismo estado activo sin producir error.
- **CA-10.3** — La reactivación no deberá exigir cambios en la configuración del recurso.

### RF-11 — Errores uniformes

- **CA-11.1** — Cualquier error de esta funcionalidad deberá devolverse con el formato único de error definido en la constitución, incluyendo código y mensaje legibles.
- **CA-11.2** — Cuando la causa sea un dato inválido, el sistema deberá responder con error de solicitud inválida e identificar los campos afectados.
- **CA-11.3** — Cuando la causa sea un recurso inexistente, el sistema deberá responder con error de recurso no encontrado.
- **CA-11.4** — Cuando la causa sea un nombre duplicado o una desactivación bloqueada por reservas futuras, el sistema deberá responder con error de conflicto.

### RF-12 — Trazabilidad del ciclo de vida

- **CA-12.1** — El sistema deberá registrar la fecha y hora de creación de cada recurso.
- **CA-12.2** — El sistema deberá registrar la fecha y hora de la última desactivación y de la última reactivación.

## Requisitos no funcionales

- **RNF-1 — Concurrencia.** Dos desactivaciones simultáneas del mismo recurso no deben producir estados inconsistentes; una se aplica y la otra resulta idempotente. La verificación de reservas futuras y la desactivación deben ser atómicas respecto de una reserva que se cree al mismo tiempo.
- **RNF-2 — Tiempo en UTC.** Toda fecha y hora se almacena, procesa y valida en UTC; la conversión a la zona del usuario ocurre en el cliente.
- **RNF-3 — Contrato de errores.** Todos los errores usan el formato JSON uniforme de la constitución; nunca se expone la representación interna de los datos.
- **RNF-4 — Validación temprana.** Ninguna configuración inválida debe persistirse ni quedar parcialmente guardada.
- **RNF-5 — Unicidad garantizada.** La unicidad de nombre no debe depender solo de la validación previa: dos altas simultáneas con el mismo nombre no pueden quedar registradas.
- **RNF-6 — Rendimiento.** Listado y consulta deben responder en menos de 300 ms con hasta 1.000 recursos activos.
- **RNF-7 — Pruebas.** Deben existir pruebas automatizadas de generación de turnos (incluido el tramo incompleto y el margen), de validaciones de horario, de desactivación bloqueada por reservas futuras y de concurrencia en la desactivación. No se cierra la funcionalidad con pruebas en rojo.
- **RNF-8 — Idioma.** Interfaz y documentación en español; identificadores de código en inglés.
- **RNF-9 — Sin dependencias externas.** No se requieren servicios pagos ni notificaciones para esta funcionalidad.
- **RNF-10 — Sin datos personales.** Esta funcionalidad no almacena datos de clientes.

## Casos límite

- Franja de 09:00 a 09:30 con duración 30 y margen 0 → exactamente un turno.
- Franja de 09:00 a 10:00 con duración 40 y margen 10 → un solo turno; el resto no se ofrece.
- Duración mayor que la franja más larga del horario → recurso rechazado.
- Recurso con los siete días cerrados → recurso rechazado.
- Día con cierre igual o anterior a la apertura → rechazo.
- Dos franjas informadas para el mismo día → rechazo.
- Horario que cruza la medianoche (por ejemplo 22:00 a 02:00) → no se admite en esta versión.
- Capacidad cero, negativa o no numérica → rechazo.
- Nombre compuesto solo por espacios → rechazo.
- Nombre de 100 caracteres → aceptado; de 101 → rechazo.
- Ubicación de 150 caracteres → aceptada; de 151 → rechazo.
- Descripción de 500 caracteres → aceptada; de 501 → rechazo.
- Nombre `"Cancha 1"` ya registrado y alta con `"cancha 1"` o `" Cancha 1 "` → rechazo por conflicto.
- Nombre igual al de un recurso inactivo → rechazo por conflicto.
- Tipo distinto de cancha, consultorio, barbero, taller u otro → rechazo.
- Zona horaria inexistente o mal escrita → rechazo.
- Turno que cae en una hora local inexistente por cambio de horario de verano → se omite.
- Turno que cae en una hora local repetida por cambio de horario de verano → se toma la primera ocurrencia.
- Listado sin filtro con recursos activos e inactivos → devuelve solo los activos.
- Listado con filtro de inclusión y sin recursos inactivos → devuelve los activos sin error.
- Desactivar con una reserva PENDING o CONFIRMED futura que comienza en el instante de la solicitud → se considera futura y bloquea la desactivación.
- Desactivar con reservas únicamente pasadas, CANCELLED o EXPIRED → se permite.
- Desactivar dos veces el mismo recurso → segunda operación idempotente.
- Consultar por identificador un recurso inactivo → se devuelve con estado inactivo.
- Reactivar un recurso ya activo → idempotente.

## Fuera de alcance

- Edición de un recurso ya creado (datos, horario, duración o margen).
- Eliminación física de recursos.
- Autenticación, autorización y roles; en esta versión el administrador se asume único.
- Imágenes, precios, tarifas o facturación.
- Feriados, cierres por mantenimiento, vacaciones o cualquier excepción puntual al horario base.
- Más de una franja horaria por día (por ejemplo corte de mediodía).
- Horarios que cruzan la medianoche.
- Búsqueda, filtros avanzados, paginación y ordenamiento configurable.
- Creación y gestión de reservas (corresponde a otra especificación).
- Notificaciones a clientes o al administrador.
- Múltiples sucursales o negocios aislados en una misma instalación.
- Sincronización con calendarios externos.
- Historial de cambios de configuración más allá de las fechas de alta y de cambio de estado.

## Criterios de finalización

- La especificación está aprobada.
- Todos los requisitos funcionales están implementados y verificados.
- Existen pruebas automatizadas de: alta válida, cada validación de rechazo (incluidos límites de longitud, tipo inválido y nombre duplicado con distinto uso de mayúsculas), generación de turnos con margen y tramo incompleto, listado con y sin filtro de inactivos, consulta inexistente, desactivación permitida y bloqueada por reservas PENDING/CONFIRMED, e idempotencia de desactivación y reactivación.
- Existen pruebas del comportamiento ante cambios de horario de verano (hora inexistente y hora repetida).
- Existe una prueba que simula desactivación y creación de reserva simultáneas y demuestra que no queda un recurso inactivo con reservas futuras.
- Existe una prueba que demuestra que dos altas simultáneas con el mismo nombre no producen duplicados.
- Los errores respetan el formato uniforme y los códigos definidos.
- La suite completa de pruebas del backend está en verde.
- `MEMORY.md` está actualizado con el estado y las decisiones tomadas.
