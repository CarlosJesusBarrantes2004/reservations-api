import { useRef, useState, type FormEvent } from 'react'
import {
  ApiRequestError,
  fieldErrorMap,
  getErrorMessage,
  unmatchedFieldErrors,
} from '../../../shared/api/errors'
import type {
  BookingResponse,
  ResourceResponse,
  SlotAvailabilityResponse,
} from '../../../shared/api/types'
import { FeedbackBanner } from '../../../shared/components/FeedbackBanner'
import { FormField } from '../../../shared/components/FormField'
import {
  EmptyState,
  ErrorState,
  LoadingState,
} from '../../../shared/components/StateFeedback'
import { useApiQuery } from '../../../shared/hooks/useApiQuery'
import {
  formatLocalDateKey,
  formatTimeRange,
  getDefaultDateRange,
} from '../../../shared/utils/dateTime'
import { getAvailability, reschedule } from '../api/bookingsApi'
import { AvailabilitySlotGrid } from './AvailabilitySlotGrid'

interface RescheduleFeedback {
  title: string
  message: string
  canRefresh: boolean
}

interface ReschedulePanelProps {
  booking: BookingResponse
  resource: ResourceResponse
  onSuccess: (booking: BookingResponse) => void
  onStateConflict: (error: ApiRequestError) => void
  onRefreshBooking: () => void
  onCancel: () => void
}

export function ReschedulePanel({
  booking,
  resource,
  onSuccess,
  onStateConflict,
  onRefreshBooking,
  onCancel,
}: ReschedulePanelProps) {
  const [initialRange] = useState(() =>
    getDefaultDateRange(resource.timezone, new Date(booking.startAt)),
  )
  const [email, setEmail] = useState('')
  const [emailError, setEmailError] = useState<string | null>(null)
  const [selectedSlot, setSelectedSlot] =
    useState<SlotAvailabilityResponse | null>(null)
  const [conflict, setConflict] = useState<ApiRequestError | null>(null)
  const [feedback, setFeedback] = useState<RescheduleFeedback | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const submittingRef = useRef(false)

  const { data, error, loading, reload } = useApiQuery(
    (signal) =>
      getAvailability(
        resource.id,
        initialRange.from,
        initialRange.to,
        signal,
      ),
    [resource.id, initialRange.from, initialRange.to],
  )

  const handleEmailChange = (value: string) => {
    setEmail(value)
    setEmailError(null)
    if (feedback) {
      setFeedback(null)
    }
  }

  const handleSelectSlot = (slot: SlotAvailabilityResponse) => {
    if (submittingRef.current) {
      return
    }
    setSelectedSlot(slot)
    setConflict(null)
    setFeedback(null)
    setEmailError(null)
  }

  const handleSelectSuggestedSlot = () => {
    const suggestedSlot = conflict?.suggestedSlot
    if (!suggestedSlot || submittingRef.current) {
      return
    }
    setSelectedSlot({
      startAt: suggestedSlot.startAt,
      endAt: suggestedSlot.endAt,
      available: true,
    })
    setConflict(null)
    setFeedback(null)
    setEmailError(null)
  }

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (submittingRef.current) {
      return
    }
    if (!selectedSlot) {
      setFeedback({
        title: 'No se pudo reprogramar la reserva',
        message: 'Selecciona un turno libre antes de reprogramar.',
        canRefresh: false,
      })
      return
    }

    const validationError = validateEmail(email)
    if (validationError) {
      setEmailError(validationError)
      setFeedback({
        title: 'No se pudo reprogramar la reserva',
        message: 'Revisa los campos marcados antes de continuar.',
        canRefresh: false,
      })
      return
    }

    void submitReschedule(selectedSlot.startAt, email.trim())
  }

  const submitReschedule = async (startAt: string, trimmedEmail: string) => {
    if (submittingRef.current) {
      return
    }

    setEmailError(null)
    setFeedback(null)
    setConflict(null)
    submittingRef.current = true
    setSubmitting(true)

    try {
      const updated = await reschedule(booking.id, {
        startAt,
        email: trimmedEmail,
      })
      onSuccess(updated)
    } catch (caught) {
      if (!(caught instanceof ApiRequestError)) {
        setFeedback({
          title: 'No se pudo confirmar el resultado',
          message: getErrorMessage(null, null),
          canRefresh: true,
        })
        return
      }

      if (caught.status === 400) {
        const fieldErrors = fieldErrorMap(caught.errors)
        let nextEmailError = fieldErrors.email ?? null
        if (!nextEmailError && caught.code === 'EMAIL_MISMATCH') {
          nextEmailError =
            caught.message || getErrorMessage(caught.code, caught.status)
        }
        setEmailError(nextEmailError)
        const unmatched = unmatchedFieldErrors(caught.errors, ['email'])
        const baseMessage =
          caught.message || getErrorMessage(caught.code, caught.status)
        setFeedback({
          title: 'No se pudo reprogramar la reserva',
          message: [baseMessage, ...unmatched.map((item) => item.message)].join(
            ' ',
          ),
          canRefresh: false,
        })
        return
      }

      if (caught.status === 409 && caught.code === 'SLOT_NOT_AVAILABLE') {
        setConflict(caught)
        return
      }

      if (caught.status === 409) {
        onStateConflict(caught)
        return
      }

      if (caught.status === 404) {
        onRefreshBooking()
        return
      }

      if (caught.isNetworkError || caught.isServerError) {
        setFeedback({
          title: 'No se pudo confirmar el resultado',
          message:
            caught.message || getErrorMessage(caught.code, caught.status),
          canRefresh: true,
        })
        return
      }

      setFeedback({
        title: 'No se pudo reprogramar la reserva',
        message: caught.message || getErrorMessage(caught.code, caught.status),
        canRefresh: false,
      })
    } finally {
      submittingRef.current = false
      setSubmitting(false)
    }
  }

  const originalSlotLabel = formatSlotLabel(booking, resource.timezone)
  const selectedSlotLabel = selectedSlot
    ? formatSlotLabel(selectedSlot, resource.timezone)
    : 'Selecciona un turno libre'

  return (
    <section
      className="availability-panel reschedule-panel"
      aria-labelledby="reschedule-panel-title"
    >
      <div className="reschedule-panel__header">
        <div className="reschedule-panel__heading">
          <p className="eyebrow">Reprogramación</p>
          <h2 id="reschedule-panel-title">Reprogramar reserva</h2>
        </div>
        <button
          type="button"
          className="button button--secondary"
          disabled={submitting}
          onClick={onCancel}
        >
          Volver a la reserva
        </button>
      </div>

      <dl className="reschedule-panel__summary">
        <div>
          <dt>Turno original</dt>
          <dd>
            <strong>{originalSlotLabel}</strong>
          </dd>
        </div>
        <div>
          <dt>Nuevo turno</dt>
          <dd>
            {selectedSlot ? <strong>{selectedSlotLabel}</strong> : selectedSlotLabel}
          </dd>
        </div>
      </dl>

      {feedback ? (
        <FeedbackBanner variant="error" title={feedback.title}>
          <p>{feedback.message}</p>
          {feedback.canRefresh ? (
            <div className="booking-actions__refresh">
              <button
                type="button"
                className="button button--secondary"
                onClick={onRefreshBooking}
              >
                Actualizar reserva
              </button>
            </div>
          ) : null}
        </FeedbackBanner>
      ) : null}

      {conflict ? (
        <FeedbackBanner
          variant="error"
          title={getConflictTitle(conflict.code)}
        >
          <p>
            {getErrorMessage(
              conflict.code,
              conflict.status,
              conflict.message,
            )}
          </p>
          {conflict.suggestedSlot ? (
            <div className="conflict-notice__suggestion">
              <p>
                Sugerencia informativa (no garantizada):{' '}
                <strong>
                  {formatSlotLabel(conflict.suggestedSlot, resource.timezone)}
                </strong>
              </p>
              <button
                type="button"
                className="button button--secondary"
                onClick={handleSelectSuggestedSlot}
              >
                Seleccionar turno sugerido
              </button>
            </div>
          ) : null}
          <div className="conflict-notice__actions">
            <button
              type="button"
              className="button button--secondary"
              onClick={reload}
            >
              Actualizar disponibilidad
            </button>
          </div>
        </FeedbackBanner>
      ) : null}

      <form
        className="reschedule-panel__form"
        noValidate
        onSubmit={handleSubmit}
      >
        <FormField
          id="reschedule-email"
          label="Email registrado"
          required
          hint="Obligatorio. Debe coincidir con el email registrado en la reserva."
          error={emailError}
        >
          <input
            type="email"
            value={email}
            maxLength={150}
            autoComplete="email"
            disabled={submitting}
            onChange={(event) => handleEmailChange(event.target.value)}
          />
        </FormField>

        <section
          className="reschedule-panel__availability"
          aria-labelledby="reschedule-availability-title"
        >
          <div className="reschedule-panel__availability-header">
            <h3 id="reschedule-availability-title">
              Disponibilidad actual del recurso
            </h3>
            <button
              type="button"
              className="button button--secondary"
              disabled={submitting}
              onClick={reload}
            >
              Actualizar disponibilidad
            </button>
          </div>
          <p className="availability-panel__hint">
            Elige un turno libre del mismo recurso. Rango consultado: del{' '}
            {formatDateLabel(initialRange.from)} al{' '}
            {formatDateLabel(initialRange.to)}.
          </p>

          {loading ? (
            <LoadingState message="Consultando disponibilidad…" />
          ) : error ? (
            <ErrorState
              title="No se pudo consultar la disponibilidad"
              message={getAvailabilityErrorMessage(error)}
              onRetry={reload}
            />
          ) : data && data.slots.length === 0 ? (
            <EmptyState
              title="Sin turnos disponibles"
              message="No hay turnos para el rango consultado. Actualiza la disponibilidad o inténtalo más tarde."
            />
          ) : data ? (
            <AvailabilitySlotGrid
              slots={data.slots}
              timezone={resource.timezone}
              selectedSlot={selectedSlot}
              onSelectSlot={handleSelectSlot}
            />
          ) : null}
        </section>

        <div className="reschedule-panel__actions">
          {submitting ? (
            <p className="booking-action-form__progress" role="status">
              Procesando reprogramación…
            </p>
          ) : null}
          <button
            type="button"
            className="button button--secondary"
            disabled={submitting}
            onClick={onCancel}
          >
            Cancelar
          </button>
          <button
            type="submit"
            className="button button--primary"
            disabled={submitting || !selectedSlot}
          >
            {submitting ? 'Reprogramando reserva…' : 'Reprogramar reserva'}
          </button>
        </div>
      </form>
    </section>
  )
}

function validateEmail(value: string): string | null {
  const email = value.trim()
  if (!email) {
    return 'El email es obligatorio.'
  }
  if (email.length > 150) {
    return 'El email no puede superar los 150 caracteres.'
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    return 'El email no tiene un formato válido.'
  }
  return null
}

function getConflictTitle(code: string): string {
  switch (code) {
    case 'SLOT_NOT_AVAILABLE':
      return 'El turno ya no está disponible'
    case 'RESOURCE_INACTIVE':
      return 'Recurso inactivo'
    case 'INVALID_BOOKING_STATE':
      return 'Estado de la reserva no permitido'
    case 'BOOKING_EXPIRED':
      return 'La reserva ha vencido'
    case 'BOOKING_ALREADY_STARTED':
      return 'La reserva ya ha comenzado'
    default:
      return 'Conflicto al reprogramar la reserva'
  }
}

function getAvailabilityErrorMessage(error: Error): string {
  if (error instanceof ApiRequestError) {
    return getErrorMessage(error.code, error.status, error.message)
  }
  return getErrorMessage(null, null, error.message)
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

function formatDateLabel(dateKey: string): string {
  const [year, month, day] = dateKey.split('-')
  return year && month && day ? `${day}/${month}/${year}` : dateKey
}
