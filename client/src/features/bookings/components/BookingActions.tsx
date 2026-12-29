import { useRef, useState, type FormEvent } from 'react'
import {
  ApiRequestError,
  fieldErrorMap,
  getErrorMessage,
  unmatchedFieldErrors,
} from '../../../shared/api/errors'
import type { BookingResponse } from '../../../shared/api/types'
import { ConfirmDialog } from '../../../shared/components/ConfirmDialog'
import { FeedbackBanner } from '../../../shared/components/FeedbackBanner'
import { FormField } from '../../../shared/components/FormField'
import { formatLocalDateKey, formatTimeRange } from '../../../shared/utils/dateTime'
import { cancel, confirm } from '../api/bookingsApi'

type ActionMode = 'confirm' | 'cancel'

interface ActionFeedback {
  title: string
  message: string
  canRefresh: boolean
}

interface BookingActionsProps {
  booking: BookingResponse
  timezone: string
  canConfirm: boolean
  canCancel: boolean
  confirmExpired?: boolean
  onSuccess: (booking: BookingResponse, action: ActionMode) => void
  onConflict: (error: ApiRequestError) => void
  onRefreshBooking: () => void
}

export function BookingActions({
  booking,
  timezone,
  canConfirm,
  canCancel,
  confirmExpired = false,
  onSuccess,
  onConflict,
  onRefreshBooking,
}: BookingActionsProps) {
  const [mode, setMode] = useState<ActionMode | null>(null)
  const [email, setEmail] = useState('')
  const [emailError, setEmailError] = useState<string | null>(null)
  const [feedback, setFeedback] = useState<ActionFeedback | null>(null)
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const submittingRef = useRef(false)

  const openMode = (nextMode: ActionMode) => {
    if (submittingRef.current) {
      return
    }
    if (nextMode === 'confirm' && confirmExpired) {
      return
    }
    setMode(nextMode)
    setEmail('')
    setEmailError(null)
    setFeedback(null)
    setConfirmOpen(false)
  }

  const closeMode = () => {
    if (submittingRef.current) {
      return
    }
    setMode(null)
    setEmail('')
    setEmailError(null)
    setFeedback(null)
    setConfirmOpen(false)
  }

  const handleEmailChange = (value: string) => {
    setEmail(value)
    setEmailError(null)
    if (feedback) {
      setFeedback(null)
    }
  }

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (submittingRef.current || !mode) {
      return
    }

    const validationError = validateEmail(email)
    if (validationError) {
      setEmailError(validationError)
      setFeedback({
        title: getErrorTitle(mode),
        message: 'Revisa los campos marcados antes de continuar.',
        canRefresh: false,
      })
      return
    }

    setEmailError(null)
    setFeedback(null)

    if (mode === 'cancel') {
      setConfirmOpen(true)
      return
    }

    void submitAction('confirm', email.trim())
  }

  const submitAction = async (action: ActionMode, trimmedEmail: string) => {
    if (submittingRef.current) {
      return
    }

    setFeedback(null)
    setEmailError(null)
    submittingRef.current = true
    setSubmitting(true)

    try {
      const updated =
        action === 'confirm'
          ? await confirm(booking.id, { email: trimmedEmail })
          : await cancel(booking.id, { email: trimmedEmail })

      setConfirmOpen(false)
      setMode(null)
      setEmail('')
      setEmailError(null)
      setFeedback(null)
      onSuccess(updated, action)
    } catch (caught) {
      setConfirmOpen(false)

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
          title: getErrorTitle(action),
          message: [baseMessage, ...unmatched.map((item) => item.message)].join(
            ' ',
          ),
          canRefresh: false,
        })
        return
      }

      if (caught.status === 409) {
        onConflict(caught)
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
        title: getErrorTitle(action),
        message: caught.message || getErrorMessage(caught.code, caught.status),
        canRefresh: false,
      })
    } finally {
      submittingRef.current = false
      setSubmitting(false)
    }
  }

  const slotLabel = formatSlotLabel(booking, timezone)
  const progressMessage =
    mode === 'confirm' ? 'Procesando confirmación…' : 'Procesando cancelación…'

  return (
    <section
      className="booking-actions"
      aria-labelledby="booking-actions-title"
    >
      <h2 id="booking-actions-title">Acciones de la reserva</h2>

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

      {confirmExpired && canConfirm ? (
        <p className="booking-actions__warning">
          El bloqueo temporal ha vencido; actualiza la reserva para conocer su
          estado real antes de confirmar.
        </p>
      ) : null}

      {mode ? (
        <form
          className="booking-action-form"
          noValidate
          aria-labelledby={`booking-${mode}-title`}
          onSubmit={handleSubmit}
        >
          <div className="booking-action-form__heading">
            <h3 id={`booking-${mode}-title`}>
              {mode === 'confirm' ? 'Confirmar reserva' : 'Cancelar reserva'}
            </h3>
            <p className="booking-action-form__description">
              {mode === 'confirm'
                ? 'Introduce el email registrado en la reserva para confirmarla.'
                : 'Introduce el email registrado y confirma la cancelación. La acción requiere una confirmación explícita antes de enviarse.'}
            </p>
          </div>

          <FormField
            id="booking-action-email"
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

          <div className="booking-action-form__actions">
            {submitting ? (
              <p className="booking-action-form__progress" role="status">
                {progressMessage}
              </p>
            ) : null}
            <button
              type="button"
              className="button button--secondary"
              disabled={submitting}
              onClick={closeMode}
            >
              Volver
            </button>
            <button
              type="submit"
              className={
                mode === 'confirm'
                  ? 'button button--primary'
                  : 'button button--danger'
              }
              disabled={submitting}
            >
              {mode === 'confirm'
                ? submitting
                  ? 'Confirmando reserva…'
                  : 'Confirmar reserva'
                : submitting
                  ? 'Cancelando reserva…'
                  : 'Cancelar reserva'}
            </button>
          </div>
        </form>
      ) : (
        <div className="booking-actions__buttons">
          {canConfirm ? (
            <button
              type="button"
              className="button button--primary"
              disabled={confirmExpired}
              onClick={() => openMode('confirm')}
            >
              Confirmar reserva
            </button>
          ) : null}
          {canCancel ? (
            <button
              type="button"
              className="button button--danger"
              onClick={() => openMode('cancel')}
            >
              Cancelar reserva
            </button>
          ) : null}
        </div>
      )}

      <ConfirmDialog
        open={confirmOpen}
        title="¿Cancelar esta reserva?"
        description={
          <>
            <p>
              Se cancelará la reserva del <strong>{slotLabel}</strong>. Esta
              acción no se puede deshacer.
            </p>
          </>
        }
        confirmLabel="Sí, cancelar reserva"
        cancelLabel="No, mantener reserva"
        busy={submitting}
        onConfirm={() => {
          if (!submittingRef.current) {
            void submitAction('cancel', email.trim())
          }
        }}
        onCancel={() => {
          if (!submittingRef.current) {
            setConfirmOpen(false)
          }
        }}
      />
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

function getErrorTitle(mode: ActionMode): string {
  return mode === 'confirm'
    ? 'No se pudo confirmar la reserva'
    : 'No se pudo cancelar la reserva'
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
