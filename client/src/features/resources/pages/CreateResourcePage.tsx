import { useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { ApiRequestError, getErrorMessage } from '../../../shared/api/errors'
import type {
  CreateResourceRequest,
  DayOfWeek,
  ResourceResponse,
  ScheduleWindowRequest,
} from '../../../shared/api/types'
import { FeedbackBanner } from '../../../shared/components/FeedbackBanner'
import { getDayLabel } from '../../../shared/utils/labels'
import { createResource } from '../api/resourcesApi'
import {
  ResourceForm,
  type ResourceFormErrors,
  type ResourceFormValues,
} from '../components/ResourceForm'
import '../resources.css'

const VISIBLE_FIELDS = new Set([
  'name',
  'type',
  'capacity',
  'location',
  'description',
  'timezone',
  'slotDurationMinutes',
  'bufferMinutes',
])

const DAYS_OF_WEEK: readonly DayOfWeek[] = [
  'MONDAY',
  'TUESDAY',
  'WEDNESDAY',
  'THURSDAY',
  'FRIDAY',
  'SATURDAY',
  'SUNDAY',
]

const DEFAULT_OPENING_TIME = '09:00'
const DEFAULT_CLOSING_TIME = '18:00'

function getDefaultTimezone(): string {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
  } catch {
    return 'UTC'
  }
}

function createInitialResourceFormValues(): ResourceFormValues {
  return {
    name: '',
    type: 'COURT',
    capacity: '1',
    location: '',
    description: '',
    timezone: getDefaultTimezone(),
    slotDurationMinutes: '60',
    bufferMinutes: '0',
    schedule: DAYS_OF_WEEK.map((dayOfWeek) => ({
      dayOfWeek,
      open: dayOfWeek !== 'SATURDAY' && dayOfWeek !== 'SUNDAY',
      openingTime: DEFAULT_OPENING_TIME,
      closingTime: DEFAULT_CLOSING_TIME,
    })),
  }
}

function toScheduleRequests(values: ResourceFormValues): ScheduleWindowRequest[] {
  return values.schedule
    .filter((day) => day.open)
    .map((day) => ({
      dayOfWeek: day.dayOfWeek,
      openingTime: day.openingTime,
      closingTime: day.closingTime,
    }))
}

interface ValidationResult {
  errors: ResourceFormErrors
  request: CreateResourceRequest | null
}

export function CreateResourcePage() {
  const [values, setValues] = useState<ResourceFormValues>(() =>
    createInitialResourceFormValues(),
  )
  const [errors, setErrors] = useState<ResourceFormErrors>({})
  const [generalError, setGeneralError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [createdResource, setCreatedResource] = useState<ResourceResponse | null>(
    null,
  )
  const submittingRef = useRef(false)

  const handleChange = (nextValues: ResourceFormValues) => {
    setValues(nextValues)
    setErrors({})
    setGeneralError(null)
  }

  const handleSubmit = async () => {
    if (submittingRef.current) {
      return
    }

    const validation = validateResourceForm(values)
    if (!validation.request) {
      setErrors(validation.errors)
      setGeneralError('Revisa los campos marcados antes de continuar.')
      return
    }

    setErrors({})
    setGeneralError(null)
    submittingRef.current = true
    setSubmitting(true)

    try {
      const created = await createResource(validation.request)
      setCreatedResource(created)
    } catch (caught) {
      if (caught instanceof ApiRequestError) {
        if (caught.status === 400) {
          const { fieldErrors, unmatched } = mapValidationErrors(caught)
          setErrors(fieldErrors)
          const baseMessage = caught.message || getErrorMessage(caught.code, caught.status)
          setGeneralError(
            unmatched.length > 0 ? `${baseMessage} ${unmatched.join(' ')}` : baseMessage,
          )
        } else {
          setErrors({})
          setGeneralError(
            caught.message || getErrorMessage(caught.code, caught.status),
          )
        }
      } else {
        setErrors({})
        setGeneralError(getErrorMessage(null, null))
      }
    } finally {
      submittingRef.current = false
      setSubmitting(false)
    }
  }

  return (
    <section className="resource-form-page" aria-labelledby="create-resource-title">
      <header className="resource-form-page__header">
        <div>
          <p className="eyebrow">Recursos reservables</p>
          <h1 id="create-resource-title">Crear recurso</h1>
          <p className="resource-form-page__lead">
            Define los datos, la capacidad y el horario semanal del nuevo recurso.
          </p>
        </div>
        <Link className="button button--secondary" to="/resources">
          Volver al listado
        </Link>
      </header>

      {createdResource ? (
        <>
          <FeedbackBanner variant="success" title="Recurso creado">
            <p>El recurso {createdResource.name} se creó correctamente.</p>
          </FeedbackBanner>
          <div className="resource-form-page__success-actions">
            <Link
              className="button button--primary"
              to={`/resources/${createdResource.id}`}
            >
              Ver detalle del recurso
            </Link>
            <Link className="button button--secondary" to="/resources">
              Volver al listado
            </Link>
          </div>
        </>
      ) : (
        <>
          {generalError ? (
            <FeedbackBanner variant="error" title="No se pudo crear el recurso">
              <p>{generalError}</p>
            </FeedbackBanner>
          ) : null}
          <ResourceForm
            values={values}
            errors={errors}
            submitting={submitting}
            onChange={handleChange}
            onSubmit={() => {
              void handleSubmit()
            }}
          />
        </>
      )}
    </section>
  )
}

function validateResourceForm(values: ResourceFormValues): ValidationResult {
  const errors: Record<string, string> = {}

  const name = values.name.trim()
  if (!name) {
    errors.name = 'El nombre es obligatorio.'
  } else if (name.length > 100) {
    errors.name = 'El nombre no puede superar los 100 caracteres.'
  }

  if (!values.type) {
    errors.type = 'El tipo es obligatorio.'
  }

  const capacity = parseInteger(values.capacity)
  if (capacity === null || capacity < 1) {
    errors.capacity = 'La capacidad debe ser al menos 1.'
  }

  const location = values.location.trim()
  if (location.length > 150) {
    errors.location = 'La ubicación no puede superar los 150 caracteres.'
  }

  const description = values.description.trim()
  if (description.length > 500) {
    errors.description = 'La descripción no puede superar los 500 caracteres.'
  }

  const timezone = values.timezone.trim()
  if (!timezone) {
    errors.timezone = 'La zona horaria es obligatoria.'
  } else if (!isValidTimeZone(timezone)) {
    errors.timezone = 'La zona horaria no es válida.'
  }

  const slotDurationMinutes = parseInteger(values.slotDurationMinutes)
  if (slotDurationMinutes === null || slotDurationMinutes < 1) {
    errors.slotDurationMinutes = 'La duración de turno debe ser mayor que cero.'
  }

  const bufferMinutes = parseInteger(values.bufferMinutes)
  if (bufferMinutes === null || bufferMinutes < 0) {
    errors.bufferMinutes = 'El margen debe ser mayor o igual que cero.'
  }

  const openDays = values.schedule.filter((day) => day.open)
  if (openDays.length === 0) {
    errors.schedule = 'Debe informar al menos un día de atención.'
  }
  for (const day of openDays) {
    const dayLabel = getDayLabel(day.dayOfWeek)
    if (!day.openingTime || !day.closingTime) {
      errors[`schedule-${day.dayOfWeek}`] =
        `Indica la hora de apertura y cierre para ${dayLabel}.`
    } else if (day.closingTime <= day.openingTime) {
      errors[`schedule-${day.dayOfWeek}`] =
        `La hora de cierre de ${dayLabel} debe ser posterior a la de apertura.`
    }
  }

  if (Object.keys(errors).length > 0) {
    return { errors, request: null }
  }

  return {
    errors: {},
    request: {
      name,
      type: values.type,
      capacity: capacity as number,
      location: location || null,
      description: description || null,
      timezone,
      slotDurationMinutes: slotDurationMinutes as number,
      bufferMinutes: bufferMinutes as number,
      schedule: toScheduleRequests(values),
    },
  }
}

function parseInteger(value: string): number | null {
  const trimmed = value.trim()
  if (!/^-?\d+$/.test(trimmed)) {
    return null
  }
  return Number(trimmed)
}

function isValidTimeZone(timeZone: string): boolean {
  try {
    new Intl.DateTimeFormat('es-ES', { timeZone })
    return true
  } catch {
    return false
  }
}

function mapValidationErrors(error: ApiRequestError): {
  fieldErrors: Record<string, string>
  unmatched: string[]
} {
  const fieldErrors: Record<string, string> = {}
  const unmatched: string[] = []

  for (const violation of error.errors) {
    const field = violation.field.trim()
    if (VISIBLE_FIELDS.has(field)) {
      fieldErrors[field] = violation.message
    } else if (
      field === 'schedule' ||
      field.startsWith('schedule[') ||
      field.startsWith('schedule.')
    ) {
      if (!fieldErrors.schedule) {
        fieldErrors.schedule = violation.message
      }
    } else {
      unmatched.push(violation.message)
    }
  }

  return { fieldErrors, unmatched }
}
