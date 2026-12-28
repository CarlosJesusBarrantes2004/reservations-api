import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiRequestError } from '../../../shared/api/errors'
import type { ResourceResponse } from '../../../shared/api/types'
import { createResource, RESOURCE_ID } from '../../../test/fixtures'
import { renderApp } from '../../../test/renderApp'
import { deactivateResource, getResource } from '../api/resourcesApi'
import { ResourceDetailPage } from './ResourceDetailPage'

vi.mock('../api/resourcesApi', () => ({
  getResource: vi.fn(),
  deactivateResource: vi.fn(),
}))

const getResourceMock = vi.mocked(getResource)
const deactivateResourceMock = vi.mocked(deactivateResource)

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason?: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

function renderDetailPage() {
  return renderApp(<ResourceDetailPage />, {
    initialEntries: [`/resources/${RESOURCE_ID}`],
    path: '/resources/:resourceId',
  })
}

describe('ResourceDetailPage', () => {
  beforeEach(() => {
    getResourceMock.mockReset()
    deactivateResourceMock.mockReset()
  })

  it('muestra carga y luego el detalle completo con horario semanal y zona horaria', async () => {
    const request = deferred<ResourceResponse>()
    getResourceMock.mockReturnValue(request.promise)
    const resource = createResource({
      updatedAt: '2026-12-02T10:30:00Z',
      schedule: [
        { dayOfWeek: 'MONDAY', openingTime: '09:00:00', closingTime: '18:00:00' },
        { dayOfWeek: 'WEDNESDAY', openingTime: '10:00', closingTime: '14:00' },
      ],
    })

    renderDetailPage()

    expect(screen.getByRole('status')).toHaveTextContent('Cargando recurso…')
    expect(getResourceMock).toHaveBeenCalledTimes(1)
    const [resourceId, signal] = getResourceMock.mock.calls[0]
    expect(resourceId).toBe(RESOURCE_ID)
    expect(signal).toBeInstanceOf(AbortSignal)
    expect(signal?.aborted).toBe(false)
    expect(screen.queryByRole('heading', { level: 1 })).not.toBeInTheDocument()

    await act(async () => {
      request.resolve(resource)
    })

    expect(
      screen.getByRole('heading', { level: 1, name: 'Cancha Central' }),
    ).toBeInTheDocument()
    expect(screen.getByText('Activo')).toHaveClass(
      'status-badge',
      'status-badge--success',
    )
    expect(screen.getByText('Cancha')).toBeInTheDocument()
    expect(screen.getByText('10 personas')).toBeInTheDocument()
    expect(screen.getByText('Sector Norte')).toBeInTheDocument()
    expect(screen.getByText('Cancha techada con iluminación.')).toBeInTheDocument()
    expect(screen.getByText('60 minutos')).toBeInTheDocument()
    expect(screen.getByText('15 minutos')).toBeInTheDocument()
    expect(screen.getByText('01/12/2026 09:00 (Europe/Madrid)')).toBeInTheDocument()
    expect(screen.getByText('02/12/2026 11:30 (Europe/Madrid)')).toBeInTheDocument()
    expect(screen.getAllByText('Europe/Madrid').length).toBeGreaterThanOrEqual(2)

    const schedule = screen.getByRole('region', { name: 'Horario semanal' })
    expect(within(schedule).getByText('Europe/Madrid')).toBeInTheDocument()
    const mondayRow = within(schedule).getByText('Lunes').closest('tr')
    expect(mondayRow).toHaveTextContent('09:00–18:00')
    const tuesdayRow = within(schedule).getByText('Martes').closest('tr')
    expect(tuesdayRow).toHaveTextContent('Cerrado')
    const wednesdayRow = within(schedule).getByText('Miércoles').closest('tr')
    expect(wednesdayRow).toHaveTextContent('10:00–14:00')
    const sundayRow = within(schedule).getByText('Domingo').closest('tr')
    expect(sundayRow).toHaveTextContent('Cerrado')

    expect(
      screen.getByRole('link', { name: 'Ver disponibilidad' }),
    ).toHaveAttribute('href', `/resources/${RESOURCE_ID}/availability`)
    expect(screen.getByRole('link', { name: 'Ver reservas' })).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}/bookings`,
    )
    expect(
      screen.getByRole('button', { name: 'Desactivar recurso' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('indica el estado inactivo, omite datos opcionales ausentes y no ofrece reserva ni desactivación', async () => {
    getResourceMock.mockResolvedValue(
      createResource({
        active: false,
        location: null,
        description: null,
        deactivatedAt: '2027-01-05T12:00:00Z',
      }),
    )

    renderDetailPage()

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Cancha Central' }),
    ).toBeInTheDocument()
    expect(screen.getByText('Inactivo')).toHaveClass(
      'status-badge',
      'status-badge--neutral',
    )
    expect(
      screen.getByText('Este recurso está inactivo y no admite nuevas reservas.'),
    ).toBeInTheDocument()
    expect(screen.getByText('05/01/2027 13:00 (Europe/Madrid)')).toBeInTheDocument()
    expect(screen.queryByText('Ubicación')).not.toBeInTheDocument()
    expect(screen.queryByText('Descripción')).not.toBeInTheDocument()
    expect(
      screen.queryByRole('link', { name: 'Ver disponibilidad' }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Desactivar recurso' }),
    ).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver reservas' })).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}/bookings`,
    )
  })

  it('muestra recurso no encontrado ante 404 con acción para volver al listado', async () => {
    getResourceMock.mockRejectedValue(
      new ApiRequestError({ status: 404, code: 'RESOURCE_NOT_FOUND' }),
    )

    renderDetailPage()

    expect(
      await screen.findByRole('heading', { level: 2, name: 'Recurso no encontrado' }),
    ).toBeInTheDocument()
    expect(
      screen.getByText('El recurso solicitado no existe o ya no está disponible.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver al listado' })).toHaveAttribute(
      'href',
      '/resources',
    )
    expect(screen.queryByRole('heading', { level: 1 })).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Desactivar recurso' }),
    ).not.toBeInTheDocument()
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('muestra error de red y reintenta la carga del recurso', async () => {
    const retryRequest = deferred<ResourceResponse>()
    getResourceMock
      .mockRejectedValueOnce(new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }))
      .mockReturnValueOnce(retryRequest.promise)
    const user = userEvent.setup()

    renderDetailPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo cargar el recurso')
    expect(
      screen.getByText(
        'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
      ),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(screen.getByRole('status')).toHaveTextContent('Cargando recurso…')
    expect(getResourceMock).toHaveBeenCalledTimes(2)
    expect(getResourceMock).toHaveBeenNthCalledWith(2, RESOURCE_ID, expect.any(AbortSignal))

    await act(async () => {
      retryRequest.resolve(createResource())
    })

    expect(
      screen.getByRole('heading', { level: 1, name: 'Cancha Central' }),
    ).toBeInTheDocument()
  })

  it('solicita confirmación antes de desactivar, evita duplicados y actualiza el estado al completar', async () => {
    const request = deferred<ResourceResponse>()
    getResourceMock.mockResolvedValue(createResource())
    deactivateResourceMock.mockReturnValue(request.promise)
    const user = userEvent.setup()

    renderDetailPage()

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Cancha Central' }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Desactivar recurso' }))

    let dialog = screen.getByRole('dialog', { name: '¿Desactivar recurso?' })
    expect(
      within(dialog).getByText(/dejará de estar disponible para nuevas reservas/),
    ).toBeInTheDocument()
    expect(deactivateResourceMock).not.toHaveBeenCalled()

    await user.click(within(dialog).getByRole('button', { name: 'Cancelar' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(deactivateResourceMock).not.toHaveBeenCalled()

    await user.click(screen.getByRole('button', { name: 'Desactivar recurso' }))
    dialog = screen.getByRole('dialog', { name: '¿Desactivar recurso?' })
    await user.click(within(dialog).getByRole('button', { name: 'Desactivar recurso' }))

    expect(deactivateResourceMock).toHaveBeenCalledTimes(1)
    expect(deactivateResourceMock).toHaveBeenCalledWith(RESOURCE_ID)
    expect(within(dialog).getByRole('button', { name: 'Procesando…' })).toBeDisabled()
    expect(within(dialog).getByRole('button', { name: 'Cancelar' })).toBeDisabled()

    const deactivated = createResource({
      active: false,
      deactivatedAt: '2027-01-05T12:00:00Z',
    })
    await act(async () => {
      request.resolve(deactivated)
    })

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByText('Inactivo')).toHaveClass(
      'status-badge',
      'status-badge--neutral',
    )
    expect(screen.getByRole('status')).toHaveTextContent('Recurso desactivado')
    expect(
      screen.getByText('El recurso se desactivó correctamente.'),
    ).toBeInTheDocument()
    expect(screen.getByText('05/01/2027 13:00 (Europe/Madrid)')).toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Desactivar recurso' }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByRole('link', { name: 'Ver disponibilidad' }),
    ).not.toBeInTheDocument()
    expect(deactivateResourceMock).toHaveBeenCalledTimes(1)
  })

  it('mantiene el recurso activo ante 409 de reservas futuras y permite actualizar los datos', async () => {
    getResourceMock.mockResolvedValue(createResource())
    deactivateResourceMock.mockRejectedValue(
      new ApiRequestError({
        status: 409,
        code: 'RESOURCE_HAS_FUTURE_BOOKINGS',
      }),
    )
    const user = userEvent.setup()

    renderDetailPage()
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Cancha Central' }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Desactivar recurso' }))
    await user.click(
      within(screen.getByRole('dialog')).getByRole('button', {
        name: 'Desactivar recurso',
      }),
    )

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo desactivar el recurso')
    expect(
      within(alert).getByText(
        'No se puede desactivar el recurso porque tiene reservas futuras pendientes o confirmadas.',
      ),
    ).toBeInTheDocument()
    expect(alert).not.toHaveTextContent('RESOURCE_HAS_FUTURE_BOOKINGS')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByText('Activo')).toHaveClass(
      'status-badge',
      'status-badge--success',
    )
    expect(
      screen.getByRole('button', { name: 'Desactivar recurso' }),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('status', { name: /Recurso desactivado/ }),
    ).not.toBeInTheDocument()

    await user.click(within(alert).getByRole('button', { name: 'Actualizar datos' }))

    await waitFor(() => expect(getResourceMock).toHaveBeenCalledTimes(2))
    expect(getResourceMock).toHaveBeenNthCalledWith(2, RESOURCE_ID, expect.any(AbortSignal))
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Cancha Central' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('informa error de red al desactivar sin asumir el estado inactivo y permite reintentar', async () => {
    getResourceMock.mockResolvedValue(createResource())
    deactivateResourceMock
      .mockRejectedValueOnce(new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }))
      .mockResolvedValueOnce(
        createResource({
          active: false,
          deactivatedAt: '2027-01-05T12:00:00Z',
        }),
      )
    const user = userEvent.setup()

    renderDetailPage()
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Cancha Central' }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Desactivar recurso' }))
    await user.click(
      within(screen.getByRole('dialog')).getByRole('button', {
        name: 'Desactivar recurso',
      }),
    )

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo desactivar el recurso')
    expect(
      within(alert).getByText(
        'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
      ),
    ).toBeInTheDocument()
    expect(screen.getByText('Activo')).toBeInTheDocument()
    expect(deactivateResourceMock).toHaveBeenCalledTimes(1)

    await user.click(within(alert).getByRole('button', { name: 'Reintentar' }))

    const dialog = screen.getByRole('dialog', { name: '¿Desactivar recurso?' })
    expect(deactivateResourceMock).toHaveBeenCalledTimes(1)

    await user.click(
      within(dialog).getByRole('button', { name: 'Desactivar recurso' }),
    )

    await waitFor(() => expect(deactivateResourceMock).toHaveBeenCalledTimes(2))
    expect(screen.getByText('Inactivo')).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Recurso desactivado')
  })
})
