import { useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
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
import {
  EmptyState,
  ErrorState,
  LoadingState,
  NotFoundState,
} from '../../../shared/components/StateFeedback'
import { useApiQuery } from '../../../shared/hooks/useApiQuery'
import {
  formatLocalDateKey,
  formatTimeRange,
  getDefaultDateRange,
  type DateRange,
} from '../../../shared/utils/dateTime'
import { getBookingStatusLabel } from '../../../shared/utils/labels'
import { getResource } from '../../resources/api/resourcesApi'
import { createBooking, getAvailability } from '../api/bookingsApi'
import { AvailabilitySlotGrid } from '../components/AvailabilitySlotGrid'
import {
  BookingCreateForm,
  type BookingFormErrors,
  type BookingFormValues,
} from '../components/BookingCreateForm'
import { BookingCountdown } from '../components/BookingCountdown'
import { ConflictNotice } from '../components/ConflictNotice'
import { DateRangeForm } from '../components/DateRangeForm'
import '../bookings.css'

const BOOKING_FORM_FIELDS: readonly (keyof BookingFormValues)[] = [
  'clientName',
  'email',
  'phone',
  'note',
]

interface BookingClientData {
  clientName: string
  email: string
  phone: string | null
  note: string | null
}

interface BookingFormValidationResult {
  errors: BookingFormErrors
  data: BookingClientData | null
}

function createInitialBookingFormValues(): BookingFormValues {
  return {
    clientName: '',
    email: '',
    phone: '',
    note: '',
  }
}

function validateBookingForm(
  values: BookingFormValues,
): BookingFormValidationResult {
  const errors: BookingFormErrors = {}
  const clientName = values.clientName.trim()
  const email = values.email.trim()
  const phone = values.phone.trim()
  const note = values.note.trim()

  if (!clientName) {
    errors.clientName = 'El nombre es obligatorio.'
  } else if (clientName.length > 100) {
    errors.clientName = 'El nombre no puede superar los 100 caracteres.'
  }

  if (!email) {
    errors.email = 'El email es obligatorio.'
  } else if (email.length > 150) {
    errors.email = 'El email no puede superar los 150 caracteres.'
  } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    errors.email = 'El email no tiene un formato válido.'
  }

  if (phone.length > 30) {
    errors.phone = 'El teléfono no puede superar los 30 caracteres.'
  }

  if (note.length > 500) {
    errors.note = 'La nota no puede superar los 500 caracteres.'
  }

  if (Object.keys(errors).length > 0) {
    return { errors, data: null }
  }

  return {
    errors,
    data: {
      clientName,
      email,
      phone: phone || null,
      note: note || null,
    },
  }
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

type CreationFeedback =
  | { kind: 'conflict'; error: ApiRequestError }
  | { kind: 'error'; title: string; message: string }

export function ResourceAvailabilityPage() {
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
      <section className="availability-page">
        <LoadingState message="Cargando recurso…" />
      </section>
    )
  }

  if (error) {
    if (isNotFound(error)) {
      return (
        <section className="availability-page">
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
      <section className="availability-page">
        <ErrorState
          title="No se pudo cargar el recurso"
          message={getErrorMessage(
            error instanceof ApiRequestError ? error.code : null,
            error instanceof ApiRequestError ? error.status : null,
            error.message,
          )}
          onRetry={reload}
        />
      </section>
    )
  }

  if (!resource) {
    return null
  }

  return (
    <section
      className="availability-page"
      aria-labelledby="availability-title"
    >
      <header className="availability-page__header">
        <div className="availability-page__heading">
          <p className="eyebrow">Disponibilidad</p>
          <h1 id="availability-title">Disponibilidad de {resource.name}</h1>
          <p className="availability-page__timezone">
            Zona horaria del recurso: <strong>{resource.timezone}</strong>
          </p>
        </div>
        <Link className="button button--secondary" to={`/resources/${resource.id}`}>
          Volver al recurso
        </Link>
      </header>

      {resource.active ? (
        <ResourceAvailabilityContent
          key={resource.id}
          resource={resource}
          onRefreshResource={reload}
        />
      ) : (
        <FeedbackBanner variant="error" title="Recurso inactivo">
          <p>El recurso está inactivo y no admite nuevas reservas.</p>
        </FeedbackBanner>
      )}
    </section>
  )
}

interface ResourceAvailabilityContentProps {
  resource: ResourceResponse
  onRefreshResource: () => void
}

function ResourceAvailabilityContent({
  resource,
  onRefreshResource,
}: ResourceAvailabilityContentProps) {
  const [initialRange] = useState<DateRange>(() =>
    getDefaultDateRange(resource.timezone),
  )
  const [draftRange, setDraftRange] = useState<DateRange>(initialRange)
  const [appliedRange, setAppliedRange] = useState<DateRange>(initialRange)
  const [selectedSlot, setSelectedSlot] =
    useState<SlotAvailabilityResponse | null>(null)
  const [showBookingForm, setShowBookingForm] = useState(false)
  const [bookingValues, setBookingValues] = useState<BookingFormValues>(() =>
    createInitialBookingFormValues(),
  )
  const [bookingErrors, setBookingErrors] = useState<BookingFormErrors>({})
  const [creationFeedback, setCreationFeedback] =
    useState<CreationFeedback | null>(null)
  const [createdBooking, setCreatedBooking] =
    useState<BookingResponse | null>(null)
  const [bookingExpired, setBookingExpired] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const submittingRef = useRef(false)

  const { data, error, loading, reload } = useApiQuery(
    (signal) =>
      getAvailability(
        resource.id,
        appliedRange.from,
        appliedRange.to,
        signal,
      ),
    [resource.id, appliedRange.from, appliedRange.to],
  )

  const resetBookingSelection = () => {
    setSelectedSlot(null)
    setShowBookingForm(false)
    setBookingErrors({})
    setCreationFeedback(null)
  }

  const handleRangeChange = (range: DateRange) => {
    setDraftRange(range)
    resetBookingSelection()
  }

  const handleRangeSubmit = (range: DateRange) => {
    setDraftRange(range)
    resetBookingSelection()
    setCreatedBooking(null)
    setBookingExpired(false)
    if (range.from === appliedRange.from && range.to === appliedRange.to) {
      reload()
    } else {
      setAppliedRange(range)
    }
  }

  const retryAvailability = () => {
    resetBookingSelection()
    reload()
  }

  const handleSelectSlot = (slot: SlotAvailabilityResponse) => {
    setSelectedSlot(slot)
    setBookingErrors({})
    setCreationFeedback(null)
  }

  const handleOpenBookingForm = () => {
    if (!selectedSlot) {
      return
    }
    setBookingErrors({})
    setCreationFeedback(null)
    setShowBookingForm(true)
  }

  const handleBookingValuesChange = (nextValues: BookingFormValues) => {
    setBookingValues(nextValues)
    setBookingErrors({})
    setCreationFeedback((current) => (current?.kind === 'error' ? null : current))
  }

  const handleRefreshAvailability = () => {
    reload()
  }

  const handleSelectSuggestedSlot = () => {
    if (!creationFeedback || creationFeedback.kind !== 'conflict') {
      return
    }
    const suggestedSlot = creationFeedback.error.suggestedSlot
    if (!suggestedSlot) {
      return
    }
    setSelectedSlot({
      startAt: suggestedSlot.startAt,
      endAt: suggestedSlot.endAt,
      available: true,
    })
    setBookingErrors({})
    setCreationFeedback(null)
    setShowBookingForm(true)
  }

  const handleCreateBooking = async () => {
    if (submittingRef.current || !selectedSlot) {
      return
    }

    const validation = validateBookingForm(bookingValues)
    if (!validation.data) {
      setBookingErrors(validation.errors)
      setCreationFeedback({
        kind: 'error',
        title: 'No se pudo crear la reserva',
        message: 'Revisa los campos marcados antes de continuar.',
      })
      return
    }

    setBookingErrors({})
    setCreationFeedback(null)
    submittingRef.current = true
    setSubmitting(true)

    try {
      const created = await createBooking({
        resourceId: resource.id,
        startAt: selectedSlot.startAt,
        clientName: validation.data.clientName,
        email: validation.data.email,
        phone: validation.data.phone,
        note: validation.data.note,
      })
      setCreatedBooking(created)
      setBookingExpired(false)
      setSelectedSlot(null)
      setShowBookingForm(false)
      setCreationFeedback(null)
      setBookingErrors({})
    } catch (caught) {
      if (!(caught instanceof ApiRequestError)) {
        setBookingErrors({})
        setCreationFeedback({
          kind: 'error',
          title: 'No se pudo confirmar el resultado',
          message: getErrorMessage(null, null),
        })
        return
      }

      if (caught.status === 400) {
        const fieldErrors = fieldErrorMap(caught.errors)
        const nextErrors: BookingFormErrors = {}
        for (const field of BOOKING_FORM_FIELDS) {
          const fieldMessage = fieldErrors[field]
          if (fieldMessage) {
            nextErrors[field] = fieldMessage
          }
        }
        setBookingErrors(nextErrors)
        const unmatched = unmatchedFieldErrors(caught.errors, BOOKING_FORM_FIELDS)
        const baseMessage =
          caught.message || getErrorMessage(caught.code, caught.status)
        setCreationFeedback({
          kind: 'error',
          title: 'No se pudo crear la reserva',
          message: [baseMessage, ...unmatched.map((item) => item.message)].join(
            ' ',
          ),
        })
        return
      }

      if (caught.status === 409) {
        setBookingErrors({})
        setCreationFeedback({ kind: 'conflict', error: caught })
        return
      }

      if (caught.isNetworkError || caught.isServerError) {
        setBookingErrors({})
        setCreationFeedback({
          kind: 'error',
          title: 'No se pudo confirmar el resultado',
          message:
            caught.message ||
            getErrorMessage(caught.code, caught.status),
        })
        return
      }

      setBookingErrors({})
      setCreationFeedback({
        kind: 'error',
        title: 'No se pudo crear la reserva',
        message:
          caught.message || getErrorMessage(caught.code, caught.status),
      })
    } finally {
      submittingRef.current = false
      setSubmitting(false)
    }
  }

  return (
    <>
      <section
        className="availability-panel"
        aria-labelledby="availability-range-title"
      >
        <h2 id="availability-range-title">Consultar disponibilidad</h2>
        <p className="availability-panel__hint">
          Selecciona el rango de fechas. Los turnos se muestran en la zona
          horaria local del recurso ({resource.timezone}).
        </p>
        <DateRangeForm
          idPrefix="availability"
          from={draftRange.from}
          to={draftRange.to}
          onChange={handleRangeChange}
          onSubmit={handleRangeSubmit}
        />
      </section>

      {createdBooking ? (
        <BookingConfirmation
          booking={createdBooking}
          resource={resource}
          expired={bookingExpired}
          onExpiredChange={setBookingExpired}
        />
      ) : (
        <>
          {loading ? (
            <LoadingState message="Consultando disponibilidad…" />
          ) : error ? (
            <AvailabilityError
              error={error}
              onRefreshResource={onRefreshResource}
              onRetry={retryAvailability}
            />
          ) : data && data.slots.length === 0 ? (
            <EmptyState
              title="Sin turnos disponibles"
              message="No hay turnos disponibles para el rango seleccionado. Prueba con otro rango de fechas."
            />
          ) : data ? (
            <section
              className="availability-panel"
              aria-labelledby="availability-results-title"
            >
              <div className="availability-results__header">
                <h2 id="availability-results-title">Turnos disponibles</h2>
                <p className="availability-results__range">
                  Rango consultado: {formatDateLabel(appliedRange.from)} al{' '}
                  {formatDateLabel(appliedRange.to)}
                </p>
              </div>
              <AvailabilitySlotGrid
                slots={data.slots}
                timezone={resource.timezone}
                selectedSlot={selectedSlot}
                onSelectSlot={handleSelectSlot}
              />
            </section>
          ) : null}

          {selectedSlot && showBookingForm ? (
            <>
              {creationFeedback?.kind === 'conflict' ? (
                <ConflictNotice
                  error={creationFeedback.error}
                  timezone={resource.timezone}
                  onSelectSuggestedSlot={
                    creationFeedback.error.suggestedSlot
                      ? handleSelectSuggestedSlot
                      : undefined
                  }
                  onRefreshAvailability={handleRefreshAvailability}
                  onRefreshResource={onRefreshResource}
                />
              ) : creationFeedback?.kind === 'error' ? (
                <FeedbackBanner variant="error" title={creationFeedback.title}>
                  <p>{creationFeedback.message}</p>
                </FeedbackBanner>
              ) : null}
              <BookingCreateForm
                resourceName={resource.name}
                timezone={resource.timezone}
                slot={selectedSlot}
                values={bookingValues}
                errors={bookingErrors}
                submitting={submitting}
                onChange={handleBookingValuesChange}
                onSubmit={() => {
                  void handleCreateBooking()
                }}
              />
            </>
          ) : selectedSlot ? (
            <div className="availability-selection">
              <p role="status">
                Turno seleccionado:{' '}
                <strong>
                  {formatDateLabel(
                    formatLocalDateKey(selectedSlot.startAt, resource.timezone),
                  )}{' '}
                  {formatTimeRange(
                    selectedSlot.startAt,
                    selectedSlot.endAt,
                    resource.timezone,
                  )}
                </strong>{' '}
                ({resource.timezone})
              </p>
              <button
                type="button"
                className="button button--primary"
                onClick={handleOpenBookingForm}
              >
                Reservar turno
              </button>
            </div>
          ) : null}
        </>
      )}
    </>
  )
}

interface BookingConfirmationProps {
  booking: BookingResponse
  resource: ResourceResponse
  expired: boolean
  onExpiredChange: (expired: boolean) => void
}

function BookingConfirmation({
  booking,
  resource,
  expired,
  onExpiredChange,
}: BookingConfirmationProps) {
  return (
    <section
      className="booking-confirmation"
      aria-labelledby="booking-confirmation-title"
    >
      {expired ? (
        <FeedbackBanner variant="info" title="El bloqueo temporal ha vencido">
          <p>La reserva ya no está garantizada; consulta su estado real.</p>
        </FeedbackBanner>
      ) : (
        <FeedbackBanner variant="success" title="Reserva temporal creada">
          <p>La reserva se creó correctamente y queda pendiente de confirmación.</p>
        </FeedbackBanner>
      )}

      <div className="availability-panel">
        <h2 id="booking-confirmation-title">Reserva temporal</h2>
        <dl className="booking-confirmation__details">
          <div>
            <dt>Identificador</dt>
            <dd>
              <code>{booking.id}</code>
            </dd>
          </div>
          <div>
            <dt>Estado</dt>
            <dd>
              <span className="status-badge status-badge--warning">
                {getBookingStatusLabel(booking.status)}
              </span>
            </dd>
          </div>
          <div>
            <dt>Recurso</dt>
            <dd>{resource.name}</dd>
          </div>
          <div>
            <dt>Turno</dt>
            <dd>{formatBookingSlotLabel(booking, resource.timezone)}</dd>
          </div>
        </dl>
        <BookingCountdown
          expiresAt={booking.expiresAt}
          timezone={resource.timezone}
          onExpiredChange={onExpiredChange}
        />
      </div>
    </section>
  )
}

interface AvailabilityErrorProps {
  error: Error
  onRefreshResource: () => void
  onRetry: () => void
}

function AvailabilityError({
  error,
  onRefreshResource,
  onRetry,
}: AvailabilityErrorProps) {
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

  const message = getErrorMessage(
    error instanceof ApiRequestError ? error.code : null,
    error instanceof ApiRequestError ? error.status : null,
    error.message,
  )

  if (error instanceof ApiRequestError && error.status === 400) {
    return <ErrorState title="Rango de fechas no válido" message={message} />
  }

  if (
    error instanceof ApiRequestError &&
    error.status === 409 &&
    error.code === 'RESOURCE_INACTIVE'
  ) {
    return (
      <ErrorState
        title="Recurso inactivo"
        message={message}
        onRetry={onRefreshResource}
        retryLabel="Actualizar recurso"
      />
    )
  }

  return (
    <ErrorState
      title="No se pudo consultar la disponibilidad"
      message={message}
      onRetry={onRetry}
    />
  )
}

function isNotFound(error: Error): boolean {
  return (
    error instanceof ApiRequestError &&
    (error.status === 404 ||
      error.code === 'RESOURCE_NOT_FOUND' ||
      error.code === 'NOT_FOUND')
  )
}

function formatDateLabel(dateKey: string): string {
  const [year, month, day] = dateKey.split('-')
  return year && month && day ? `${day}/${month}/${year}` : dateKey
}
