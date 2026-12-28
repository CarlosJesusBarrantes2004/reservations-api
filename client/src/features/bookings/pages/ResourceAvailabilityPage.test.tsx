import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiRequestError } from '../../../shared/api/errors'
import type {
  AvailabilityResponse,
  ResourceResponse,
  SlotAvailabilityResponse,
} from '../../../shared/api/types'
import {
  createAvailability,
  createResource,
  createSlotAvailability,
  RESOURCE_ID,
} from '../../../test/fixtures'
import { renderApp } from '../../../test/renderApp'
import { getResource } from '../../resources/api/resourcesApi'
import { getAvailability } from '../api/bookingsApi'
import { ResourceAvailabilityPage } from './ResourceAvailabilityPage'

vi.mock('../api/bookingsApi', () => ({
  getAvailability: vi.fn(),
}))

vi.mock('../../resources/api/resourcesApi', () => ({
  getResource: vi.fn(),
}))

const getAvailabilityMock = vi.mocked(getAvailability)
const getResourceMock = vi.mocked(getResource)

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason?: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

function renderAvailabilityPage() {
  return renderApp(<ResourceAvailabilityPage />, {
    initialEntries: [`/resources/${RESOURCE_ID}/availability`],
    path: '/resources/:resourceId/availability',
  })
}

function changeRange(from: string, to: string) {
  fireEvent.change(screen.getByLabelText(/^Fecha inicial/), {
    target: { value: from },
  })
  fireEvent.change(screen.getByLabelText(/^Fecha final/), {
    target: { value: to },
  })
}

async function submitRange() {
  const user = userEvent.setup()
  await user.click(screen.getByRole('button', { name: 'Consultar disponibilidad' }))
}

function slotsFixture(): AvailabilityResponse {
  const occupiedSlot = {
    ...createSlotAvailability({
      startAt: '2027-01-10T10:00:00Z',
      endAt: '2027-01-10T11:00:00Z',
      available: false,
    }),
    clientName: 'Ana Pérez',
    email: 'ana@example.com',
    phone: '+34 600 123 456',
    note: 'Dato privado del ocupante',
    bookingId: '33333333-3333-4333-8333-333333333333',
  } as SlotAvailabilityResponse

  return createAvailability({
    slots: [
      createSlotAvailability({
        startAt: '2027-01-10T09:00:00Z',
        endAt: '2027-01-10T10:00:00Z',
        available: true,
      }),
      occupiedSlot,
      createSlotAvailability({
        startAt: '2027-01-11T09:00:00Z',
        endAt: '2027-01-11T10:00:00Z',
        available: true,
      }),
    ],
  })
}

describe('ResourceAvailabilityPage', () => {
  beforeEach(() => {
    getAvailabilityMock.mockReset()
    getResourceMock.mockReset()
  })

  it('carga recurso y disponibilidad en hora local, agrupa por día, oculta datos del ocupante y solo permite seleccionar libres', async () => {
    const resourceRequest = deferred<ResourceResponse>()
    const availabilityRequest = deferred<AvailabilityResponse>()
    getResourceMock.mockReturnValue(resourceRequest.promise)
    getAvailabilityMock.mockReturnValue(availabilityRequest.promise)
    const user = userEvent.setup()

    renderAvailabilityPage()

    expect(screen.getByRole('status')).toHaveTextContent('Cargando recurso…')
    expect(getResourceMock).toHaveBeenCalledTimes(1)
    const [resourceId, resourceSignal] = getResourceMock.mock.calls[0]
    expect(resourceId).toBe(RESOURCE_ID)
    expect(resourceSignal).toBeInstanceOf(AbortSignal)

    await act(async () => {
      resourceRequest.resolve(createResource())
    })

    expect(
      screen.getByRole('heading', {
        level: 1,
        name: 'Disponibilidad de Cancha Central',
      }),
    ).toBeInTheDocument()
    expect(screen.getAllByText('Europe/Madrid').length).toBeGreaterThan(0)
    expect(screen.getByRole('link', { name: 'Volver al recurso' })).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}`,
    )
    expect(screen.getByRole('status')).toHaveTextContent(
      'Consultando disponibilidad…',
    )
    expect(getAvailabilityMock).toHaveBeenCalledTimes(1)

    const fromInput = screen.getByLabelText(/^Fecha inicial/)
    const toInput = screen.getByLabelText(/^Fecha final/)
    expect((fromInput as HTMLInputElement).value).toMatch(/^\d{4}-\d{2}-\d{2}$/)
    expect((toInput as HTMLInputElement).value).toMatch(/^\d{4}-\d{2}-\d{2}$/)
    const [availabilityResourceId, from, to, availabilitySignal] =
      getAvailabilityMock.mock.calls[0]
    expect(availabilityResourceId).toBe(RESOURCE_ID)
    expect(from).toBe((fromInput as HTMLInputElement).value)
    expect(to).toBe((toInput as HTMLInputElement).value)
    expect(availabilitySignal).toBeInstanceOf(AbortSignal)
    expect(availabilitySignal?.aborted).toBe(false)

    await act(async () => {
      availabilityRequest.resolve(slotsFixture())
    })

    const dayOne = screen.getByRole('region', { name: '10/01/2027' })
    const dayTwo = screen.getByRole('region', { name: '11/01/2027' })
    const freeOnDayOne = within(dayOne).getByRole('button', {
      name: /10:00–11:00/,
    })
    const occupiedOnDayOne = within(dayOne).getByRole('button', {
      name: /11:00–12:00/,
    })
    const freeOnDayTwo = within(dayTwo).getByRole('button', {
      name: /10:00–11:00/,
    })

    expect(freeOnDayOne).toBeEnabled()
    expect(freeOnDayOne).toHaveTextContent('Libre')
    expect(occupiedOnDayOne).toBeDisabled()
    expect(occupiedOnDayOne).toHaveTextContent('Ocupado')
    expect(freeOnDayTwo).toBeEnabled()
    expect(screen.queryByText(/Ana Pérez/)).not.toBeInTheDocument()
    expect(screen.queryByText(/ana@example\.com/)).not.toBeInTheDocument()
    expect(screen.queryByText(/\+34 600 123 456/)).not.toBeInTheDocument()
    expect(screen.queryByText(/Dato privado del ocupante/)).not.toBeInTheDocument()
    expect(
      screen.queryByText(/33333333-3333-4333-8333-333333333333/),
    ).not.toBeInTheDocument()

    await user.click(freeOnDayOne)

    expect(freeOnDayOne).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('status')).toHaveTextContent(
      'Turno seleccionado: 10/01/2027 10:00–11:00 (Europe/Madrid)',
    )

    await user.click(freeOnDayTwo)

    expect(freeOnDayOne).toHaveAttribute('aria-pressed', 'false')
    expect(freeOnDayTwo).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('status')).toHaveTextContent(
      'Turno seleccionado: 11/01/2027 10:00–11:00 (Europe/Madrid)',
    )
  })

  it('valida localmente el rango antes de consultar y envía el nuevo rango al servidor', async () => {
    getResourceMock.mockResolvedValue(createResource())
    getAvailabilityMock.mockResolvedValue(slotsFixture())

    renderAvailabilityPage()
    expect(await screen.findByRole('region', { name: '10/01/2027' })).toBeInTheDocument()
    expect(getAvailabilityMock).toHaveBeenCalledTimes(1)

    changeRange('2027-02-10', '2027-02-01')
    await submitRange()

    expect(
      screen.getByText('La fecha final debe ser igual o posterior a la inicial.'),
    ).toBeInTheDocument()
    expect(screen.getByLabelText(/^Fecha inicial/)).toHaveValue('2027-02-10')
    expect(screen.getByLabelText(/^Fecha final/)).toHaveValue('2027-02-01')
    expect(getAvailabilityMock).toHaveBeenCalledTimes(1)

    changeRange('2027-02-10', '2027-02-20')
    await submitRange()

    await waitFor(() => expect(getAvailabilityMock).toHaveBeenCalledTimes(2))
    expect(getAvailabilityMock).toHaveBeenNthCalledWith(
      2,
      RESOURCE_ID,
      '2027-02-10',
      '2027-02-20',
      expect.any(AbortSignal),
    )
  })

  it('descarta resultados anteriores al consultar otro rango e ignora respuestas obsoletas', async () => {
    const firstRequest = deferred<AvailabilityResponse>()
    const secondRequest = deferred<AvailabilityResponse>()
    const thirdRequest = deferred<AvailabilityResponse>()
    getResourceMock.mockResolvedValue(createResource())
    getAvailabilityMock
      .mockReturnValueOnce(firstRequest.promise)
      .mockReturnValueOnce(secondRequest.promise)
      .mockReturnValueOnce(thirdRequest.promise)

    renderAvailabilityPage()
    await waitFor(() => expect(getAvailabilityMock).toHaveBeenCalledTimes(1))
    const firstSignal = getAvailabilityMock.mock.calls[0][3]
    expect(firstSignal?.aborted).toBe(false)
    expect(screen.getByRole('status')).toHaveTextContent(
      'Consultando disponibilidad…',
    )

    changeRange('2027-03-01', '2027-03-07')
    await submitRange()

    await waitFor(() => expect(getAvailabilityMock).toHaveBeenCalledTimes(2))
    expect(firstSignal?.aborted).toBe(true)
    expect(screen.getByRole('status')).toHaveTextContent(
      'Consultando disponibilidad…',
    )
    expect(screen.queryByRole('region', { name: '10/01/2027' })).not.toBeInTheDocument()

    await act(async () => {
      secondRequest.resolve(
        createAvailability({
          from: '2027-03-01',
          to: '2027-03-07',
          slots: [
            createSlotAvailability({
              startAt: '2027-03-02T09:00:00Z',
              endAt: '2027-03-02T10:00:00Z',
            }),
          ],
        }),
      )
    })

    expect(
      screen.getByRole('region', { name: '02/03/2027' }),
    ).toBeInTheDocument()

    await act(async () => {
      firstRequest.resolve(slotsFixture())
    })

    expect(
      screen.getByRole('region', { name: '02/03/2027' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: '10/01/2027' })).not.toBeInTheDocument()

    changeRange('2027-04-01', '2027-04-07')
    await submitRange()

    await waitFor(() => expect(getAvailabilityMock).toHaveBeenCalledTimes(3))
    expect(screen.getByRole('status')).toHaveTextContent(
      'Consultando disponibilidad…',
    )
    expect(screen.queryByRole('region', { name: '02/03/2027' })).not.toBeInTheDocument()

    await act(async () => {
      thirdRequest.resolve(
        createAvailability({
          from: '2027-04-01',
          to: '2027-04-07',
          slots: [
            createSlotAvailability({
              startAt: '2027-04-02T09:00:00Z',
              endAt: '2027-04-02T10:00:00Z',
            }),
          ],
        }),
      )
    })

    expect(
      screen.getByRole('region', { name: '02/04/2027' }),
    ).toBeInTheDocument()
  })

  it('muestra el error 400 de rango inválido del servidor sin presentar turnos y conserva las fechas', async () => {
    getResourceMock.mockResolvedValue(createResource())
    getAvailabilityMock.mockRejectedValue(
      new ApiRequestError({ status: 400, code: 'INVALID_DATE_RANGE' }),
    )

    renderAvailabilityPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Rango de fechas no válido')
    expect(alert).toHaveTextContent('El rango de fechas no es válido.')
    expect(screen.getByLabelText(/^Fecha inicial/)).toBeInTheDocument()
    expect(screen.getByLabelText(/^Fecha final/)).toBeInTheDocument()
    expect(screen.queryByText('Libre')).not.toBeInTheDocument()
    expect(screen.queryByText('Ocupado')).not.toBeInTheDocument()
  })

  it('indica recurso inactivo sin consultar disponibilidad ni ofrecer turnos', async () => {
    getResourceMock.mockResolvedValue(createResource({ active: false }))

    renderAvailabilityPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Recurso inactivo')
    expect(alert).toHaveTextContent(
      'El recurso está inactivo y no admite nuevas reservas.',
    )
    expect(getAvailabilityMock).not.toHaveBeenCalled()
    expect(screen.getByRole('link', { name: 'Volver al recurso' })).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}`,
    )
    expect(screen.queryByText('Libre')).not.toBeInTheDocument()
  })

  it('muestra recurso no encontrado ante 404 del recurso con acción para volver al listado', async () => {
    getResourceMock.mockRejectedValue(
      new ApiRequestError({ status: 404, code: 'RESOURCE_NOT_FOUND' }),
    )

    renderAvailabilityPage()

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
    expect(getAvailabilityMock).not.toHaveBeenCalled()
    expect(screen.queryByText('Libre')).not.toBeInTheDocument()
  })

  it('muestra no encontrado si la disponibilidad responde 404', async () => {
    getResourceMock.mockResolvedValue(createResource())
    getAvailabilityMock.mockRejectedValue(
      new ApiRequestError({ status: 404, code: 'RESOURCE_NOT_FOUND' }),
    )

    renderAvailabilityPage()

    expect(
      await screen.findByRole('heading', { level: 2, name: 'Recurso no encontrado' }),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver al listado' })).toHaveAttribute(
      'href',
      '/resources',
    )
    expect(screen.queryByText('Libre')).not.toBeInTheDocument()
  })

  it('muestra estado vacío explicativo cuando el rango no tiene turnos', async () => {
    getResourceMock.mockResolvedValue(createResource())
    getAvailabilityMock.mockResolvedValue(createAvailability({ slots: [] }))

    renderAvailabilityPage()

    expect(
      await screen.findByRole('heading', { level: 2, name: 'Sin turnos disponibles' }),
    ).toBeInTheDocument()
    expect(
      screen.getByText(
        'No hay turnos disponibles para el rango seleccionado. Prueba con otro rango de fechas.',
      ),
    ).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('muestra error de red al consultar disponibilidad y permite reintentar con el mismo rango', async () => {
    const retryRequest = deferred<AvailabilityResponse>()
    getResourceMock.mockResolvedValue(createResource())
    getAvailabilityMock
      .mockRejectedValueOnce(
        new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }),
      )
      .mockReturnValueOnce(retryRequest.promise)
    const user = userEvent.setup()

    renderAvailabilityPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo consultar la disponibilidad')
    expect(alert).toHaveTextContent(
      'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
    )
    expect(getAvailabilityMock).toHaveBeenCalledTimes(1)
    const firstCall = getAvailabilityMock.mock.calls[0]

    await user.click(within(alert).getByRole('button', { name: 'Reintentar' }))

    expect(getAvailabilityMock).toHaveBeenCalledTimes(2)
    const retryCall = getAvailabilityMock.mock.calls[1]
    expect(retryCall.slice(0, 3)).toEqual(firstCall.slice(0, 3))
    expect(retryCall[3]).toBeInstanceOf(AbortSignal)
    expect(screen.getByRole('status')).toHaveTextContent(
      'Consultando disponibilidad…',
    )

    await act(async () => {
      retryRequest.resolve(slotsFixture())
    })

    expect(
      screen.getByRole('region', { name: '10/01/2027' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('trata el 409 de recurso inactivo como conflicto específico y permite actualizar el recurso', async () => {
    getResourceMock
      .mockResolvedValueOnce(createResource())
      .mockResolvedValueOnce(createResource({ active: false }))
    getAvailabilityMock.mockRejectedValue(
      new ApiRequestError({ status: 409, code: 'RESOURCE_INACTIVE' }),
    )
    const user = userEvent.setup()

    renderAvailabilityPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Recurso inactivo')
    expect(alert).toHaveTextContent(
      'El recurso está inactivo y no admite nuevas reservas.',
    )
    expect(getAvailabilityMock).toHaveBeenCalledTimes(1)

    await user.click(
      within(alert).getByRole('button', { name: 'Actualizar recurso' }),
    )

    await waitFor(() => expect(getResourceMock).toHaveBeenCalledTimes(2))
    const refreshedAlert = await screen.findByRole('alert')
    expect(refreshedAlert).toHaveTextContent('Recurso inactivo')
    expect(getAvailabilityMock).toHaveBeenCalledTimes(1)
    expect(screen.queryByText('Libre')).not.toBeInTheDocument()
  })
})
