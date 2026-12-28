import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { ApiRequestError, getErrorMessage } from '../../../shared/api/errors'
import type {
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
import { getResource } from '../../resources/api/resourcesApi'
import { getAvailability } from '../api/bookingsApi'
import { AvailabilitySlotGrid } from '../components/AvailabilitySlotGrid'
import { DateRangeForm } from '../components/DateRangeForm'
import '../bookings.css'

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

  const handleRangeChange = (range: DateRange) => {
    setDraftRange(range)
    setSelectedSlot(null)
  }

  const handleRangeSubmit = (range: DateRange) => {
    setDraftRange(range)
    setSelectedSlot(null)
    if (range.from === appliedRange.from && range.to === appliedRange.to) {
      reload()
    } else {
      setAppliedRange(range)
    }
  }

  const retryAvailability = () => {
    setSelectedSlot(null)
    reload()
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
            onSelectSlot={setSelectedSlot}
          />
          {selectedSlot ? (
            <p className="availability-selection" role="status">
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
          ) : null}
        </section>
      ) : null}
    </>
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
