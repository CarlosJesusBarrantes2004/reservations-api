import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { ApiRequestError, getErrorMessage } from '../../../shared/api/errors'
import type {
  BookingResponse,
  BookingStatus,
  ResourceResponse,
} from '../../../shared/api/types'
import { FeedbackBanner } from '../../../shared/components/FeedbackBanner'
import {
  EmptyState,
  ErrorState,
  LoadingState,
  NotFoundState,
} from '../../../shared/components/StateFeedback'
import {
  StatusBadge,
  type StatusBadgeTone,
} from '../../../shared/components/StatusBadge'
import { useApiQuery } from '../../../shared/hooks/useApiQuery'
import {
  formatDateTimeWithZone,
  formatLocalDateKey,
  formatTimeRange,
  getDefaultDateRange,
  type DateRange,
} from '../../../shared/utils/dateTime'
import { getBookingStatusLabel } from '../../../shared/utils/labels'
import { getResource } from '../../resources/api/resourcesApi'
import { listBookings } from '../api/bookingsApi'
import { DateRangeForm } from '../components/DateRangeForm'
import '../bookings.css'

const BOOKING_STATUS_TONES: Record<BookingStatus, StatusBadgeTone> = {
  PENDING: 'warning',
  CONFIRMED: 'success',
  CANCELLED: 'neutral',
  EXPIRED: 'danger',
}

export function ResourceBookingsPage() {
  const { resourceId } = useParams<{ resourceId: string }>()
  const { data: resource, error, loading, reload } = useApiQuery((signal) => {
    if (!resourceId) {
      return Promise.reject(
        new ApiRequestError({ status: 404, code: 'RESOURCE_NOT_FOUND' }),
      )
    }
    return getResource(resourceId, signal)
  }, [resourceId])

  if (loading) {
    return (
      <section className="bookings-page">
        <LoadingState message="Cargando recurso…" />
      </section>
    )
  }

  if (error) {
    if (isNotFound(error)) {
      return (
        <section className="bookings-page">
          <NotFoundState
            title="Recurso no encontrado"
            message="El recurso solicitado no existe o ya no está disponible."
            action={
              <Link className="button button--primary" to="/resources">
                Volver al listado
              </Link>
            }
          />
        </section>
      )
    }

    return (
      <section className="bookings-page">
        <ErrorState
          title="No se pudo cargar el recurso"
          message={getLoadErrorMessage(error)}
          onRetry={reload}
        />
      </section>
    )
  }

  if (!resource) {
    return null
  }

  return (
    <section className="bookings-page" aria-labelledby="resource-bookings-title">
      <header className="bookings-page__header">
        <div className="bookings-page__heading">
          <p className="eyebrow">Reservas</p>
          <div className="bookings-page__title-row">
            <h1 id="resource-bookings-title">Reservas de {resource.name}</h1>
            {!resource.active ? (
              <StatusBadge
                label="Inactivo"
                tone="neutral"
                code="INACTIVE"
              />
            ) : null}
          </div>
          <p className="bookings-page__timezone">
            Zona horaria del recurso: <strong>{resource.timezone}</strong>
          </p>
        </div>
        <Link className="button button--secondary" to={`/resources/${resource.id}`}>
          Volver al recurso
        </Link>
      </header>

      {!resource.active ? (
        <FeedbackBanner variant="info" title="Recurso inactivo">
          <p>
            El recurso está inactivo. Puedes consultar sus reservas para revisión
            y auditoría.
          </p>
        </FeedbackBanner>
      ) : null}

      <ResourceBookingsContent key={resource.id} resource={resource} />
    </section>
  )
}

interface ResourceBookingsContentProps {
  resource: ResourceResponse
}

function ResourceBookingsContent({ resource }: ResourceBookingsContentProps) {
  const [initialRange] = useState<DateRange>(() =>
    getDefaultDateRange(resource.timezone),
  )
  const [draftRange, setDraftRange] = useState<DateRange>(initialRange)
  const [appliedRange, setAppliedRange] = useState<DateRange>(initialRange)

  const { data, error, loading, reload } = useApiQuery(
    (signal) =>
      listBookings(
        resource.id,
        appliedRange.from,
        appliedRange.to,
        signal,
      ),
    [resource.id, appliedRange.from, appliedRange.to],
  )

  const handleRangeChange = (range: DateRange) => {
    setDraftRange(range)
  }

  const handleRangeSubmit = (range: DateRange) => {
    setDraftRange(range)
    if (range.from === appliedRange.from && range.to === appliedRange.to) {
      reload()
    } else {
      setAppliedRange(range)
    }
  }

  return (
    <>
      <section
        className="availability-panel"
        aria-labelledby="bookings-range-title"
      >
        <h2 id="bookings-range-title">Consultar reservas</h2>
        <p className="availability-panel__hint">
          Selecciona el rango de fechas. Las reservas se muestran en la zona
          horaria local del recurso ({resource.timezone}).
        </p>
        <DateRangeForm
          idPrefix="bookings"
          from={draftRange.from}
          to={draftRange.to}
          onChange={handleRangeChange}
          onSubmit={handleRangeSubmit}
          submitLabel="Consultar reservas"
        />
      </section>

      {loading ? (
        <LoadingState message="Consultando reservas…" />
      ) : error ? (
        <BookingsError error={error} onRetry={reload} />
      ) : data && data.length === 0 ? (
        <EmptyState
          title="Sin reservas en el rango"
          message="No hay reservas para el rango seleccionado. Prueba con otro rango de fechas."
        />
      ) : data ? (
        <BookingsList
          bookings={data}
          resource={resource}
          range={appliedRange}
        />
      ) : null}
    </>
  )
}

interface BookingsListProps {
  bookings: readonly BookingResponse[]
  resource: ResourceResponse
  range: DateRange
}

function BookingsList({ bookings, resource, range }: BookingsListProps) {
  return (
    <section
      className="availability-panel bookings-results"
      aria-labelledby="bookings-results-title"
    >
      <div className="availability-results__header">
        <h2 id="bookings-results-title">Reservas del rango</h2>
        <p className="availability-results__range">
          Rango consultado: {formatDateLabel(range.from)} al{' '}
          {formatDateLabel(range.to)}
        </p>
      </div>
      <p className="bookings-results__timezone">
        Horarios en <strong>{resource.timezone}</strong>
      </p>
      <ol className="booking-list">
        {bookings.map((booking) => (
          <li key={booking.id}>
            <BookingCard booking={booking} resource={resource} />
          </li>
        ))}
      </ol>
    </section>
  )
}

interface BookingCardProps {
  booking: BookingResponse
  resource: ResourceResponse
}

function BookingCard({ booking, resource }: BookingCardProps) {
  const headingId = `booking-card-${booking.id}`
  const hasPhone = Boolean(booking.phone?.trim())
  const hasNote = Boolean(booking.note?.trim())
  const managementDates = getManagementDates(booking)

  return (
    <article
      className="booking-card"
      aria-labelledby={headingId}
      data-booking-id={booking.id}
      data-status={booking.status}
    >
      <div className="booking-card__header">
        <h3 id={headingId} className="booking-card__title">
          Reserva <code>{booking.id}</code>
        </h3>
        <StatusBadge
          label={getBookingStatusLabel(booking.status)}
          tone={BOOKING_STATUS_TONES[booking.status]}
          code={booking.status}
        />
      </div>

      <p className="booking-card__slot">
        <span className="booking-card__slot-label">Turno</span>{' '}
        <strong>{formatSlotLabel(booking, resource.timezone)}</strong>
      </p>

      <div className="booking-card__body">
        <section className="booking-card__section" aria-labelledby={`${headingId}-contact`}>
          <h4 id={`${headingId}-contact`}>Contacto</h4>
          <dl className="booking-card__details">
            <div className="booking-card__detail">
              <dt>Cliente</dt>
              <dd>{booking.clientName}</dd>
            </div>
            <div className="booking-card__detail">
              <dt>Email</dt>
              <dd>{booking.email}</dd>
            </div>
            {hasPhone ? (
              <div className="booking-card__detail">
                <dt>Teléfono</dt>
                <dd>{booking.phone}</dd>
              </div>
            ) : null}
            {hasNote ? (
              <div className="booking-card__detail">
                <dt>Nota</dt>
                <dd>{booking.note}</dd>
              </div>
            ) : null}
          </dl>
        </section>

        <section className="booking-card__section" aria-labelledby={`${headingId}-management`}>
          <h4 id={`${headingId}-management`}>Gestión</h4>
          <dl className="booking-card__details">
            {managementDates.map((item) => (
              <div key={item.label} className="booking-card__detail">
                <dt>{item.label}</dt>
                <dd>
                  {formatDateTimeWithZone(item.value, resource.timezone)}
                </dd>
              </div>
            ))}
          </dl>
        </section>
      </div>

      <div className="booking-card__actions">
        <Link
          className="button button--secondary"
          to={`/resources/${resource.id}/bookings/${booking.id}`}
          aria-label={`Ver detalle de la reserva ${booking.id}`}
        >
          Ver detalle
        </Link>
        <Link
          className="button button--secondary"
          to={`/resources/${resource.id}/bookings/${booking.id}/history`}
          aria-label={`Ver historial de la reserva ${booking.id}`}
        >
          Ver historial
        </Link>
      </div>
    </article>
  )
}

interface ManagementDate {
  label: string
  value: string
}

function getManagementDates(booking: BookingResponse): ManagementDate[] {
  const dates: ManagementDate[] = [
    { label: 'Creada', value: booking.createdAt },
  ]

  if (
    booking.expiresAt &&
    (booking.status === 'PENDING' || booking.status === 'EXPIRED')
  ) {
    dates.push({ label: 'Expira', value: booking.expiresAt })
  }
  if (booking.confirmedAt) {
    dates.push({ label: 'Confirmada', value: booking.confirmedAt })
  }
  if (booking.cancelledAt) {
    dates.push({ label: 'Cancelada', value: booking.cancelledAt })
  }
  if (booking.reprogrammedAt) {
    dates.push({ label: 'Reprogramada', value: booking.reprogrammedAt })
  }
  if (booking.expiredAt) {
    dates.push({ label: 'Vencida', value: booking.expiredAt })
  }

  return dates
}

interface BookingsErrorProps {
  error: Error
  onRetry: () => void
}

function BookingsError({ error, onRetry }: BookingsErrorProps) {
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

  const message = getLoadErrorMessage(error)

  if (error instanceof ApiRequestError && error.status === 400) {
    return <ErrorState title="Rango de fechas no válido" message={message} />
  }

  return (
    <ErrorState
      title="No se pudo consultar el listado de reservas"
      message={message}
      onRetry={onRetry}
    />
  )
}

function getLoadErrorMessage(error: Error): string {
  if (error instanceof ApiRequestError) {
    return getErrorMessage(error.code, error.status, error.message)
  }
  return getErrorMessage(null, null, error.message)
}

function isNotFound(error: Error): boolean {
  return (
    error instanceof ApiRequestError &&
    (error.status === 404 ||
      error.code === 'RESOURCE_NOT_FOUND' ||
      error.code === 'NOT_FOUND')
  )
}

function formatSlotLabel(
  booking: Pick<BookingResponse, 'startAt' | 'endAt'>,
  timezone: string,
): string {
  const dateKey = formatLocalDateKey(booking.startAt, timezone)
  return `${formatDateLabel(dateKey)} ${formatTimeRange(
    booking.startAt,
    booking.endAt,
    timezone,
  )} (${timezone})`
}

function formatDateLabel(dateKey: string): string {
  const [year, month, day] = dateKey.split('-')
  return year && month && day ? `${day}/${month}/${year}` : dateKey
}
