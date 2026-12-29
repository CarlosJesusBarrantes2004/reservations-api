import { Link, useParams } from 'react-router-dom'
import { ApiRequestError, getErrorMessage } from '../../../shared/api/errors'
import type { ResourceResponse } from '../../../shared/api/types'
import {
  EmptyState,
  ErrorState,
  LoadingState,
  NotFoundState,
} from '../../../shared/components/StateFeedback'
import { useApiQuery } from '../../../shared/hooks/useApiQuery'
import { getResource } from '../../resources/api/resourcesApi'
import { getHistory } from '../api/bookingsApi'
import { BookingHistoryTimeline } from '../components/BookingHistoryTimeline'
import '../bookings.css'

export function BookingHistoryPage() {
  const { resourceId, bookingId } = useParams<{
    resourceId?: string
    bookingId: string
  }>()
  const isContextual = Boolean(resourceId)

  const historyQuery = useApiQuery((signal) => {
    if (!bookingId) {
      return Promise.reject(
        new ApiRequestError({ status: 404, code: 'BOOKING_NOT_FOUND' }),
      )
    }
    return getHistory(bookingId, signal)
  }, [bookingId])

  const resourceQuery = useApiQuery<ResourceResponse | null>((signal) => {
    if (!resourceId) {
      return Promise.resolve(null)
    }
    return getResource(resourceId, signal)
  }, [resourceId])

  const loading = historyQuery.loading || (isContextual && resourceQuery.loading)

  if (loading) {
    return (
      <section className="booking-history-page">
        <LoadingState message="Cargando historial…" />
      </section>
    )
  }

  if (historyQuery.error) {
    return (
      <section className="booking-history-page">
        <HistoryLoadError
          error={historyQuery.error}
          resourceId={resourceId}
          onRetry={historyQuery.reload}
        />
      </section>
    )
  }

  if (isContextual && resourceQuery.error) {
    return (
      <section className="booking-history-page">
        <ResourceLoadError
          error={resourceQuery.error}
          onRetry={resourceQuery.reload}
        />
      </section>
    )
  }

  const events = historyQuery.data
  if (!events) {
    return null
  }

  const resource = isContextual ? resourceQuery.data : null
  const timezone = resource?.timezone ?? 'UTC'
  const bookingPath = resource
    ? `/resources/${resource.id}/bookings/${bookingId}`
    : `/bookings/${bookingId}`

  return (
    <section
      className="booking-history-page"
      aria-labelledby="booking-history-title"
    >
      <header className="booking-history-page__header">
        <div className="booking-history-page__heading">
          <p className="eyebrow">Historial de reserva</p>
          <h1 id="booking-history-title">Historial de la reserva</h1>
          <p className="booking-history-page__booking">
            Reserva: <code>{bookingId}</code>
          </p>
          {resource ? (
            <p className="booking-history-page__timezone">
              Recurso: <strong>{resource.name}</strong> · Zona horaria del
              recurso: <strong>{resource.timezone}</strong>
            </p>
          ) : (
            <p className="booking-history-page__timezone">
              Fechas y horas en <strong>UTC</strong> (acceso directo sin
              contexto de recurso).
            </p>
          )}
        </div>
        <div className="booking-history-page__nav">
          <Link className="button button--secondary" to={bookingPath}>
            Volver a la reserva
          </Link>
          {resource ? (
            <Link
              className="button button--secondary"
              to={`/resources/${resource.id}`}
            >
              Volver al recurso
            </Link>
          ) : (
            <Link className="button button--secondary" to="/resources">
              Volver al listado de recursos
            </Link>
          )}
        </div>
      </header>

      {events.length === 0 ? (
        <EmptyState
          title="Sin eventos en el historial"
          message="La reserva todavía no tiene eventos registrados."
        />
      ) : (
        <section
          className="availability-panel booking-history-panel"
          aria-labelledby="booking-history-events-title"
        >
          <div className="booking-history-panel__header">
            <h2 id="booking-history-events-title">Eventos de la reserva</h2>
            <p className="booking-history-panel__timezone">
              Horarios en <strong>{timezone}</strong>
            </p>
          </div>
          <BookingHistoryTimeline events={events} timezone={timezone} />
        </section>
      )}
    </section>
  )
}

interface HistoryLoadErrorProps {
  error: Error
  resourceId?: string
  onRetry: () => void
}

function HistoryLoadError({
  error,
  resourceId,
  onRetry,
}: HistoryLoadErrorProps) {
  if (isNotFound(error)) {
    return (
      <NotFoundState
        title="Reserva no encontrada"
        message="La reserva solicitada no existe o ya no está disponible."
        action={
          <Link
            className="button button--primary"
            to={
              resourceId
                ? `/resources/${resourceId}/bookings`
                : '/resources'
            }
          >
            {resourceId
              ? 'Volver a las reservas del recurso'
              : 'Volver al listado de recursos'}
          </Link>
        }
      />
    )
  }

  return (
    <ErrorState
      title="No se pudo cargar el historial"
      message={getLoadErrorMessage(error)}
      onRetry={onRetry}
    />
  )
}

interface ResourceLoadErrorProps {
  error: Error
  onRetry: () => void
}

function ResourceLoadError({ error, onRetry }: ResourceLoadErrorProps) {
  if (isNotFound(error)) {
    return (
      <NotFoundState
        title="Recurso no encontrado"
        message="El recurso solicitado no existe o ya no está disponible."
        action={
          <Link className="button button--primary" to="/resources">
            Volver al listado
          </Link>
        }
      />
    )
  }

  return (
    <ErrorState
      title="No se pudo cargar el recurso"
      message={getLoadErrorMessage(error)}
      onRetry={onRetry}
    />
  )
}

function isNotFound(error: Error): boolean {
  return (
    error instanceof ApiRequestError &&
    (error.status === 404 ||
      error.code === 'BOOKING_NOT_FOUND' ||
      error.code === 'RESOURCE_NOT_FOUND' ||
      error.code === 'NOT_FOUND')
  )
}

function getLoadErrorMessage(error: Error): string {
  if (error instanceof ApiRequestError) {
    return getErrorMessage(error.code, error.status, error.message)
  }
  return getErrorMessage(null, null, error.message)
}
