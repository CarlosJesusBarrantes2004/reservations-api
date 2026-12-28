import { Link } from 'react-router-dom'
import type { DayOfWeek, ResourceType } from '../../../shared/api/types'
import { FormField } from '../../../shared/components/FormField'
import { getDayLabel, getResourceTypeLabel } from '../../../shared/utils/labels'

const RESOURCE_TYPES: readonly ResourceType[] = [
  'COURT',
  'CONSULTING_ROOM',
  'BARBER',
  'WORKSHOP',
  'OTHER',
]

export interface ScheduleDayFormValue {
  dayOfWeek: DayOfWeek
  open: boolean
  openingTime: string
  closingTime: string
}

export interface ResourceFormValues {
  name: string
  type: ResourceType
  capacity: string
  location: string
  description: string
  timezone: string
  slotDurationMinutes: string
  bufferMinutes: string
  schedule: ScheduleDayFormValue[]
}

export type ResourceFormErrors = Readonly<Record<string, string | undefined>>

export interface ResourceFormProps {
  values: ResourceFormValues
  errors: ResourceFormErrors
  submitting: boolean
  onChange: (values: ResourceFormValues) => void
  onSubmit: () => void
}

export function ResourceForm({
  values,
  errors,
  submitting,
  onChange,
  onSubmit,
}: ResourceFormProps) {
  const updateField = <K extends keyof ResourceFormValues>(
    field: K,
    value: ResourceFormValues[K],
  ) => {
    onChange({ ...values, [field]: value })
  }

  const updateScheduleDay = (
    dayOfWeek: DayOfWeek,
    changes: Partial<Omit<ScheduleDayFormValue, 'dayOfWeek'>>,
  ) => {
    updateField(
      'schedule',
      values.schedule.map((day) =>
        day.dayOfWeek === dayOfWeek ? { ...day, ...changes } : day,
      ),
    )
  }

  return (
    <form
      className="resource-form"
      noValidate
      aria-busy={submitting || undefined}
      onSubmit={(event) => {
        event.preventDefault()
        onSubmit()
      }}
    >
      <section
        className="resource-form__section"
        aria-labelledby="resource-basic-title"
      >
        <h2 id="resource-basic-title">Datos del recurso</h2>
        <div className="resource-form__grid">
          <FormField
            id="resource-name"
            label="Nombre"
            required
            hint="Obligatorio. Máximo 100 caracteres."
            error={errors.name}
          >
            <input
              type="text"
              value={values.name}
              onChange={(event) => updateField('name', event.target.value)}
              autoComplete="off"
            />
          </FormField>

          <FormField id="resource-type" label="Tipo" required error={errors.type}>
            <select
              value={values.type}
              onChange={(event) =>
                updateField('type', event.target.value as ResourceType)
              }
            >
              {RESOURCE_TYPES.map((type) => (
                <option key={type} value={type}>
                  {getResourceTypeLabel(type)}
                </option>
              ))}
            </select>
          </FormField>

          <FormField
            id="resource-capacity"
            label="Capacidad"
            required
            hint="Obligatorio. Debe ser al menos 1."
            error={errors.capacity}
          >
            <input
              type="number"
              min={1}
              step={1}
              value={values.capacity}
              onChange={(event) => updateField('capacity', event.target.value)}
            />
          </FormField>

          <FormField
            id="resource-timezone"
            label="Zona horaria"
            required
            hint="Obligatorio. Identificador IANA, por ejemplo Europe/Madrid."
            error={errors.timezone}
          >
            <input
              type="text"
              value={values.timezone}
              onChange={(event) => updateField('timezone', event.target.value)}
              autoComplete="off"
            />
          </FormField>

          <FormField
            id="resource-slot-duration"
            label="Duración del turno"
            required
            hint="Obligatorio. En minutos; debe ser mayor que cero."
            error={errors.slotDurationMinutes}
          >
            <input
              type="number"
              min={1}
              step={1}
              value={values.slotDurationMinutes}
              onChange={(event) =>
                updateField('slotDurationMinutes', event.target.value)
              }
            />
          </FormField>

          <FormField
            id="resource-buffer"
            label="Margen entre turnos"
            required
            hint="Obligatorio. En minutos; puede ser 0."
            error={errors.bufferMinutes}
          >
            <input
              type="number"
              min={0}
              step={1}
              value={values.bufferMinutes}
              onChange={(event) => updateField('bufferMinutes', event.target.value)}
            />
          </FormField>

          <div className="resource-form__wide">
            <FormField
              id="resource-location"
              label="Ubicación"
              hint="Opcional. Máximo 150 caracteres."
              error={errors.location}
            >
              <input
                type="text"
                value={values.location}
                onChange={(event) => updateField('location', event.target.value)}
                autoComplete="off"
              />
            </FormField>
          </div>

          <div className="resource-form__wide">
            <FormField
              id="resource-description"
              label="Descripción"
              hint="Opcional. Máximo 500 caracteres."
              error={errors.description}
            >
              <textarea
                rows={3}
                value={values.description}
                onChange={(event) => updateField('description', event.target.value)}
              />
            </FormField>
          </div>
        </div>
      </section>

      <fieldset
        className="resource-form__section schedule-editor"
        aria-describedby={
          errors.schedule
            ? 'resource-schedule-hint resource-schedule-error'
            : 'resource-schedule-hint'
        }
        aria-invalid={errors.schedule ? true : undefined}
      >
        <legend>Horario semanal</legend>
        <p id="resource-schedule-hint" className="resource-form__hint">
          Marca los días de apertura. Los días no marcados se consideran cerrados.
        </p>
        {errors.schedule ? (
          <p
            id="resource-schedule-error"
            role="alert"
            className="form-field__error"
          >
            {errors.schedule}
          </p>
        ) : null}
        <div className="schedule-editor__days">
          {values.schedule.map((day) => {
            const dayLabel = getDayLabel(day.dayOfWeek)
            const rowError = errors[`schedule-${day.dayOfWeek}`]
            const controlPrefix = `resource-schedule-${day.dayOfWeek}`
            return (
              <div key={day.dayOfWeek} className="schedule-editor__row">
                <label
                  htmlFor={`${controlPrefix}-open`}
                  className="schedule-editor__toggle"
                >
                  <input
                    id={`${controlPrefix}-open`}
                    type="checkbox"
                    checked={day.open}
                    onChange={(event) =>
                      updateScheduleDay(day.dayOfWeek, { open: event.target.checked })
                    }
                  />
                  <span>{dayLabel}</span>
                </label>
                <div className="schedule-editor__times">
                  <label className="schedule-editor__time">
                    <span>Apertura</span>
                    <input
                      type="time"
                      aria-label={`Apertura de ${dayLabel}`}
                      value={day.openingTime}
                      disabled={!day.open}
                      required={day.open}
                      aria-invalid={rowError ? true : undefined}
                      aria-describedby={rowError ? `${controlPrefix}-error` : undefined}
                      onChange={(event) =>
                        updateScheduleDay(day.dayOfWeek, {
                          openingTime: event.target.value,
                        })
                      }
                    />
                  </label>
                  <label className="schedule-editor__time">
                    <span>Cierre</span>
                    <input
                      type="time"
                      aria-label={`Cierre de ${dayLabel}`}
                      value={day.closingTime}
                      disabled={!day.open}
                      required={day.open}
                      aria-invalid={rowError ? true : undefined}
                      aria-describedby={rowError ? `${controlPrefix}-error` : undefined}
                      onChange={(event) =>
                        updateScheduleDay(day.dayOfWeek, {
                          closingTime: event.target.value,
                        })
                      }
                    />
                  </label>
                </div>
                <span
                  className={`schedule-editor__state${
                    day.open ? ' schedule-editor__state--open' : ''
                  }`}
                >
                  {day.open ? 'Abierto' : 'Cerrado'}
                </span>
                {rowError ? (
                  <p
                    id={`${controlPrefix}-error`}
                    role="alert"
                    className="form-field__error schedule-editor__error"
                  >
                    {rowError}
                  </p>
                ) : null}
              </div>
            )
          })}
        </div>
      </fieldset>

      {submitting ? (
        <p role="status" className="resource-form__status">
          Creando recurso…
        </p>
      ) : null}

      <div className="resource-form__actions">
        <button type="submit" className="button button--primary" disabled={submitting}>
          {submitting ? 'Creando recurso…' : 'Crear recurso'}
        </button>
        <Link className="button button--secondary" to="/resources">
          Cancelar
        </Link>
      </div>
    </form>
  )
}
