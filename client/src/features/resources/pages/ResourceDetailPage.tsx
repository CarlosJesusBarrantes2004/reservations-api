import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { ApiRequestError, getErrorMessage } from '../../../shared/api/errors'
import type { ResourceResponse } from '../../../shared/api/types'
import { ConfirmDialog } from '../../../shared/components/ConfirmDialog'
import { FeedbackBanner } from '../../../shared/components/FeedbackBanner'
import {
  ErrorState,
  LoadingState,
  NotFoundState,
} from '../../../shared/components/StateFeedback'
import { StatusBadge } from '../../../shared/components/StatusBadge'
import { useApiQuery } from '../../../shared/hooks/useApiQuery'
import { formatDateTimeWithZone } from '../../../shared/utils/dateTime'
import {
  getResourceStatusLabel,
  getResourceTypeLabel,
} from '../../../shared/utils/labels'
import { deactivateResource, getResource } from '../api/resourcesApi'
import { ResourceSchedule } from '../components/ResourceSchedule'
import '../resources.css'

interface DeactivationError {
  message: string
  action: 'refresh' | 'retry'
}

export function ResourceDetailPage() {
  const { resourceId } = useParams<{ resourceId: string }>()
  const [resourceOverride, setResourceOverride] = useState<ResourceResponse | null>(
    null,
  )
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [deactivating, setDeactivating] = useState(false)
  const [deactivationError, setDeactivationError] =
    useState<DeactivationError | null>(null)
  const [deactivatedSuccessfully, setDeactivatedSuccessfully] = useState(false)

  const { data, error, loading, reload } = useApiQuery((signal) => {
    if (!resourceId) {
      return Promise.reject(
        new ApiRequestError({ status: 404, code: 'RESOURCE_NOT_FOUND' }),
      )
    }
    return getResource(resourceId, signal)
  }, [resourceId])

  const resource =
    resourceOverride && resourceOverride.id === data?.id ? resourceOverride : data

  const refreshResource = () => {
    setDeactivationError(null)
    setDeactivatedSuccessfully(false)
    setResourceOverride(null)
    reload()
  }

  const openDeactivationDialog = () => {
    setDeactivationError(null)
    setConfirmOpen(true)
  }

  const handleConfirmDeactivation = async () => {
    if (!resource || deactivating) {
      return
    }

    setDeactivating(true)
    try {
      const updated = await deactivateResource(resource.id)
      setResourceOverride(updated)
      setConfirmOpen(false)
      setDeactivationError(null)
      setDeactivatedSuccessfully(true)
    } catch (caught) {
      setConfirmOpen(false)
      setDeactivatedSuccessfully(false)
      if (caught instanceof ApiRequestError) {
        setDeactivationError({
          message: getErrorMessage(caught.code, caught.status, caught.message),
          action: caught.code === 'RESOURCE_HAS_FUTURE_BOOKINGS' ? 'refresh' : 'retry',
        })
      } else {
        setDeactivationError({
          message: getErrorMessage(
            null,
            null,
            caught instanceof Error ? caught.message : undefined,
          ),
          action: 'retry',
        })
      }
    } finally {
      setDeactivating(false)
    }
  }

  if (loading) {
    return (
      <section className="resource-detail-page">
        <LoadingState message="Cargando recurso…" />
      </section>
    )
  }

  if (error) {
    if (isResourceNotFound(error)) {
      return (
        <section className="resource-detail-page">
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
      <section className="resource-detail-page">
        <ErrorState
          title="No se pudo cargar el recurso"
          message={getLoadErrorMessage(error)}
          onRetry={reload}
        />
      </section>
    )
  }

  if (!resource) {
    return null
  }

  const capacityLabel = resource.capacity === 1 ? 'persona' : 'personas'
  const hasLocation = Boolean(resource.location?.trim())
  const hasDescription = Boolean(resource.description?.trim())

  return (
    <section className="resource-detail-page" aria-labelledby="resource-detail-title">
      <header className="resource-detail__header">
        <div className="resource-detail__heading">
          <p className="eyebrow">Detalle de recurso</p>
          <div className="resource-detail__title-row">
            <h1 id="resource-detail-title">{resource.name}</h1>
            <StatusBadge
              label={getResourceStatusLabel(resource.active)}
              tone={resource.active ? 'success' : 'neutral'}
              code={resource.active ? 'ACTIVE' : 'INACTIVE'}
            />
          </div>
        </div>
        <Link className="button button--secondary" to="/resources">
          Volver al listado
        </Link>
      </header>

      {deactivatedSuccessfully ? (
        <FeedbackBanner
          variant="success"
          title="Recurso desactivado"
          onDismiss={() => setDeactivatedSuccessfully(false)}
        >
          <p>El recurso se desactivó correctamente.</p>
        </FeedbackBanner>
      ) : null}

      {deactivationError ? (
        <FeedbackBanner variant="error" title="No se pudo desactivar el recurso">
          <p>{deactivationError.message}</p>
          {deactivationError.action === 'refresh' ? (
            <button
              type="button"
              className="button button--secondary"
              onClick={refreshResource}
            >
              Actualizar datos
            </button>
          ) : (
            <button
              type="button"
              className="button button--secondary"
              onClick={openDeactivationDialog}
            >
              Reintentar
            </button>
          )}
        </FeedbackBanner>
      ) : null}

      {resource.active ? (
        <div className="resource-detail__actions">
          <Link
            className="button button--primary"
            to={`/resources/${resource.id}/availability`}
          >
            Ver disponibilidad
          </Link>
          <Link
            className="button button--secondary"
            to={`/resources/${resource.id}/bookings`}
          >
            Ver reservas
          </Link>
          <button
            type="button"
            className="button button--danger"
            onClick={openDeactivationDialog}
          >
            Desactivar recurso
          </button>
        </div>
      ) : (
        <div className="resource-detail__inactive">
          <p className="resource-detail__inactive-notice">
            Este recurso está inactivo y no admite nuevas reservas.
          </p>
          <Link
            className="button button--secondary"
            to={`/resources/${resource.id}/bookings`}
          >
            Ver reservas
          </Link>
        </div>
      )}

      <div className="resource-detail__layout">
        <section
          className="resource-detail__panel"
          aria-labelledby="resource-info-title"
        >
          <h2 id="resource-info-title">Información del recurso</h2>
          <dl className="resource-detail__details">
            <div className="resource-detail__detail">
              <dt>Tipo</dt>
              <dd>{getResourceTypeLabel(resource.type)}</dd>
            </div>
            <div className="resource-detail__detail">
              <dt>Capacidad</dt>
              <dd>
                {resource.capacity} {capacityLabel}
              </dd>
            </div>
            {hasLocation ? (
              <div className="resource-detail__detail">
                <dt>Ubicación</dt>
                <dd>{resource.location}</dd>
              </div>
            ) : null}
            {hasDescription ? (
              <div className="resource-detail__detail">
                <dt>Descripción</dt>
                <dd>{resource.description}</dd>
              </div>
            ) : null}
            <div className="resource-detail__detail">
              <dt>Zona horaria</dt>
              <dd>{resource.timezone}</dd>
            </div>
            <div className="resource-detail__detail">
              <dt>Duración del turno</dt>
              <dd>{resource.slotDurationMinutes} minutos</dd>
            </div>
            <div className="resource-detail__detail">
              <dt>Margen entre turnos</dt>
              <dd>{resource.bufferMinutes} minutos</dd>
            </div>
            <div className="resource-detail__detail">
              <dt>Creado</dt>
              <dd>{formatDateTimeWithZone(resource.createdAt, resource.timezone)}</dd>
            </div>
            <div className="resource-detail__detail">
              <dt>Última actualización</dt>
              <dd>{formatDateTimeWithZone(resource.updatedAt, resource.timezone)}</dd>
            </div>
            {resource.activatedAt ? (
              <div className="resource-detail__detail">
                <dt>Activado</dt>
                <dd>
                  {formatDateTimeWithZone(resource.activatedAt, resource.timezone)}
                </dd>
              </div>
            ) : null}
            {resource.deactivatedAt ? (
              <div className="resource-detail__detail">
                <dt>Desactivado</dt>
                <dd>
                  {formatDateTimeWithZone(resource.deactivatedAt, resource.timezone)}
                </dd>
              </div>
            ) : null}
          </dl>
        </section>

        <ResourceSchedule schedule={resource.schedule} timezone={resource.timezone} />
      </div>

      <ConfirmDialog
        open={confirmOpen}
        title="¿Desactivar recurso?"
        description="El recurso dejará de estar disponible para nuevas reservas. Esta acción no elimina el recurso ni sus reservas existentes."
        confirmLabel="Desactivar recurso"
        busy={deactivating}
        onConfirm={() => {
          void handleConfirmDeactivation()
        }}
        onCancel={() => setConfirmOpen(false)}
      />
    </section>
  )
}

function isResourceNotFound(error: Error): boolean {
  return (
    error instanceof ApiRequestError &&
    (error.status === 404 ||
      error.code === 'RESOURCE_NOT_FOUND' ||
      error.code === 'NOT_FOUND')
  )
}

function getLoadErrorMessage(error: Error): string {
  if (error instanceof ApiRequestError) {
    return getErrorMessage(error.code, error.status, error.message)
  }
  return getErrorMessage(null, null, error.message)
}
