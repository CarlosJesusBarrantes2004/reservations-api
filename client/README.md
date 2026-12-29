# Cliente web — Gestor de Reservas

Interfaz web en React, TypeScript y Vite para gestionar recursos reservables, consultar disponibilidad, crear y administrar reservas y revisar su historial cronológico. Consume la API REST existente sin duplicar reglas de negocio y sin mostrar datos personales en disponibilidad, conflictos e historial.

## Requisitos

- Node.js `^20.19.0` o `>=22.12.0`
- npm

## Desarrollo

```bash
npm install
npm run dev
```

El servidor de desarrollo de Vite expone la aplicación en el puerto indicado en la terminal y redirige las peticiones a `/api` hacia `http://localhost:8080`, por lo que el backend puede ejecutarse en paralelo con su configuración habitual.

La URL base de la API es `/api/v1` por defecto. Para apuntar a otro backend, define `VITE_API_BASE_URL` en un archivo `.env.local` o en el entorno antes de arrancar o compilar:

```bash
VITE_API_BASE_URL=http://localhost:8080/api/v1
```

`VITE_API_BASE_URL` solo debe contener la URL base de la API. No incluyas credenciales, tokens, contraseñas ni secretos en variables `VITE_*`, ya que Vite las incorpora al código del navegador, ni en archivos versionados.

## Pruebas y calidad

```bash
npm test
npm run test:watch
npm run lint
npm run build
npm run preview
```

- `npm test` ejecuta la suite de Vitest una vez, con red simulada y sin llamadas reales ni esperas reales.
- `npm run test:watch` ejecuta Vitest en modo observación durante el desarrollo.
- `npm run lint` ejecuta ESLint sobre el código del cliente.
- `npm run build` valida tipos con TypeScript y genera el bundler de producción en `dist/`.
- `npm run preview` sirve localmente la compilación de producción.

## Estructura

- `src/features/resources/`: listado, detalle, alta y desactivación de recursos.
- `src/features/bookings/`: disponibilidad, creación, listado, detalle, acciones e historial de reservas.
- `src/shared/`: cliente HTTP, tipos, hooks, utilidades de fechas/etiquetas y componentes compartidos.
- `src/test/`: configuración de pruebas, fixtures y utilidades de renderizado.

Las llamadas HTTP se concentran en los módulos `api/` de cada feature; los componentes de vista solo presentan datos y estados de carga, vacío y error con opción de reintento.
