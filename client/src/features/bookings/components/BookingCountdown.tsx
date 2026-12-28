import { useEffect } from 'react'
import { useCountdown } from '../../../shared/hooks/useCountdown'
import { formatCountdown, formatDateTimeWithZone } from '../../../shared/utils/dateTime'

export interface BookingCountdownProps {
  expiresAt: string | null | undefined
  timezone: string
  now?: () => number
  onExpiredChange?: (expired: boolean) => void
}

export function BookingCountdown({
  expiresAt,
  timezone,
  now,
  onExpiredChange,
}: BookingCountdownProps) {
  const { remainingMs, expired } = useCountdown(expiresAt, now)

  useEffect(() => {
    onExpiredChange?.(expired)
  }, [expired, onExpiredChange])

  if (!expiresAt) {
    return (
      <p className="booking-countdown__missing">
        Sin fecha de expiración informada.
      </p>
    )
  }

  return (
    <div
      className={`booking-countdown${
        expired ? ' booking-countdown--expired' : ''
      }`}
    >
      <p className="booking-countdown__expiration">
        Expira: <strong>{formatDateTimeWithZone(expiresAt, timezone)}</strong>
      </p>
      {expired ? (
        <p className="booking-countdown__expired-notice">
          El bloqueo temporal ha vencido. La reserva ya no está garantizada; el
          servidor confirmará su estado real en la próxima acción.
        </p>
      ) : (
        <p className="booking-countdown__remaining">
          Tiempo restante: <strong>{formatCountdown(remainingMs)}</strong>
        </p>
      )}
    </div>
  )
}
