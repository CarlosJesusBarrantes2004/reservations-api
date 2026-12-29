import type {
  BookingEventResponse,
  BookingEventType,
} from '../../../shared/api/types'
import {
  StatusBadge,
  type StatusBadgeTone,
} from '../../../shared/components/StatusBadge'
import {
  formatDateTimeWithZone,
  formatLocalDateKey,
  formatTimeRange,
} from '../../../shared/utils/dateTime'
import {
  formatBookingTransition,
  getBookingEventLabel,
} from '../../../shared/utils/labels'

const EVENT_TONES: Record<BookingEventType, StatusBadgeTone> = {
  CREATED: 'info',
  CONFIRMED: 'success',
  CANCELLED: 'neutral',
  RESCHEDULED: 'warning',
  EXPIRED: 'danger',
}

export interface BookingHistoryTimelineProps {
  events: readonly BookingEventResponse[]
  timezone: string
}

export function BookingHistoryTimeline({
  events,
  timezone,
}: BookingHistoryTimelineProps) {
  return (
    <ol className="booking-history-timeline" aria-label="Eventos del historial">
      {events.map((event, index) => {
        const isRescheduled = event.eventType === 'RESCHEDULED'
        const hasPreviousSlot = Boolean(
          event.previousStartAt && event.previousEndAt,
        )

        return (
          <li
            key={`${event.eventType}-${event.occurredAt}-${index}`}
            className={`booking-history-event booking-history-event--${event.eventType.toLowerCase()}`}
            data-event-type={event.eventType}
          >
            <div className="booking-history-event__header">
              <span
                className="booking-history-event__marker"
                aria-hidden="true"
              />
              <h3 className="booking-history-event__title">
                <StatusBadge
                  label={getBookingEventLabel(event.eventType)}
                  tone={EVENT_TONES[event.eventType]}
                  code={event.eventType}
                />
              </h3>
            </div>

            <p className="booking-history-event__timestamp">
              <time dateTime={event.occurredAt}>
                {formatDateTimeWithZone(event.occurredAt, timezone)}
              </time>
            </p>

            <dl className="booking-history-event__details">
              <div className="booking-history-event__detail">
                <dt>Transición</dt>
                <dd>
                  {formatBookingTransition(event.fromStatus, event.toStatus)}
                </dd>
              </div>

              {isRescheduled ? (
                <>
                  {hasPreviousSlot &&
                  event.previousStartAt &&
                  event.previousEndAt ? (
                    <div className="booking-history-event__detail booking-history-event__detail--previous">
                      <dt>Turno anterior</dt>
                      <dd>
                        <strong>
                          {formatSlotLabel(
                            {
                              startAt: event.previousStartAt,
                              endAt: event.previousEndAt,
                            },
                            timezone,
                          )}
                        </strong>
                      </dd>
                    </div>
                  ) : null}
                  <div className="booking-history-event__detail booking-history-event__detail--new">
                    <dt>Turno nuevo</dt>
                    <dd>
                      <strong>
                        {formatSlotLabel(
                          { startAt: event.startAt, endAt: event.endAt },
                          timezone,
                        )}
                      </strong>
                    </dd>
                  </div>
                </>
              ) : (
                <div className="booking-history-event__detail">
                  <dt>Turno</dt>
                  <dd>
                    <strong>
                      {formatSlotLabel(
                        { startAt: event.startAt, endAt: event.endAt },
                        timezone,
                      )}
                    </strong>
                  </dd>
                </div>
              )}
            </dl>
          </li>
        )
      })}
    </ol>
  )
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
