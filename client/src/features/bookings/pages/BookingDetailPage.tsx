import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import {
  ApiRequestError,
  ERROR_MESSAGES,
  getErrorMessage,
} from '../../../shared/api/errors'
import type {
  BookingResponse,
  ResourceResponse,
} from '../../../shared/api/types'
import { FeedbackBanner } from '../../../shared/components/FeedbackBanner'
import {
  ErrorState,
  LoadingState,
  NotFoundState,
} from '../../../shared/components/StateFeedback'
import { StatusBadge } from '../../../shared/components/StatusBadge'
import { useApiQuery } from '../../../shared/hooks/useApiQuery'
import { getResource } from '../../resources/api/resourcesApi'
import { getBooking } from '../api/bookingsApi'
import { BookingActions } from '../components/BookingActions'
import { BookingCountdown } from '../components/BookingCountdown'
import { BookingDetails } from '../components/BookingDetails'
import { ReschedulePanel } from '../components/ReschedulePanel'
import '../bookings.css'

interface PageFeedback {
  variant: 'success' | 'error'
  title: string
  message: string
  canRefresh?: boolean
}

type BookingAction = 'confirm' | 'cancel'

export function BookingDetailPage() {
  const { resourceId, bookingId } = useParams<{
    resourceId?: string
    bookingId: string
  }>()
  const isContextual = Boolean(resourceId)

  const [bookingOverride, setBookingOverride] =
    useState<BookingResponse | null>(null)
  const [bookingExpired, setBookingExpired] = useState(false)
  const [showReschedule, setShowReschedule] = useState(false)
  const [pageFeedback, setPageFeedback] = useState<PageFeedback | null>(null)

  const bookingQuery = useApiQuery((signal) => {
    if (!bookingId) {
      return Promise.reject(
        new ApiRequestError({ status: 404, code: 'BOOKING_NOT_FOUND' }),
      )
    }
    return getBooking(bookingId, signal)
  }, [bookingId])

  const resourceQuery = useApiQuery<ResourceResponse | null>((signal) => {
    if (!resourceId) {
      return Promise.resolve(null)
    }
    return getResource(resourceId, signal)
  }, [resourceId])

  const loading = bookingQuery.loading || (isContextual && resourceQuery.loading)

  if (loading) {
    return (
      <section className="booking-detail-page">
        <LoadingState message="Cargando reserva…" />
      </section>
    )
  }

  if (bookingQuery.error) {
    return (
      <section className="booking-detail-page">
        <BookingLoadError
          error={bookingQuery.error}
          resourceId={resourceId}
          onRetry={bookingQuery.reload}
        />
      </section>
    )
  }

  if (isContextual && resourceQuery.error) {
    return (
      <section className="booking-detail-page">
        <ResourceLoadError
          error={resourceQuery.error}
          onRetry={resourceQuery.reload}
        />
      </section>
    )
  }

  const booking = bookingOverride ?? bookingQuery.data
  if (!booking) {
    return null
  }

  const resource = isContextual ? resourceQuery.data : null
  const timezone = resource?.timezone ?? 'UTC'
  const historyPath =
    resource && resourceId
      ? `/resources/${resourceId}/bookings/${booking.id}/history`
      : `/bookings/${booking.id}/history`

  const canConfirm = booking.status === 'PENDING' && (!resource || resource.active)
  const canCancel =
    booking.status === 'PENDING' || booking.status === 'CONFIRMED'
  const canReschedule = Boolean(
    resource && resource.active && booking.status === 'CONFIRMED',
  )
  const rescheduleUnavailableReason =
    booking.status === 'CANCELLED'
      ? 'La reserva está cancelada y ya no se puede reprogramar.'
      : booking.status === 'EXPIRED'
        ? 'La reserva ha vencido y ya no se puede reprogramar.'
        : null

  const refreshBooking = () => {
    setBookingOverride(null)
    setShowReschedule(false)
    setBookingExpired(false)
    setPageFeedback(null)
    bookingQuery.reload()
  }

  const handleActionSuccess = (
    updated: BookingResponse,
    action: BookingAction,
  ) => {
    setBookingOverride(updated)
    setShowReschedule(false)
    setBookingExpired(false)
    setPageFeedback(
      action === 'confirm'
        ? {
            variant: 'success',
            title: 'Reserva confirmada',
            message: 'La reserva quedó confirmada con la respuesta del servidor.',
          }
        : {
            variant: 'success',
            title: 'Reserva cancelada',
            message: 'La reserva quedó cancelada con la respuesta del servidor.',
          },
    )
  }

  const handleActionConflict = (error: ApiRequestError) => {
    setBookingOverride(null)
    setShowReschedule(false)
    setBookingExpired(false)
    setPageFeedback(getConflictFeedback(error))
    bookingQuery.reload()
  }

  const handleRescheduleSuccess = (updated: BookingResponse) => {
    const sameSlot =
      updated.startAt === booking.startAt && updated.endAt === booking.endAt
    setBookingOverride(updated)
    setShowReschedule(false)
    setBookingExpired(false)
    setPageFeedback(
      sameSlot
        ? {
            variant: 'success',
            title: 'Turno sin cambios',
            message: 'La reserva mantiene el turno seleccionado.',
          }
        : {
            variant: 'success',
            title: 'Reserva reprogramada',
            message: 'La reserva se actualizó con el nuevo turno.',
          },
    )
  }

  return (
    <section
      className="booking-detail-page"
      aria-labelledby="booking-detail-title"
    >
      <header className="booking-detail-page__header">
        <div className="booking-detail-page__heading">
          <p className="eyebrow">Detalle de reserva</p>
          <div className="booking-detail-page__title-row">
            <h1 id="booking-detail-title">Reserva {booking.id}</h1>
            {resource && !resource.active ? (
              <StatusBadge label="Inactivo" tone="neutral" code="INACTIVE" />
            ) : null}
          </div>
          {resource ? (
            <p className="booking-detail-page__timezone">
              Recurso: <strong>{resource.name}</strong> · Zona horaria del
              recurso: <strong>{resource.timezone}</strong>
            </p>
          ) : (
            <p className="booking-detail-page__timezone">
              Fechas y horas en <strong>UTC</strong> (acceso directo sin
              contexto de recurso).
            </p>
          )}
        </div>
        <div className="booking-detail-page__nav">
          {resource ? (
            <>
              <Link
                className="button button--secondary"
                to={`/resources/${resource.id}`}
              >
                Volver al recurso
              </Link>
              <Link
                className="button button--secondary"
                to={`/resources/${resource.id}/bookings`}
              >
                Ver reservas del recurso
              </Link>
            </>
          ) : (
            <Link className="button button--secondary" to="/resources">
              Volver al listado de recursos
            </Link>
          )}
        </div>
      </header>

      {pageFeedback ? (
        <FeedbackBanner
          variant={pageFeedback.variant}
          title={pageFeedback.title}
        >
          <p>{pageFeedback.message}</p>
          {pageFeedback.canRefresh ? (
            <div className="booking-actions__refresh">
              <button
                type="button"
                className="button button--secondary"
                onClick={refreshBooking}
              >
                Actualizar reserva
              </button>
            </div>
          ) : null}
        </FeedbackBanner>
      ) : null}

      {resource && !resource.active ? (
        <FeedbackBanner variant="info" title="Recurso inactivo">
          <p>
            El recurso está inactivo. Puedes consultar el detalle y el historial
            de la reserva; las acciones no permitidas quedan limitadas. Tampoco
            está disponible la reprogramación mientras el recurso permanezca
            inactivo.
          </p>
        </FeedbackBanner>
      ) : null}

      {!isContextual ? (
        <FeedbackBanner variant="info" title="Reprogramación no disponible">
          <p>
            El acceso directo no tiene contexto del recurso, por lo que la
            reprogramación no está disponible. Para reprogramar la reserva,
            vuelve al listado de recursos y ábrela desde su recurso.
          </p>
          <Link className="button button--secondary" to="/resources">
            Ir al listado de recursos
          </Link>
        </FeedbackBanner>
      ) : null}

      {isContextual && resource && rescheduleUnavailableReason ? (
        <FeedbackBanner variant="info" title="Reprogramación no disponible">
          <p>{rescheduleUnavailableReason}</p>
        </FeedbackBanner>
      ) : null}

      <BookingDetails booking={booking} timezone={timezone} />

      {booking.status === 'PENDING' && booking.expiresAt ? (
        <section
          className="booking-detail-page__countdown"
          aria-labelledby="booking-countdown-title"
        >
          <h2 id="booking-countdown-title">Expiración del bloqueo temporal</h2>
          <BookingCountdown
            expiresAt={booking.expiresAt}
            timezone={timezone}
            onExpiredChange={setBookingExpired}
          />
        </section>
      ) : null}

      {canConfirm || canCancel ? (
        <BookingActions
          booking={booking}
          timezone={timezone}
          canConfirm={canConfirm}
          canCancel={canCancel}
          confirmExpired={bookingExpired}
          onSuccess={handleActionSuccess}
          onConflict={handleActionConflict}
          onRefreshBooking={refreshBooking}
        />
      ) : null}

      {showReschedule && canReschedule && resource ? (
        <ReschedulePanel
          booking={booking}
          resource={resource}
          onSuccess={handleRescheduleSuccess}
          onStateConflict={handleActionConflict}
          onRefreshBooking={refreshBooking}
          onCancel={() => setShowReschedule(false)}
        />
      ) : null}

      <div className="booking-detail-page__actions">
        {canReschedule && !showReschedule ? (
          <button
            type="button"
            className="button button--secondary"
            onClick={() => setShowReschedule(true)}
          >
            Reprogramar reserva
          </button>
        ) : null}
        <Link className="button button--primary" to={historyPath}>
          Ver historial
        </Link>
      </div>
    </section>
  )
}

function getConflictFeedback(error: ApiRequestError): PageFeedback {
  switch (error.code) {
    case 'BOOKING_EXPIRED':
      return {
        variant: 'error',
        title: 'La reserva ha vencido',
        message: ERROR_MESSAGES.BOOKING_EXPIRED,
        canRefresh: true,
      }
    case 'BOOKING_ALREADY_STARTED':
      return {
        variant: 'error',
        title: 'La reserva ya ha comenzado',
        message: ERROR_MESSAGES.BOOKING_ALREADY_STARTED,
        canRefresh: true,
      }
    case 'INVALID_BOOKING_STATE':
      return {
        variant: 'error',
        title: 'Estado de la reserva no permitido',
        message: ERROR_MESSAGES.INVALID_BOOKING_STATE,
        canRefresh: true,
      }
    case 'RESOURCE_INACTIVE':
      return {
        variant: 'error',
        title: 'Recurso inactivo',
        message: ERROR_MESSAGES.RESOURCE_INACTIVE,
        canRefresh: true,
      }
    case 'SLOT_NOT_AVAILABLE':
      return {
        variant: 'error',
        title: 'El turno ya no está disponible',
        message: ERROR_MESSAGES.SLOT_NOT_AVAILABLE,
        canRefresh: true,
      }
    default:
      return {
        variant: 'error',
        title: 'No se pudo completar la acción',
        message: getErrorMessage(error.code, error.status, error.message),
        canRefresh: true,
      }
  }
}

interface BookingLoadErrorProps {
  error: Error
  resourceId?: string
  onRetry: () => void
}

function BookingLoadError({
  error,
  resourceId,
  onRetry,
}: BookingLoadErrorProps) {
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
      title="No se pudo cargar la reserva"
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
