import { ApiRequestError, getErrorMessage } from '../../../shared/api/errors'
import type { SuggestedSlot } from '../../../shared/api/types'
import { FeedbackBanner } from '../../../shared/components/FeedbackBanner'
import { formatLocalDateKey, formatTimeRange } from '../../../shared/utils/dateTime'

export interface ConflictNoticeProps {
  error: ApiRequestError
  timezone: string
  onSelectSuggestedSlot?: () => void
  onRefreshAvailability?: () => void
  onRefreshResource?: () => void
}

export function ConflictNotice({
  error,
  timezone,
  onSelectSuggestedSlot,
  onRefreshAvailability,
  onRefreshResource,
}: ConflictNoticeProps) {
  const suggestedSlot = error.suggestedSlot
  const message = getErrorMessage(error.code, error.status, error.message)
  const title = getConflictTitle(error.code)
  const refreshResource = error.code === 'RESOURCE_INACTIVE'

  return (
    <div className="conflict-notice">
      <FeedbackBanner variant="error" title={title}>
        <p>{message}</p>
        {suggestedSlot ? (
          <div className="conflict-notice__suggestion">
            <p>
              Sugerencia informativa (no garantizada):{' '}
              <strong>{formatSuggestedSlot(suggestedSlot, timezone)}</strong>
            </p>
            {onSelectSuggestedSlot ? (
              <button
                type="button"
                className="button button--secondary"
                onClick={onSelectSuggestedSlot}
              >
                Seleccionar turno sugerido
              </button>
            ) : null}
          </div>
        ) : null}
        {refreshResource && onRefreshResource ? (
          <div className="conflict-notice__actions">
            <button
              type="button"
              className="button button--secondary"
              onClick={onRefreshResource}
            >
              Actualizar recurso
            </button>
          </div>
        ) : null}
        {!refreshResource && onRefreshAvailability ? (
          <div className="conflict-notice__actions">
            <button
              type="button"
              className="button button--secondary"
              onClick={onRefreshAvailability}
            >
              Actualizar disponibilidad
            </button>
          </div>
        ) : null}
      </FeedbackBanner>
    </div>
  )
}

function getConflictTitle(code: string): string {
  switch (code) {
    case 'SLOT_NOT_AVAILABLE':
      return 'El turno ya no está disponible'
    case 'PENDING_BOOKING_LIMIT_EXCEEDED':
      return 'Límite de reservas pendientes'
    case 'RESOURCE_INACTIVE':
      return 'Recurso inactivo'
    case 'RESOURCE_BUSY':
      return 'El recurso está ocupado'
    default:
      return 'Conflicto al crear la reserva'
  }
}

function formatSuggestedSlot(slot: SuggestedSlot, timezone: string): string {
  const dateKey = formatLocalDateKey(slot.startAt, timezone)
  const [year, month, day] = dateKey.split('-')
  const dateLabel = year && month && day ? `${day}/${month}/${year}` : dateKey
  return `${dateLabel} ${formatTimeRange(slot.startAt, slot.endAt, timezone)} (${timezone})`
}
