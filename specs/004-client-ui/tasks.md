# Tareas de implementación 004 — Interfaz web de gestión de recursos y reservas

> Derivado de `specs/004-client-ui/plan.md` (orden de §9). Alcance: **solo frontend `client/`** (React + TypeScript + Vite), sin cambios en `server/` ni en el esquema. Se usan únicamente las dependencias npm aprobadas explícitamente (`react-router-dom`, `vitest`, `jsdom`, `@testing-library/react`, `@testing-library/dom`, `@testing-library/user-event`, `@testing-library/jest-dom`); **sin dependencias Maven nuevas** ni npm adicionales.
> En cada tarea se crean o modifican primero los tests indicados y se confirma el fallo esperado (rojo) antes de escribir la implementación mínima. La verificación de cliente se ejecuta desde `client/` con `npm test -- <archivo(s)>`, `npm run lint` y `npm run build` según aplique; la regresión del backend, ejecutada desde `server/` con `./mvnw test -Dtest=...`, se mantiene en verde sin modificar `server/`. Cada tarea se ejecuta en orden y no se cierra con tests en rojo.
> Al cerrar cada tarea con su verificación en verde, marcar su checkbox como `- [x]` antes del commit de esa tarea; revisar `git status`, actualizar `MEMORY.md` si aporta una decisión/aprendizaje (breve, ≤50 líneas), hacer `git add` **solo** de los archivos de esa tarea (incluidos `tasks.md` y `MEMORY.md` si se actualizaron) y commit con Conventional Commits en inglés. No hacer `git push`.

## T1 — Andamiaje de dependencias, Vitest, Vite y fixtures base

- [x] Completada

- **Archivos:**
  - Crear primero `client/src/test/setup.ts` y `client/src/test/fixtures.ts` con matchers, limpieza de DOM, stubs sin red y factories de recursos, disponibilidad, reservas, eventos y errores `400/404/409/500`.
  - Modificar `client/package.json` añadiendo scripts `test`/`test:watch` y las dependencias npm aprobadas.
  - Modificar `client/package-lock.json` tras instalar las dependencias aprobadas.
  - Modificar `client/vite.config.ts` con proxy `/api` → `http://localhost:8080` y configuración Vitest (`jsdom`, `setupFiles`).
  - Modificar `client/tsconfig.app.json` con tipos de Vitest/jest-dom necesarios.
  - Modificar `client/eslint.config.js` para tests/helpers sin falsos positivos.
- **Cubre:** RNF-1, RNF-7, RNF-8, RNF-11.
- **Verificación:** `npm test -- --passWithNoTests && npm run lint && npm run build` (desde `client/`); regresión backend: `./mvnw test -Dtest=ResourceControllerTest` (desde `server/`).

## T2 — Capa API compartida, contratos TypeScript y catálogo de errores

- [x] Completada

- **Archivos:**
  - Crear primero `client/src/shared/api/apiClient.test.ts` con éxitos `200/201`, `400` con `errors[]`, `404`, `409` con/sin `suggestedSlot`, `500`, red caída, timeout, JSON inválido y cancelación con `AbortSignal`.
  - Crear `client/src/shared/api/types.ts` con los tipos espejo de todos los DTOs REST existentes y `ApiError`.
  - Crear `client/src/shared/api/apiClient.ts` con wrapper tipado sobre `fetch`, base URL configurable, JSON, `AbortSignal` y clasificación de fallos.
  - Crear `client/src/shared/api/errors.ts` con `ApiRequestError`, catálogo central de mensajes por `code`/HTTP y asociación de `errors[]` a campos.
- **Cubre:** RF-7 (CA-7.1, CA-7.5–CA-7.8), RF-8 (CA-8.1–CA-8.5), RF-13 (CA-13.3–CA-13.5), RNF-1, RNF-5, RNF-10.
- **Verificación:** `npm test -- src/shared/api/apiClient.test.ts && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=ResourceControllerTest` (desde `server/`).

## T3 — Formateo temporal UTC/zona del recurso, etiquetas en español y DST

- [x] Completada

- **Archivos:**
  - Crear primero `client/src/shared/utils/dateTime.test.ts` y `client/src/shared/utils/labels.test.ts` cubriendo UTC→zona IANA del recurso, UTC explícito, horario semanal, rangos por defecto, DST, cuenta regresiva y traducción de estados/eventos/tipos/errores.
  - Crear `client/src/shared/utils/dateTime.ts` usando `Intl.DateTimeFormat('es-ES', { timeZone })` y `timeZone: 'UTC'` explícito, sin cálculos de negocio.
  - Crear `client/src/shared/utils/labels.ts` con etiquetas en español y mensajes de usuario por código de dominio.
- **Cubre:** RF-2 (CA-2.2–CA-2.3), RF-5 (CA-5.1–CA-5.2), RF-6 (CA-6.4–CA-6.6), RF-9 (CA-9.2), RF-10 (CA-10.1–CA-10.2), RF-11 (CA-11.3), RF-12 (CA-12.3–CA-12.4), RNF-2, RNF-3, RNF-5, RNF-12.
- **Verificación:** `npm test -- src/shared/utils/dateTime.test.ts src/shared/utils/labels.test.ts && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=BookingDstIntegrationTest` (desde `server/`).

## T4 — Hooks de consulta con descarte de respuestas obsoletas y cuenta regresiva

- [x] Completada

- **Archivos:**
  - Crear primero `client/src/shared/hooks/useApiQuery.test.tsx` y `client/src/shared/hooks/useCountdown.test.ts` con carga, éxito, error, `reload`, aborto/descarte de respuestas antiguas, reloj inyectado, fake timers, llegada a cero y limpieza.
  - Crear `client/src/shared/hooks/useApiQuery.ts` con secuencia, `AbortController`, estados `loading/data/error`, `reload` y reintento.
  - Crear `client/src/shared/hooks/useCountdown.ts` basado en `expiresAt` del servidor y reloj inyectable para pruebas.
- **Cubre:** RF-6 (CA-6.5, CA-6.7), RF-10, RF-13 (CA-13.1, CA-13.4, CA-13.5), RNF-2, RNF-6, RNF-7, RNF-10.
- **Verificación:** `npm test -- src/shared/hooks/useApiQuery.test.tsx src/shared/hooks/useCountdown.test.ts && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=BookingConcurrencyTest` (desde `server/`).

## T5 — Componentes compartidos accesibles y diálogo de confirmación

- [x] Completada

- **Archivos:**
  - Crear primero `client/src/shared/components/ConfirmDialog.test.tsx` con apertura/cierre, confirmación, cancelación, foco y semántica accesible.
  - Crear `client/src/shared/components/StateFeedback.tsx` con `LoadingState`, `EmptyState`, `ErrorState` con reintento y `NotFoundState`.
  - Crear `client/src/shared/components/FeedbackBanner.tsx`, `StatusBadge.tsx`, `ConfirmDialog.tsx` y `FormField.tsx`.
- **Cubre:** RF-3 (CA-3.3), RF-4 (CA-4.1), RF-8 (CA-8.1–CA-8.2, CA-8.6), RF-11 (CA-11.2), RF-13 (CA-13.1, CA-13.2, CA-13.6), RNF-5, RNF-6, RNF-9, RNF-12.
- **Verificación:** `npm test -- src/shared/components/ConfirmDialog.test.tsx && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=ResourceControllerTest` (desde `server/`).

## T6 — Shell de aplicación, rutas base, ayudas de test y diseño global

- [x] Completada

- **Archivos:**
  - Crear primero `client/src/App.test.tsx` con layout, navegación principal y estado 404 de ruta.
  - Crear `client/src/test/renderApp.tsx` con `MemoryRouter` y rutas para pruebas de páginas.
  - Crear `client/src/shared/components/AppLayout.tsx`.
  - Modificar `client/src/main.tsx` envolviendo `App` en `BrowserRouter` y conservando `StrictMode`.
  - Modificar `client/src/App.tsx` con layout base, ruta inicial y comodín 404; las rutas de features se añaden en sus tareas.
  - Modificar `client/src/index.css` con tokens, reset, tipografía, layout responsivo, foco accesible y utilidades compartidas.
  - Modificar `client/index.html` con `lang="es"`, título, descripción y metadatos básicos.
  - Eliminar `client/src/App.css`, `client/src/assets/hero.png`, `client/src/assets/react.svg`, `client/src/assets/vite.svg` y `client/public/icons.svg`.
- **Cubre:** RF-1–RF-13 (shell y navegación), RF-13 (CA-13.1, CA-13.6), RNF-9, RNF-11, RNF-12.
- **Verificación:** `npm test -- src/App.test.tsx && npm run lint && npm run build` (desde `client/`); regresión backend: `./mvnw test -Dtest=ResourceControllerTest` (desde `server/`).

## T7 — API de recursos

- [x] Completada

- **Archivos:**
  - Crear primero `client/src/features/resources/api/resourcesApi.test.ts` con `includeInactive`, detalle, alta y desactivación contra `fetch` simulado.
  - Crear `client/src/features/resources/api/resourcesApi.ts` con listar, obtener, crear y desactivar; sin reactivación ni reglas de negocio.
- **Cubre:** RF-1–RF-4, RNF-1, RNF-11.
- **Verificación:** `npm test -- src/features/resources/api/resourcesApi.test.ts && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=ResourceApiIntegrationTest` (desde `server/`).

## T8 — Listado de recursos con filtro activos, inactivos o todos

- [x] Completada

- **Archivos:**
  - Crear primero `client/src/features/resources/pages/ResourcesListPage.test.tsx` con carga, filtros activos/inactivos/todos, estado vacío, error/reintento, tarjetas y enlaces.
  - Crear `client/src/features/resources/components/ResourceCard.tsx`.
  - Crear `client/src/features/resources/pages/ResourcesListPage.tsx` con filtro por defecto en activos y filtrado de presentación para inactivos.
  - Crear `client/src/features/resources/resources.css` con estilos responsivos de listado y tarjetas.
  - Modificar `client/src/App.tsx` añadiendo la ruta `/resources`.
- **Cubre:** RF-1 (CA-1.1–CA-1.6), RF-13 (CA-13.1–CA-13.5), RNF-9, RNF-10.
- **Verificación:** `npm test -- src/features/resources/pages/ResourcesListPage.test.tsx && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=ResourceControllerTest` (desde `server/`).

## T9 — Detalle, horario semanal y desactivación de recurso

- [ ] Completada

- **Archivos:**
  - Crear primero `client/src/features/resources/pages/ResourceDetailPage.test.tsx` con datos, horario/zona horaria, recurso inactivo, `404`, red, desactivación con confirmación, éxito, `409` y reintento.
  - Crear `client/src/features/resources/components/ResourceSchedule.tsx`.
  - Crear `client/src/features/resources/pages/ResourceDetailPage.tsx` con detalle completo, acciones según estado y desactivación confirmada.
  - Modificar `client/src/features/resources/resources.css` con estilos de detalle, horario y acciones.
  - Modificar `client/src/App.tsx` añadiendo la ruta `/resources/:resourceId`.
- **Cubre:** RF-2 (CA-2.1–CA-2.6), RF-4 (CA-4.1–CA-4.6), RF-7 (CA-7.6–CA-7.7), RF-8 (CA-8.4, CA-8.6), RF-13, RNF-3, RNF-6, RNF-9, RNF-12.
- **Verificación:** `npm test -- src/features/resources/pages/ResourceDetailPage.test.tsx && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=ResourceDeactivationConcurrencyTest` (desde `server/`).

## T10 — Alta de recurso con formulario y horario semanal

- [ ] Completada

- **Archivos:**
  - Crear primero `client/src/features/resources/pages/CreateResourcePage.test.tsx` con formulario completo, días abiertos/cerrados, envío único, éxito, `400` por campo conservando valores, `409` duplicado y red.
  - Crear `client/src/features/resources/components/ResourceForm.tsx`.
  - Crear `client/src/features/resources/pages/CreateResourcePage.tsx`.
  - Modificar `client/src/features/resources/resources.css` con estilos del formulario y horario editable.
  - Modificar `client/src/App.tsx` añadiendo la ruta `/resources/new`.
- **Cubre:** RF-3 (CA-3.1–CA-3.8), RF-7 (CA-7.6, CA-7.8), RF-8 (CA-8.1–CA-8.3, CA-8.5–CA-8.6), RF-13, RNF-5, RNF-6, RNF-9, RNF-12.
- **Verificación:** `npm test -- src/features/resources/pages/CreateResourcePage.test.tsx && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=CreateResourceRequestValidationTest,ResourceCreationConcurrencyTest` (desde `server/`).

## T11 — API de reservas

- [ ] Completada

- **Archivos:**
  - Crear primero `client/src/features/bookings/api/bookingsApi.test.ts` con disponibilidad, creación, listado, detalle, historial, confirmar, cancelar y reprogramar con URLs/cuerpos correctos.
  - Crear `client/src/features/bookings/api/bookingsApi.ts` con llamadas tipadas a todos los endpoints de reservas.
- **Cubre:** RF-5–RF-12, RNF-1, RNF-11.
- **Verificación:** `npm test -- src/features/bookings/api/bookingsApi.test.ts && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=BookingLifecycleIntegrationTest` (desde `server/`).

## T12 — Disponibilidad de recurso en hora local

- [ ] Completada

- **Archivos:**
  - Crear primero `client/src/features/bookings/pages/ResourceAvailabilityPage.test.tsx` con horarios locales, libres/ocupados sin ocupante, selección solo de libres, rango inválido/inactivo/`404`, vacío, error/reintento y respuestas obsoletas.
  - Crear `client/src/features/bookings/components/DateRangeForm.tsx`, `AvailabilitySlotGrid.tsx` y `client/src/features/bookings/pages/ResourceAvailabilityPage.tsx`.
  - Crear `client/src/features/bookings/bookings.css` con estilos responsivos de disponibilidad y grid.
  - Modificar `client/src/App.tsx` añadiendo la ruta `/resources/:resourceId/availability`.
- **Cubre:** RF-5 (CA-5.1–CA-5.9), RF-7 (CA-7.1, CA-7.6–CA-7.8), RF-8 (CA-8.4–CA-8.6), RF-13 (CA-13.1, CA-13.4, CA-13.5), RNF-3, RNF-4, RNF-9, RNF-10.
- **Verificación:** `npm test -- src/features/bookings/pages/ResourceAvailabilityPage.test.tsx && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=BookingDstIntegrationTest` (desde `server/`).

## T13 — Creación de reserva PENDING, cuenta regresiva y turno sugerido

- [ ] Completada

- **Archivos:**
  - Crear primero `client/src/features/bookings/pages/ResourceAvailabilityPage.create.test.tsx` con creación `PENDING`, confirmación con cuenta regresiva, `409` con/sin `suggestedSlot` y precarga sin autoenvío, límite por email, `400`, red y doble clic.
  - Crear primero `client/src/features/bookings/components/BookingCountdown.test.tsx` con tiempo restante, aviso de vencimiento y sin éxito garantizado.
  - Crear `client/src/features/bookings/components/BookingCreateForm.tsx`, `BookingCountdown.tsx` y `ConflictNotice.tsx`.
  - Modificar `client/src/features/bookings/pages/ResourceAvailabilityPage.tsx` integrando formulario, creación, cuenta regresiva, conflictos y precarga de sugerencia.
  - Modificar `client/src/features/bookings/bookings.css` con estilos de formulario, cuenta regresiva y avisos de conflicto.
- **Cubre:** RF-6 (CA-6.1–CA-6.9), RF-7 (CA-7.1–CA-7.5, CA-7.7–CA-7.8), RF-8 (CA-8.1–CA-8.3, CA-8.5–CA-8.6), RNF-2, RNF-4, RNF-5, RNF-6, RNF-10.
- **Verificación:** `npm test -- src/features/bookings/pages/ResourceAvailabilityPage.create.test.tsx src/features/bookings/components/BookingCountdown.test.tsx && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=BookingConcurrencyTest` (desde `server/`).

## T14 — Listado de reservas por recurso y rango de fechas

- [ ] Completada

- **Archivos:**
  - Crear primero `client/src/features/bookings/pages/ResourceBookingsPage.test.tsx` con listado en hora local, estados, contacto, enlaces contextuales, recurso inactivo, vacío, `400`/`404`/red y reintento.
  - Crear `client/src/features/bookings/pages/ResourceBookingsPage.tsx`.
  - Modificar `client/src/features/bookings/bookings.css` con estilos del listado de reservas.
  - Modificar `client/src/App.tsx` añadiendo la ruta `/resources/:resourceId/bookings`.
- **Cubre:** RF-9 (CA-9.1–CA-9.7), RF-13, RNF-3, RNF-9, RNF-10.
- **Verificación:** `npm test -- src/features/bookings/pages/ResourceBookingsPage.test.tsx && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=BookingLifecycleIntegrationTest` (desde `server/`).

## T15 — Detalle de reserva contextual y acceso directo en UTC

- [ ] Completada

- **Archivos:**
  - Crear primero `client/src/features/bookings/pages/BookingDetailPage.test.tsx` con modo contextual local vs directo UTC sin reprogramación, carga, `404`, red, recurso inactivo y turno previo.
  - Crear `client/src/features/bookings/components/BookingDetails.tsx`.
  - Crear `client/src/features/bookings/pages/BookingDetailPage.tsx` con carga de recurso en contexto, modo directo limitado, cuenta regresiva y enlaces a historial/recursos.
  - Modificar `client/src/features/bookings/bookings.css` con estilos de detalle.
  - Modificar `client/src/App.tsx` añadiendo las rutas `/resources/:resourceId/bookings/:bookingId` y `/bookings/:bookingId`.
- **Cubre:** RF-10 (CA-10.1–CA-10.2, CA-10.5–CA-10.7), RF-13, RNF-3, RNF-6, RNF-12.
- **Verificación:** `npm test -- src/features/bookings/pages/BookingDetailPage.test.tsx && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=BookingHistoryIntegrationTest` (desde `server/`).

## T16 — Acciones de confirmar, cancelar y reprogramar con idempotencia y conflictos

- [ ] Completada

- **Archivos:**
  - Modificar primero `client/src/features/bookings/pages/BookingDetailPage.test.tsx` añadiendo confirmar/cancelar con email y diálogo, idempotencia, `400`/`409`, reprogramación con `suggestedSlot` y conservación del turno original, doble clic y red sin asumir estado.
  - Crear `client/src/features/bookings/components/BookingActions.tsx` y `ReschedulePanel.tsx`.
  - Modificar `client/src/features/bookings/pages/BookingDetailPage.tsx` integrando acciones según estado/contexto, refresco tras respuesta/conflicto y explicación de reprogramación no disponible.
  - Modificar `client/src/features/bookings/bookings.css` con estilos de acciones y panel de reprogramación.
- **Cubre:** RF-10 (CA-10.3–CA-10.4), RF-11 (CA-11.1–CA-11.11), RF-7 (CA-7.2–CA-7.4, CA-7.6–CA-7.8), RF-8 (CA-8.1–CA-8.6), RNF-5, RNF-6, RNF-10.
- **Verificación:** `npm test -- src/features/bookings/pages/BookingDetailPage.test.tsx && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=BookingConcurrencyTest` (desde `server/`).

## T17 — Historial cronológico sin datos personales

- [ ] Completada

- **Archivos:**
  - Crear primero `client/src/features/bookings/pages/BookingHistoryPage.test.tsx` con orden estable, todos los tipos de evento, `RESCHEDULED` anterior/nuevo, contexto local vs UTC directo, vacío, `404`, red y ausencia de PII incluso con campos inesperados.
  - Crear primero `client/src/features/bookings/components/BookingHistoryTimeline.test.tsx` con transiciones, turnos anterior/nuevo, etiquetas españolas y omisión de datos personales.
  - Crear `client/src/features/bookings/pages/BookingHistoryPage.tsx` y `BookingHistoryTimeline.tsx`.
  - Modificar `client/src/features/bookings/bookings.css` con estilos de timeline y estados.
  - Modificar `client/src/App.tsx` añadiendo las rutas `/resources/:resourceId/bookings/:bookingId/history` y `/bookings/:bookingId/history`.
- **Cubre:** RF-12 (CA-12.1–CA-12.8), RF-13, RNF-3, RNF-4, RNF-9, RNF-12.
- **Verificación:** `npm test -- src/features/bookings/pages/BookingHistoryPage.test.tsx src/features/bookings/components/BookingHistoryTimeline.test.tsx && npm run lint` (desde `client/`); regresión backend: `./mvnw test -Dtest=BookingHistoryIntegrationTest` (desde `server/`).

## T18 — Integración final de rutas, accesibilidad, documentación y regresión completa

- [ ] Completada

- **Archivos:**
  - Modificar primero `client/src/App.test.tsx` ampliando la navegación entre recursos, alta, disponibilidad, reservas, detalle contextual/directo, historial contextual/directo y 404, verificando que el contexto habilita hora local/reprogramación y el acceso directo muestra UTC sin reprogramación.
  - Modificar `client/src/index.css` y `client/src/features/*/*.css` para pulir responsividad 320/768/1280 px, foco visible y ausencia de scroll horizontal no intencionado.
  - Modificar `client/README.md` documentando desarrollo, pruebas, build, proxy `/api` y `VITE_API_BASE_URL` sin secretos.
- **Cubre:** RF-1–RF-13 (integración de navegación), RNF-6, RNF-8, RNF-9, RNF-10, RNF-11, RNF-12.
- **Verificación:** `npm test && npm run build && npm run lint` (desde `client/`); regresión backend completa: `./mvnw test` (desde `server/`).

## Checklist de cierre final

- [ ] Suite completa del cliente en verde: `npm test` (desde `client/`), sin pruebas rojas ni omitidas inesperadas.
- [ ] Compilación, tipado y lint del cliente en verde: `npm run build` y `npm run lint` (desde `client/`).
- [ ] Suite completa del backend en verde sin cambios en `server/`: `./mvnw test` (desde `server/`), sin tests rojos ni omitidos inesperados.
- [ ] Revisión contra `docs/constitution.md`: backend intacto; UTC y `409 Conflict` respetados en la presentación e integración; sin lógica de negocio duplicada; errores uniformes traducidos; sin entidades JPA expuestas; reservas nunca eliminadas; sin secretos ni `System.out.println`.
- [ ] Revisión de alcance: `git diff --name-only -- server` vacío; cambios solo en `client/`, `specs/004-client-ui/` y `MEMORY.md` si corresponde; sin archivos de migración nuevos.
- [ ] Dependencias limitadas a la lista aprobada: `react-router-dom`, `vitest`, `jsdom`, `@testing-library/react`, `@testing-library/dom`, `@testing-library/user-event`, `@testing-library/jest-dom`; sin dependencias Maven ni npm adicionales.
- [ ] `MEMORY.md` actualizado (≤50 líneas) con estado actual, decisiones importantes y aprendizajes/errores a evitar.
- [ ] Cobertura verificada contra `spec.md`: todos los RF-1–RF-13, RNF-1–RNF-12, casos límite y criterios de finalización implementados y probados, incluidas DST, concurrencia de UI, idempotencia, privacidad y accesibilidad.
- [ ] Verificación manual responsiva y accesible en 320 px, 768 px y 1280 px, con navegación por teclado, foco visible y mensajes de carga/vacío/error claros.
- [ ] Commits por tarea en Conventional Commits en inglés, con `git add` solo de los archivos de cada tarea; sin `git push`.
- [ ] `specs/004-client-ui/tasks.md` actualizado con el estado de las tareas y este checklist.
