import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiRequestError } from '../../../shared/api/errors'
import type {
  BookingResponse,
  ResourceResponse,
} from '../../../shared/api/types'
import {
  BOOKING_ID,
  createBooking as createBookingFixture,
  createResource,
  END_INSTANT,
  INSTANT,
  OTHER_BOOKING_ID,
  RESOURCE_ID,
  SECOND_END_INSTANT,
  SECOND_INSTANT,
} from '../../../test/fixtures'
import { renderApp } from '../../../test/renderApp'
import { getResource } from '../../resources/api/resourcesApi'
import { listBookings } from '../api/bookingsApi'
import { ResourceBookingsPage } from './ResourceBookingsPage'

vi.mock('../api/bookingsApi', () => ({
  listBookings: vi.fn(),
}))

vi.mock('../../resources/api/resourcesApi', () => ({
  getResource: vi.fn(),
}))

const listBookingsMock = vi.mocked(listBookings)
const getResourceMock = vi.mocked(getResource)

const CANCELLED_BOOKING_ID = '55555555-5555-4555-8555-555555555555'
const EXPIRED_BOOKING_ID = '66666666-6666-4666-8666-666666666666'

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason?: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

function renderBookingsPage() {
  return renderApp(<ResourceBookingsPage />, {
    initialEntries: [`/resources/${RESOURCE_ID}/bookings`],
    path: '/resources/:resourceId/bookings',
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
  await user.click(screen.getByRole('button', { name: 'Consultar reservas' }))
}

function bookingsFixture(): BookingResponse[] {
  return [
    createBookingFixture({
      id: BOOKING_ID,
      status: 'PENDING',
      startAt: INSTANT,
      endAt: END_INSTANT,
      clientName: 'Ana Pérez',
      email: 'ana@example.com',
      phone: '+34 600 123 456',
      note: 'Primera reserva',
      expiresAt: '2027-01-09T09:05:00Z',
      createdAt: '2027-01-09T09:00:00Z',
    }),
    createBookingFixture({
      id: OTHER_BOOKING_ID,
      status: 'CONFIRMED',
      startAt: SECOND_INSTANT,
      endAt: SECOND_END_INSTANT,
      clientName: 'Luis Gómez',
      email: 'luis@example.com',
      phone: null,
      note: null,
      expiresAt: '2027-01-08T08:05:00Z',
      createdAt: '2027-01-08T08:00:00Z',
      confirmedAt: '2027-01-08T08:05:00Z',
      reprogrammedAt: '2027-01-09T10:30:00Z',
    }),
    createBookingFixture({
      id: CANCELLED_BOOKING_ID,
      status: 'CANCELLED',
      startAt: '2027-01-11T09:00:00Z',
      endAt: '2027-01-11T10:00:00Z',
      clientName: 'Marta Ruiz',
      email: 'marta@example.com',
      phone: '+34 611 222 333',
      note: null,
      expiresAt: null,
      createdAt: '2027-01-09T11:00:00Z',
      cancelledAt: '2027-01-09T12:00:00Z',
    }),
    createBookingFixture({
      id: EXPIRED_BOOKING_ID,
      status: 'EXPIRED',
      startAt: '2027-01-12T09:00:00Z',
      endAt: '2027-01-12T10:00:00Z',
      clientName: 'Carlos Díaz',
      email: 'carlos@example.com',
      phone: null,
      note: null,
      expiresAt: '2027-01-09T13:00:00Z',
      expiredAt: '2027-01-09T13:05:00Z',
      createdAt: '2027-01-09T13:00:00Z',
    }),
  ]
}

describe('ResourceBookingsPage', () => {
  beforeEach(() => {
    getResourceMock.mockReset()
    listBookingsMock.mockReset()
  })

  it('carga recurso y muestra reservas en hora local con estados, contacto, fechas de gestión, orden y enlaces contextuales', async () => {
    const resourceRequest = deferred<ResourceResponse>()
    const bookingsRequest = deferred<BookingResponse[]>()
    getResourceMock.mockReturnValue(resourceRequest.promise)
    listBookingsMock.mockReturnValue(bookingsRequest.promise)

    renderBookingsPage()

    expect(screen.getByRole('status')).toHaveTextContent('Cargando recurso…')
    expect(getResourceMock).toHaveBeenCalledTimes(1)
    const [resourceId, resourceSignal] = getResourceMock.mock.calls[0]
    expect(resourceId).toBe(RESOURCE_ID)
    expect(resourceSignal).toBeInstanceOf(AbortSignal)
    expect(listBookingsMock).not.toHaveBeenCalled()

    await act(async () => {
      resourceRequest.resolve(createResource())
    })

    expect(
      screen.getByRole('heading', {
        level: 1,
        name: 'Reservas de Cancha Central',
      }),
    ).toBeInTheDocument()
    expect(screen.getAllByText('Europe/Madrid').length).toBeGreaterThan(0)
    expect(screen.getByRole('link', { name: 'Volver al recurso' })).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}`,
    )
    expect(screen.getByRole('status')).toHaveTextContent(
      'Consultando reservas…',
    )
    expect(listBookingsMock).toHaveBeenCalledTimes(1)

    const fromInput = screen.getByLabelText(/^Fecha inicial/)
    const toInput = screen.getByLabelText(/^Fecha final/)
    expect((fromInput as HTMLInputElement).value).toMatch(/^\d{4}-\d{2}-\d{2}$/)
    expect((toInput as HTMLInputElement).value).toMatch(/^\d{4}-\d{2}-\d{2}$/)
    const [listResourceId, from, to, listSignal] =
      listBookingsMock.mock.calls[0]
    expect(listResourceId).toBe(RESOURCE_ID)
    expect(from).toBe((fromInput as HTMLInputElement).value)
    expect(to).toBe((toInput as HTMLInputElement).value)
    expect(listSignal).toBeInstanceOf(AbortSignal)
    expect(listSignal?.aborted).toBe(false)

    await act(async () => {
      bookingsRequest.resolve(bookingsFixture())
    })

    const articles = screen.getAllByRole('article')
    expect(articles).toHaveLength(4)
    expect(within(articles[0]).getByText(BOOKING_ID)).toBeInTheDocument()
    expect(within(articles[1]).getByText(OTHER_BOOKING_ID)).toBeInTheDocument()
    expect(
      within(articles[2]).getByText(CANCELLED_BOOKING_ID),
    ).toBeInTheDocument()
    expect(within(articles[3]).getByText(EXPIRED_BOOKING_ID)).toBeInTheDocument()

    const pendingBadge = within(articles[0]).getByText('PENDIENTE')
    expect(pendingBadge).toHaveClass('status-badge--warning')
    expect(pendingBadge).toHaveAttribute('data-status', 'PENDING')
    const confirmedBadge = within(articles[1]).getByText('CONFIRMADA')
    expect(confirmedBadge).toHaveClass('status-badge--success')
    expect(confirmedBadge).toHaveAttribute('data-status', 'CONFIRMED')
    const cancelledBadge = within(articles[2]).getByText('CANCELADA')
    expect(cancelledBadge).toHaveClass('status-badge--neutral')
    expect(cancelledBadge).toHaveAttribute('data-status', 'CANCELLED')
    const expiredBadge = within(articles[3]).getByText('VENCIDA')
    expect(expiredBadge).toHaveClass('status-badge--danger')
    expect(expiredBadge).toHaveAttribute('data-status', 'EXPIRED')

    expect(
      within(articles[0]).getByText(
        '10/01/2027 10:00–11:00 (Europe/Madrid)',
      ),
    ).toBeInTheDocument()
    expect(
      within(articles[1]).getByText(
        '10/01/2027 12:00–13:00 (Europe/Madrid)',
      ),
    ).toBeInTheDocument()

    expect(within(articles[0]).getByText('Ana Pérez')).toBeInTheDocument()
    expect(within(articles[0]).getByText('ana@example.com')).toBeInTheDocument()
    expect(within(articles[0]).getByText('+34 600 123 456')).toBeInTheDocument()
    expect(within(articles[0]).getByText('Primera reserva')).toBeInTheDocument()
    expect(within(articles[1]).getByText('Luis Gómez')).toBeInTheDocument()
    expect(within(articles[1]).getByText('luis@example.com')).toBeInTheDocument()
    expect(within(articles[1]).queryByText('Teléfono')).not.toBeInTheDocument()
    expect(within(articles[1]).queryByText('Nota')).not.toBeInTheDocument()

    expect(within(articles[0]).getByText('Creada')).toBeInTheDocument()
    expect(
      within(articles[0]).getByText('09/01/2027 10:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(articles[0]).getByText('Expira')).toBeInTheDocument()
    expect(
      within(articles[0]).getByText('09/01/2027 10:05 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(articles[1]).getByText('Confirmada')).toBeInTheDocument()
    expect(
      within(articles[1]).getByText('08/01/2027 09:05 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(articles[1]).getByText('Reprogramada')).toBeInTheDocument()
    expect(
      within(articles[1]).getByText('09/01/2027 11:30 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(articles[1]).queryByText('Expira')).not.toBeInTheDocument()
    expect(within(articles[2]).getByText('Cancelada')).toBeInTheDocument()
    expect(
      within(articles[2]).getByText('09/01/2027 13:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(articles[3]).getByText('Vencida')).toBeInTheDocument()
    expect(
      within(articles[3]).getByText('09/01/2027 14:05 (Europe/Madrid)'),
    ).toBeInTheDocument()

    const detailLink = within(articles[0]).getByRole('link', {
      name: `Ver detalle de la reserva ${BOOKING_ID}`,
    })
    expect(detailLink).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}/bookings/${BOOKING_ID}`,
    )
    expect(detailLink).toHaveTextContent('Ver detalle')
    const historyLink = within(articles[0]).getByRole('link', {
      name: `Ver historial de la reserva ${BOOKING_ID}`,
    })
    expect(historyLink).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}/bookings/${BOOKING_ID}/history`,
    )
    expect(historyLink).toHaveTextContent('Ver historial')
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('valida localmente el rango antes de consultar y envía el nuevo rango al servidor', async () => {
    getResourceMock.mockResolvedValue(createResource())
    listBookingsMock.mockResolvedValue(bookingsFixture())

    renderBookingsPage()
    expect(await screen.findAllByRole('article')).toHaveLength(4)
    expect(listBookingsMock).toHaveBeenCalledTimes(1)

    changeRange('2027-02-10', '2027-02-01')
    await submitRange()

    expect(
      screen.getByText('La fecha final debe ser igual o posterior a la inicial.'),
    ).toBeInTheDocument()
    expect(screen.getByLabelText(/^Fecha inicial/)).toHaveValue('2027-02-10')
    expect(screen.getByLabelText(/^Fecha final/)).toHaveValue('2027-02-01')
    expect(listBookingsMock).toHaveBeenCalledTimes(1)

    changeRange('2027-02-10', '2027-02-20')
    await submitRange()

    await waitFor(() => expect(listBookingsMock).toHaveBeenCalledTimes(2))
    expect(listBookingsMock).toHaveBeenNthCalledWith(
      2,
      RESOURCE_ID,
      '2027-02-10',
      '2027-02-20',
      expect.any(AbortSignal),
    )
    expect(
      await screen.findByText('Rango consultado: 10/02/2027 al 20/02/2027'),
    ).toBeInTheDocument()
  })

  it('descarta resultados anteriores al consultar otro rango e ignora respuestas obsoletas', async () => {
    const firstRequest = deferred<BookingResponse[]>()
    const secondRequest = deferred<BookingResponse[]>()
    getResourceMock.mockResolvedValue(createResource())
    listBookingsMock
      .mockReturnValueOnce(firstRequest.promise)
      .mockReturnValueOnce(secondRequest.promise)

    renderBookingsPage()
    await waitFor(() => expect(listBookingsMock).toHaveBeenCalledTimes(1))
    const firstSignal = listBookingsMock.mock.calls[0][3]
    expect(firstSignal?.aborted).toBe(false)
    expect(screen.getByRole('status')).toHaveTextContent(
      'Consultando reservas…',
    )
    expect(screen.queryByRole('article')).not.toBeInTheDocument()

    changeRange('2027-03-01', '2027-03-07')
    await submitRange()

    await waitFor(() => expect(listBookingsMock).toHaveBeenCalledTimes(2))
    expect(firstSignal?.aborted).toBe(true)
    expect(screen.getByRole('status')).toHaveTextContent(
      'Consultando reservas…',
    )
    expect(screen.queryByRole('article')).not.toBeInTheDocument()

    const marchBooking = createBookingFixture({
      id: OTHER_BOOKING_ID,
      startAt: '2027-03-02T09:00:00Z',
      endAt: '2027-03-02T10:00:00Z',
    })
    await act(async () => {
      secondRequest.resolve([marchBooking])
    })

    expect(screen.getAllByRole('article')).toHaveLength(1)
    expect(screen.getByText(OTHER_BOOKING_ID)).toBeInTheDocument()
    expect(
      screen.getByText('02/03/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()

    await act(async () => {
      firstRequest.resolve(bookingsFixture())
    })

    expect(screen.getAllByRole('article')).toHaveLength(1)
    expect(screen.getByText(OTHER_BOOKING_ID)).toBeInTheDocument()
    expect(screen.queryByText(BOOKING_ID)).not.toBeInTheDocument()
    expect(
      screen.getByText('02/03/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
  })

  it('muestra un estado vacío explicativo cuando no hay reservas en el rango', async () => {
    getResourceMock.mockResolvedValue(createResource())
    listBookingsMock.mockResolvedValue([])

    renderBookingsPage()

    expect(
      await screen.findByRole('heading', {
        level: 2,
        name: 'Sin reservas en el rango',
      }),
    ).toBeInTheDocument()
    expect(
      screen.getByText(
        'No hay reservas para el rango seleccionado. Prueba con otro rango de fechas.',
      ),
    ).toBeInTheDocument()
    expect(screen.getByLabelText(/^Fecha inicial/)).toBeInTheDocument()
    expect(screen.getByLabelText(/^Fecha final/)).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(screen.queryByRole('article')).not.toBeInTheDocument()
  })

  it('permite listar reservas de un recurso inactivo y señala su estado', async () => {
    getResourceMock.mockResolvedValue(createResource({ active: false }))
    listBookingsMock.mockResolvedValue(bookingsFixture())

    renderBookingsPage()

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: 'Reservas de Cancha Central',
      }),
    ).toBeInTheDocument()
    const inactiveBadge = screen.getByText('Inactivo')
    expect(inactiveBadge).toHaveClass('status-badge--neutral')
    expect(inactiveBadge).toHaveAttribute('data-status', 'INACTIVE')
    expect(await screen.findAllByRole('article')).toHaveLength(4)
    const notice = screen.getByRole('status')
    expect(notice).toHaveTextContent('Recurso inactivo')
    expect(notice).toHaveTextContent(
      'El recurso está inactivo. Puedes consultar sus reservas para revisión y auditoría.',
    )
    expect(listBookingsMock).toHaveBeenCalledTimes(1)
    expect(
      screen.getByRole('link', { name: 'Volver al recurso' }),
    ).toHaveAttribute('href', `/resources/${RESOURCE_ID}`)
    expect(
      within(screen.getAllByRole('article')[0]).getByRole('link', {
        name: `Ver detalle de la reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()
  })

  it('muestra recurso no encontrado ante 404 del recurso sin consultar reservas', async () => {
    getResourceMock.mockRejectedValue(
      new ApiRequestError({ status: 404, code: 'RESOURCE_NOT_FOUND' }),
    )

    renderBookingsPage()

    expect(
      await screen.findByRole('heading', {
        level: 2,
        name: 'Recurso no encontrado',
      }),
    ).toBeInTheDocument()
    expect(
      screen.getByText('El recurso solicitado no existe o ya no está disponible.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver al listado' })).toHaveAttribute(
      'href',
      '/resources',
    )
    expect(listBookingsMock).not.toHaveBeenCalled()
    expect(screen.queryByRole('heading', { level: 1 })).not.toBeInTheDocument()
  })

  it('muestra no encontrado si la consulta de reservas responde 404 sin datos inventados', async () => {
    getResourceMock.mockResolvedValue(createResource())
    listBookingsMock.mockRejectedValue(
      new ApiRequestError({ status: 404, code: 'RESOURCE_NOT_FOUND' }),
    )

    renderBookingsPage()

    expect(
      await screen.findByRole('heading', {
        level: 2,
        name: 'Recurso no encontrado',
      }),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver al listado' })).toHaveAttribute(
      'href',
      '/resources',
    )
    expect(screen.getByLabelText(/^Fecha inicial/)).toBeInTheDocument()
    expect(screen.queryByRole('article')).not.toBeInTheDocument()
    expect(listBookingsMock).toHaveBeenCalledTimes(1)
  })

  it('muestra el 400 de rango inválido del servidor sin presentar reservas y conserva las fechas', async () => {
    getResourceMock.mockResolvedValue(createResource())
    listBookingsMock.mockRejectedValue(
      new ApiRequestError({ status: 400, code: 'INVALID_DATE_RANGE' }),
    )

    renderBookingsPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Rango de fechas no válido')
    expect(alert).toHaveTextContent('El rango de fechas no es válido.')
    expect(screen.getByLabelText(/^Fecha inicial/)).toBeInTheDocument()
    expect(screen.getByLabelText(/^Fecha final/)).toBeInTheDocument()
    expect(screen.queryByRole('article')).not.toBeInTheDocument()
  })

  it('muestra error de red al consultar reservas y permite reintentar con el mismo rango', async () => {
    const retryRequest = deferred<BookingResponse[]>()
    getResourceMock.mockResolvedValue(createResource())
    listBookingsMock
      .mockRejectedValueOnce(
        new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }),
      )
      .mockReturnValueOnce(retryRequest.promise)
    const user = userEvent.setup()

    renderBookingsPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo consultar el listado de reservas')
    expect(alert).toHaveTextContent(
      'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
    )
    expect(listBookingsMock).toHaveBeenCalledTimes(1)
    const firstCall = listBookingsMock.mock.calls[0]

    await user.click(within(alert).getByRole('button', { name: 'Reintentar' }))

    expect(listBookingsMock).toHaveBeenCalledTimes(2)
    const retryCall = listBookingsMock.mock.calls[1]
    expect(retryCall.slice(0, 3)).toEqual(firstCall.slice(0, 3))
    expect(retryCall[3]).toBeInstanceOf(AbortSignal)
    expect(screen.getByRole('status')).toHaveTextContent(
      'Consultando reservas…',
    )

    await act(async () => {
      retryRequest.resolve([bookingsFixture()[0]])
    })

    expect(screen.getByRole('article')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('muestra error del servidor al consultar reservas con mensaje comprensible y reintento', async () => {
    getResourceMock.mockResolvedValue(createResource())
    listBookingsMock
      .mockRejectedValueOnce(
        new ApiRequestError({ status: 500, code: 'INTERNAL_ERROR' }),
      )
      .mockResolvedValueOnce([bookingsFixture()[0]])
    const user = userEvent.setup()

    renderBookingsPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo consultar el listado de reservas')
    expect(alert).toHaveTextContent(
      'El servicio no está disponible en este momento. Inténtalo de nuevo.',
    )
    expect(alert).not.toHaveTextContent('INTERNAL_ERROR')

    await user.click(within(alert).getByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByRole('article')).toBeInTheDocument()
    expect(listBookingsMock).toHaveBeenCalledTimes(2)
  })

  it('muestra error de red al cargar el recurso y permite reintentar la carga', async () => {
    getResourceMock
      .mockRejectedValueOnce(
        new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }),
      )
      .mockResolvedValueOnce(createResource())
    listBookingsMock.mockResolvedValue([bookingsFixture()[0]])
    const user = userEvent.setup()

    renderBookingsPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo cargar el recurso')
    expect(alert).toHaveTextContent(
      'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
    )
    expect(listBookingsMock).not.toHaveBeenCalled()

    await user.click(within(alert).getByRole('button', { name: 'Reintentar' }))

    expect(getResourceMock).toHaveBeenCalledTimes(2)
    expect(getResourceMock).toHaveBeenNthCalledWith(
      2,
      RESOURCE_ID,
      expect.any(AbortSignal),
    )
    expect(await screen.findByRole('article')).toBeInTheDocument()
    expect(listBookingsMock).toHaveBeenCalledTimes(1)
  })
})
