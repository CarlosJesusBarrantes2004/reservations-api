import type { BookingResponse, BookingStatus } from '../../../shared/api/types'
import {
  StatusBadge,
  type StatusBadgeTone,
} from '../../../shared/components/StatusBadge'
import {
  formatDateTimeWithZone,
  formatLocalDateKey,
  formatTimeRange,
} from '../../../shared/utils/dateTime'
import { getBookingStatusLabel } from '../../../shared/utils/labels'

const BOOKING_STATUS_TONES: Record<BookingStatus, StatusBadgeTone> = {
  PENDING: 'warning',
  CONFIRMED: 'success',
  CANCELLED: 'neutral',
  EXPIRED: 'danger',
}

export interface BookingDetailsProps {
  booking: BookingResponse
  timezone: string
}

interface ManagementDate {
  label: string
  value: string
}

export function BookingDetails({ booking, timezone }: BookingDetailsProps) {
  const hasPhone = Boolean(booking.phone?.trim())
  const hasNote = Boolean(booking.note?.trim())
  const previousStartAt = booking.previousStartAt
  const previousEndAt = booking.previousEndAt
  const hasPreviousSlot = Boolean(previousStartAt && previousEndAt)
  const managementDates = getManagementDates(booking)

  return (
    <article
      className="booking-detail"
      data-booking-id={booking.id}
      data-status={booking.status}
      aria-labelledby="booking-details-title"
    >
      <div className="booking-detail__header">
        <h2 id="booking-details-title">Información de la reserva</h2>
        <StatusBadge
          label={getBookingStatusLabel(booking.status)}
          tone={BOOKING_STATUS_TONES[booking.status]}
          code={booking.status}
        />
      </div>

      <p className="booking-detail__slot">
        <span className="booking-detail__slot-label">Turno</span>{' '}
        <strong>{formatSlotLabel(booking, timezone)}</strong>
      </p>

      {hasPreviousSlot && previousStartAt && previousEndAt ? (
        <section
          className="booking-detail__previous"
          aria-labelledby="booking-previous-slot-title"
        >
          <h3 id="booking-previous-slot-title">Turno anterior</h3>
          <p>
            <strong>
              {formatSlotLabel(
                { startAt: previousStartAt, endAt: previousEndAt },
                timezone,
              )}
            </strong>
          </p>
        </section>
      ) : null}

      <div className="booking-detail__body">
        <section
          className="booking-detail__section"
          aria-labelledby="booking-contact-title"
        >
          <h3 id="booking-contact-title">Contacto</h3>
          <dl className="booking-detail__details">
            <div className="booking-detail__detail">
              <dt>Cliente</dt>
              <dd>{booking.clientName}</dd>
            </div>
            <div className="booking-detail__detail">
              <dt>Email</dt>
              <dd>{booking.email}</dd>
            </div>
            {hasPhone ? (
              <div className="booking-detail__detail">
                <dt>Teléfono</dt>
                <dd>{booking.phone}</dd>
              </div>
            ) : null}
            {hasNote ? (
              <div className="booking-detail__detail">
                <dt>Nota</dt>
                <dd>{booking.note}</dd>
              </div>
            ) : null}
          </dl>
        </section>

        <section
          className="booking-detail__section"
          aria-labelledby="booking-management-title"
        >
          <h3 id="booking-management-title">Gestión</h3>
          <dl className="booking-detail__details">
            {managementDates.map((item) => (
              <div key={item.label} className="booking-detail__detail">
                <dt>{item.label}</dt>
                <dd>{formatDateTimeWithZone(item.value, timezone)}</dd>
              </div>
            ))}
          </dl>
        </section>
      </div>

      <p className="booking-detail__timezone">
        Horarios en <strong>{timezone}</strong>
      </p>
    </article>
  )
}

function getManagementDates(booking: BookingResponse): ManagementDate[] {
  const dates: ManagementDate[] = [
    { label: 'Creada', value: booking.createdAt },
  ]

  if (booking.expiresAt && booking.status === 'EXPIRED') {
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

function formatSlotLabel(
  slot: { startAt: string; endAt: string },
  timezone: string,
): string {
  const dateKey = formatLocalDateKey(slot.startAt, timezone)
  const [year, month, day] = dateKey.split('-')
  const dateLabel = year && month && day ? `${day}/${month}/${year}` : dateKey
  return `${dateLabel} ${formatTimeRange(slot.startAt, slot.endAt, timezone)} (${timezone})`
}
