import { act, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiRequestError } from '../../../shared/api/errors'
import type { ResourceSummaryResponse } from '../../../shared/api/types'
import {
  createResourceSummary,
  OTHER_RESOURCE_ID,
  RESOURCE_ID,
} from '../../../test/fixtures'
import { renderApp } from '../../../test/renderApp'
import { listResources } from '../api/resourcesApi'
import { ResourcesListPage } from './ResourcesListPage'

vi.mock('../api/resourcesApi', () => ({
  listResources: vi.fn(),
}))

const listResourcesMock = vi.mocked(listResources)

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason?: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

function renderResourcesPage() {
  return renderApp(<ResourcesListPage />, {
    initialEntries: ['/resources'],
    path: '/resources',
  })
}

describe('ResourcesListPage', () => {
  beforeEach(() => {
    listResourcesMock.mockReset()
  })

  it('muestra carga y luego las tarjetas de recursos activos por defecto', async () => {
    const request = deferred<ResourceSummaryResponse[]>()
    listResourcesMock.mockReturnValue(request.promise)

    renderResourcesPage()

    expect(screen.getByRole('radio', { name: 'Activos' })).toBeChecked()
    expect(screen.getByRole('status')).toHaveTextContent('Cargando recursos…')
    expect(listResourcesMock).toHaveBeenCalledTimes(1)
    const [includeInactive, signal] = listResourcesMock.mock.calls[0]
    expect(includeInactive).toBe(false)
    expect(signal).toBeInstanceOf(AbortSignal)
    expect(signal?.aborted).toBe(false)
    expect(screen.queryByRole('link', { name: /Ver detalle/ })).not.toBeInTheDocument()

    await act(async () => {
      request.resolve([createResourceSummary()])
    })

    expect(
      screen.getByRole('heading', { level: 2, name: 'Cancha Central' }),
    ).toBeInTheDocument()
    expect(screen.getByText('Cancha')).toBeInTheDocument()
    expect(screen.getByText('10 personas')).toBeInTheDocument()
    expect(screen.getByText('Activo')).toHaveClass(
      'status-badge',
      'status-badge--success',
    )
    expect(
      screen.getByRole('link', { name: 'Ver detalle de Cancha Central' }),
    ).toHaveAttribute('href', `/resources/${RESOURCE_ID}`)
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('cambia entre activos, inactivos y todos con includeInactive y filtrado de presentación', async () => {
    const active = createResourceSummary({
      id: RESOURCE_ID,
      name: 'Cancha Central',
      active: true,
    })
    const inactive = createResourceSummary({
      id: OTHER_RESOURCE_ID,
      name: 'Taller Sur',
      type: 'WORKSHOP',
      active: false,
    })
    listResourcesMock
      .mockResolvedValueOnce([active])
      .mockResolvedValueOnce([active, inactive])
      .mockResolvedValueOnce([active])
    const user = userEvent.setup()

    renderResourcesPage()
    expect(await screen.findByText('Cancha Central')).toBeInTheDocument()
    expect(listResourcesMock).toHaveBeenNthCalledWith(1, false, expect.any(AbortSignal))

    await user.click(screen.getByRole('radio', { name: 'Inactivos' }))

    await waitFor(() => expect(screen.getByText('Taller Sur')).toBeInTheDocument())
    expect(listResourcesMock).toHaveBeenCalledTimes(2)
    expect(listResourcesMock).toHaveBeenNthCalledWith(2, true, expect.any(AbortSignal))
    expect(screen.queryByText('Cancha Central')).not.toBeInTheDocument()
    expect(screen.getByText('Inactivo')).toHaveClass(
      'status-badge',
      'status-badge--neutral',
    )
    expect(
      screen.getByRole('heading', { level: 2, name: 'Taller Sur' }).closest('article'),
    ).toHaveClass('resource-card--inactive')

    await user.click(screen.getByRole('radio', { name: 'Todos' }))

    expect(screen.getByText('Cancha Central')).toBeInTheDocument()
    expect(screen.getByText('Taller Sur')).toBeInTheDocument()
    expect(listResourcesMock).toHaveBeenCalledTimes(2)

    await user.click(screen.getByRole('radio', { name: 'Activos' }))

    await waitFor(() => expect(screen.queryByText('Taller Sur')).not.toBeInTheDocument())
    expect(listResourcesMock).toHaveBeenCalledTimes(3)
    expect(listResourcesMock).toHaveBeenNthCalledWith(3, false, expect.any(AbortSignal))
    expect(screen.getByText('Cancha Central')).toBeInTheDocument()
  })

  it('muestra un estado vacío con acción para crear un recurso', async () => {
    listResourcesMock.mockResolvedValue([])

    renderResourcesPage()

    expect(
      await screen.findByRole('heading', {
        level: 2,
        name: 'No hay recursos para mostrar',
      }),
    ).toBeInTheDocument()
    expect(screen.getByText('No hay recursos activos registrados.')).toBeInTheDocument()
    expect(
      screen.getByRole('link', { name: 'Crear primer recurso' }),
    ).toHaveAttribute('href', '/resources/new')
  })

  it('muestra estado vacío para inactivos si la API solo devuelve activos', async () => {
    listResourcesMock.mockResolvedValue([createResourceSummary()])
    const user = userEvent.setup()

    renderResourcesPage()
    expect(await screen.findByText('Cancha Central')).toBeInTheDocument()

    await user.click(screen.getByRole('radio', { name: 'Inactivos' }))

    expect(
      await screen.findByRole('heading', {
        level: 2,
        name: 'No hay recursos para mostrar',
      }),
    ).toBeInTheDocument()
    expect(screen.getByText('No hay recursos inactivos para mostrar.')).toBeInTheDocument()
    expect(screen.queryByText('Cancha Central')).not.toBeInTheDocument()
  })

  it('muestra un error comprensible y reintenta la carga', async () => {
    listResourcesMock
      .mockRejectedValueOnce(
        new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }),
      )
      .mockResolvedValueOnce([createResourceSummary()])
    const user = userEvent.setup()

    renderResourcesPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudieron cargar los recursos')
    expect(
      screen.getByText(
        'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
      ),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(
      await screen.findByRole('heading', { level: 2, name: 'Cancha Central' }),
    ).toBeInTheDocument()
    expect(listResourcesMock).toHaveBeenCalledTimes(2)
    expect(listResourcesMock).toHaveBeenNthCalledWith(2, false, expect.any(AbortSignal))
  })

  it('descarta la respuesta del filtro anterior al cambiar de filtro', async () => {
    const activeRequest = deferred<ResourceSummaryResponse[]>()
    const inactiveRequest = deferred<ResourceSummaryResponse[]>()
    listResourcesMock
      .mockReturnValueOnce(activeRequest.promise)
      .mockReturnValueOnce(inactiveRequest.promise)
    const user = userEvent.setup()

    renderResourcesPage()

    expect(screen.getByRole('status')).toHaveTextContent('Cargando recursos…')
    const activeSignal = listResourcesMock.mock.calls[0][1]

    await user.click(screen.getByRole('radio', { name: 'Inactivos' }))

    expect(screen.getByRole('status')).toHaveTextContent('Cargando recursos…')
    expect(activeSignal?.aborted).toBe(true)
    expect(listResourcesMock).toHaveBeenCalledTimes(2)
    const inactiveSignal = listResourcesMock.mock.calls[1][1]
    expect(inactiveSignal?.aborted).toBe(false)

    await act(async () => {
      inactiveRequest.resolve([
        createResourceSummary({
          id: OTHER_RESOURCE_ID,
          name: 'Taller Sur',
          active: false,
        }),
      ])
    })
    expect(screen.getByText('Taller Sur')).toBeInTheDocument()

    await act(async () => {
      activeRequest.resolve([createResourceSummary({ name: 'Cancha Central' })])
    })

    expect(screen.queryByText('Cancha Central')).not.toBeInTheDocument()
    expect(screen.getByText('Taller Sur')).toBeInTheDocument()
  })
})
