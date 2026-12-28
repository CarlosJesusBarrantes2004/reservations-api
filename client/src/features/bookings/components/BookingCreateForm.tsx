import type { FormEvent } from 'react'
import type { SlotAvailabilityResponse } from '../../../shared/api/types'
import { FormField } from '../../../shared/components/FormField'
import { formatLocalDateKey, formatTimeRange } from '../../../shared/utils/dateTime'

export interface BookingFormValues {
  clientName: string
  email: string
  phone: string
  note: string
}

export type BookingFormErrors = Partial<Record<keyof BookingFormValues, string>>

export interface BookingCreateFormProps {
  resourceName: string
  timezone: string
  slot: Pick<SlotAvailabilityResponse, 'startAt' | 'endAt'>
  values: BookingFormValues
  errors: BookingFormErrors
  submitting: boolean
  onChange: (values: BookingFormValues) => void
  onSubmit: () => void
}

const BOOKING_FIELD_IDS: Record<keyof BookingFormValues, string> = {
  clientName: 'booking-client-name',
  email: 'booking-email',
  phone: 'booking-phone',
  note: 'booking-note',
}

function formatBookingSlotLabel(
  slot: Pick<SlotAvailabilityResponse, 'startAt' | 'endAt'>,
  timezone: string,
): string {
  const dateKey = formatLocalDateKey(slot.startAt, timezone)
  const [year, month, day] = dateKey.split('-')
  const dateLabel = year && month && day ? `${day}/${month}/${year}` : dateKey
  return `${dateLabel} ${formatTimeRange(slot.startAt, slot.endAt, timezone)} (${timezone})`
}

export function BookingCreateForm({
  resourceName,
  timezone,
  slot,
  values,
  errors,
  submitting,
  onChange,
  onSubmit,
}: BookingCreateFormProps) {
  const updateField = (field: keyof BookingFormValues, value: string) => {
    onChange({ ...values, [field]: value })
  }

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (submitting) {
      return
    }
    onSubmit()
  }

  return (
    <section
      className="availability-panel booking-form-panel"
      aria-labelledby="booking-form-title"
    >
      <div className="booking-form-panel__header">
        <h2 id="booking-form-title">Datos de la reserva</h2>
        <dl className="booking-form__context">
          <div>
            <dt>Recurso</dt>
            <dd>{resourceName}</dd>
          </div>
          <div>
            <dt>Turno</dt>
            <dd>{formatBookingSlotLabel(slot, timezone)}</dd>
          </div>
        </dl>
      </div>

      <form className="booking-form" noValidate onSubmit={handleSubmit}>
        <div className="booking-form__grid">
          <FormField
            id={BOOKING_FIELD_IDS.clientName}
            label="Nombre"
            required
            hint="Obligatorio. Máximo 100 caracteres."
            error={errors.clientName}
          >
            <input
              type="text"
              value={values.clientName}
              maxLength={100}
              autoComplete="name"
              onChange={(event) => updateField('clientName', event.target.value)}
            />
          </FormField>

          <FormField
            id={BOOKING_FIELD_IDS.email}
            label="Email"
            required
            hint="Obligatorio. Email válido, máximo 150 caracteres."
            error={errors.email}
          >
            <input
              type="email"
              value={values.email}
              maxLength={150}
              autoComplete="email"
              onChange={(event) => updateField('email', event.target.value)}
            />
          </FormField>

          <FormField
            id={BOOKING_FIELD_IDS.phone}
            label="Teléfono"
            hint="Opcional. Máximo 30 caracteres."
            error={errors.phone}
          >
            <input
              type="tel"
              value={values.phone}
              maxLength={30}
              autoComplete="tel"
              onChange={(event) => updateField('phone', event.target.value)}
            />
          </FormField>

          <FormField
            id={BOOKING_FIELD_IDS.note}
            label="Nota"
            hint="Opcional. Máximo 500 caracteres."
            error={errors.note}
          >
            <textarea
              value={values.note}
              maxLength={500}
              rows={3}
              onChange={(event) => updateField('note', event.target.value)}
            />
          </FormField>
        </div>

        <div className="booking-form__actions">
          {submitting ? (
            <p className="booking-form__progress" role="status">
              Creando reserva…
            </p>
          ) : null}
          <button
            type="submit"
            className="button button--primary"
            disabled={submitting}
          >
            {submitting ? 'Creando reserva…' : 'Crear reserva'}
          </button>
        </div>
      </form>
    </section>
  )
}
