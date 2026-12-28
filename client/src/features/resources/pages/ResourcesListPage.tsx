import { useState } from 'react'
import { Link } from 'react-router-dom'
import { ApiRequestError } from '../../../shared/api/errors'
import {
  EmptyState,
  ErrorState,
  LoadingState,
} from '../../../shared/components/StateFeedback'
import { useApiQuery } from '../../../shared/hooks/useApiQuery'
import { getErrorMessage } from '../../../shared/utils/labels'
import { listResources } from '../api/resourcesApi'
import { ResourceCard } from '../components/ResourceCard'
import '../resources.css'

type ResourceFilter = 'active' | 'inactive' | 'all'

const FILTER_OPTIONS: ReadonlyArray<{ value: ResourceFilter; label: string }> = [
  { value: 'active', label: 'Activos' },
  { value: 'inactive', label: 'Inactivos' },
  { value: 'all', label: 'Todos' },
]

const EMPTY_MESSAGES: Record<ResourceFilter, string> = {
  active: 'No hay recursos activos registrados.',
  inactive: 'No hay recursos inactivos para mostrar.',
  all: 'Todavía no hay recursos registrados.',
}

export function ResourcesListPage() {
  const [filter, setFilter] = useState<ResourceFilter>('active')
  const includeInactive = filter !== 'active'
  const { data, error, loading, reload } = useApiQuery(
    (signal) => listResources(includeInactive, signal),
    [includeInactive],
  )

  const resources =
    data === null
      ? []
      : filter === 'inactive'
        ? data.filter((resource) => !resource.active)
        : data

  return (
    <section className="resources-page" aria-labelledby="resources-title">
      <header className="resources-page__header">
        <div>
          <p className="eyebrow">Recursos reservables</p>
          <h1 id="resources-title">Recursos</h1>
          <p className="resources-page__lead">
            Consulta los recursos disponibles, su estado y accede a su detalle.
          </p>
        </div>
        <Link className="button button--primary" to="/resources/new">
          Crear recurso
        </Link>
      </header>

      <fieldset className="resource-filter">
        <legend>Filtrar por estado</legend>
        <div className="resource-filter__options">
          {FILTER_OPTIONS.map((option) => (
            <label
              key={option.value}
              className={`resource-filter__option${
                filter === option.value ? ' resource-filter__option--selected' : ''
              }`}
            >
              <input
                type="radio"
                name="resource-status-filter"
                value={option.value}
                checked={filter === option.value}
                onChange={() => setFilter(option.value)}
              />
              <span>{option.label}</span>
            </label>
          ))}
        </div>
      </fieldset>

      {loading ? (
        <LoadingState message="Cargando recursos…" />
      ) : error ? (
        <ErrorState
          title="No se pudieron cargar los recursos"
          message={getListErrorMessage(error)}
          onRetry={reload}
        />
      ) : resources.length === 0 ? (
        <EmptyState
          title="No hay recursos para mostrar"
          message={EMPTY_MESSAGES[filter]}
          action={
            <Link className="button button--primary" to="/resources/new">
              Crear primer recurso
            </Link>
          }
        />
      ) : (
        <div className="resource-grid">
          {resources.map((resource) => (
            <ResourceCard key={resource.id} resource={resource} />
          ))}
        </div>
      )}
    </section>
  )
}

function getListErrorMessage(error: Error): string {
  if (error instanceof ApiRequestError) {
    return getErrorMessage(error.code, error.status)
  }
  return getErrorMessage(null, null, error.message)
}
