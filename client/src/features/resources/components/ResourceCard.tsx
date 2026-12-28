import { Link } from 'react-router-dom'
import type { ResourceSummaryResponse } from '../../../shared/api/types'
import { StatusBadge } from '../../../shared/components/StatusBadge'
import {
  getResourceStatusLabel,
  getResourceTypeLabel,
} from '../../../shared/utils/labels'

export interface ResourceCardProps {
  resource: ResourceSummaryResponse
}

export function ResourceCard({ resource }: ResourceCardProps) {
  const headingId = `resource-card-${resource.id}-name`
  const capacityLabel = resource.capacity === 1 ? 'persona' : 'personas'

  return (
    <article
      className={`resource-card${resource.active ? '' : ' resource-card--inactive'}`}
      aria-labelledby={headingId}
      data-active={resource.active}
    >
      <div className="resource-card__header">
        <h2 id={headingId} className="resource-card__name">
          {resource.name}
        </h2>
        <StatusBadge
          label={getResourceStatusLabel(resource.active)}
          tone={resource.active ? 'success' : 'neutral'}
          code={resource.active ? 'ACTIVE' : 'INACTIVE'}
        />
      </div>
      <dl className="resource-card__details">
        <div className="resource-card__detail">
          <dt>Tipo</dt>
          <dd>{getResourceTypeLabel(resource.type)}</dd>
        </div>
        <div className="resource-card__detail">
          <dt>Capacidad</dt>
          <dd>
            {resource.capacity} {capacityLabel}
          </dd>
        </div>
      </dl>
      {resource.active ? null : (
        <p className="resource-card__notice">No disponible para nuevas reservas.</p>
      )}
      <div className="resource-card__actions">
        <Link
          className="button button--secondary"
          to={`/resources/${resource.id}`}
          aria-label={`Ver detalle de ${resource.name}`}
        >
          Ver detalle
        </Link>
      </div>
    </article>
  )
}
