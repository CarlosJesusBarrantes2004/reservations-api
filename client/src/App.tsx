import { Link, Route, Routes } from 'react-router-dom'
import { BookingDetailPage } from './features/bookings/pages/BookingDetailPage'
import { BookingHistoryPage } from './features/bookings/pages/BookingHistoryPage'
import { ResourceAvailabilityPage } from './features/bookings/pages/ResourceAvailabilityPage'
import { ResourceBookingsPage } from './features/bookings/pages/ResourceBookingsPage'
import { CreateResourcePage } from './features/resources/pages/CreateResourcePage'
import { ResourceDetailPage } from './features/resources/pages/ResourceDetailPage'
import { ResourcesListPage } from './features/resources/pages/ResourcesListPage'
import { AppLayout } from './shared/components/AppLayout'
import { NotFoundState } from './shared/components/StateFeedback'

function HomePage() {
  return (
    <section className="home-page" aria-labelledby="home-title">
      <p className="eyebrow">Gestión de recursos y reservas</p>
      <h1 id="home-title">Organiza tus recursos y reservas en un solo lugar</h1>
      <p className="home-page__lead">
        Consulta tus recursos reservables, revisa la disponibilidad en la zona
        horaria de cada recurso y acompaña cada reserva desde su creación hasta
        su confirmación, cancelación o vencimiento.
      </p>
      <div className="home-page__actions">
        <Link className="button button--primary" to="/resources">
          Ver recursos
        </Link>
      </div>
    </section>
  )
}

function NotFoundPage() {
  return (
    <NotFoundState
      title="Página no encontrada"
      message="La dirección solicitada no existe o ya no está disponible."
      action={
        <Link className="button button--primary" to="/">
          Volver al inicio
        </Link>
      }
    />
  )
}

function App() {
  return (
    <AppLayout>
      <Routes>
        <Route path="/" element={<HomePage />} />
        <Route path="/resources" element={<ResourcesListPage />} />
        <Route path="/resources/new" element={<CreateResourcePage />} />
        <Route path="/resources/:resourceId" element={<ResourceDetailPage />} />
        <Route
          path="/resources/:resourceId/availability"
          element={<ResourceAvailabilityPage />}
        />
        <Route
          path="/resources/:resourceId/bookings"
          element={<ResourceBookingsPage />}
        />
        <Route
          path="/resources/:resourceId/bookings/:bookingId"
          element={<BookingDetailPage />}
        />
        <Route
          path="/resources/:resourceId/bookings/:bookingId/history"
          element={<BookingHistoryPage />}
        />
        <Route path="/bookings/:bookingId" element={<BookingDetailPage />} />
        <Route
          path="/bookings/:bookingId/history"
          element={<BookingHistoryPage />}
        />
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
    </AppLayout>
  )
}

export default App
