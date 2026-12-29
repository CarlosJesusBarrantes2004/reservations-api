import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiRequestError, ERROR_MESSAGES } from '../../../shared/api/errors'
import type {
  BookingEventResponse,
  ResourceResponse,
} from '../../../shared/api/types'
import {
  BOOKING_ID,
  createBookingEvent,
  createResource,
  END_INSTANT,
  INSTANT,
  RESOURCE_ID,
  SECOND_END_INSTANT,
  SECOND_INSTANT,
} from '../../../test/fixtures'
import { renderApp } from '../../../test/renderApp'
import { getResource } from '../../resources/api/resourcesApi'
import { getHistory } from '../api/bookingsApi'
import { BookingHistoryPage } from './BookingHistoryPage'

vi.mock('../api/bookingsApi', () => ({
  getHistory: vi.fn(),
}))

vi.mock('../../resources/api/resourcesApi', () => ({
  getResource: vi.fn(),
}))

const getHistoryMock = vi.mocked(getHistory)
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

function renderContextualHistory() {
  return renderApp(<BookingHistoryPage />, {
    initialEntries: [
      `/resources/${RESOURCE_ID}/bookings/${BOOKING_ID}/history`,
    ],
    path: '/resources/:resourceId/bookings/:bookingId/history',
  })
}

function renderDirectHistory() {
  return renderApp(<BookingHistoryPage />, {
    initialEntries: [`/bookings/${BOOKING_ID}/history`],
    path: '/bookings/:bookingId/history',
  })
}

function historyFixture(): BookingEventResponse[] {
  return [
    createBookingEvent({
      eventType: 'CREATED',
      occurredAt: '2027-01-09T09:00:00Z',
      fromStatus: null,
      toStatus: 'PENDING',
      startAt: INSTANT,
      endAt: END_INSTANT,
    }),
    createBookingEvent({
      eventType: 'CONFIRMED',
      occurredAt: '2027-01-09T09:00:00Z',
      fromStatus: 'PENDING',
      toStatus: 'CONFIRMED',
      startAt: INSTANT,
      endAt: END_INSTANT,
    }),
    createBookingEvent({
      eventType: 'RESCHEDULED',
      occurredAt: '2027-01-09T10:30:00Z',
      fromStatus: 'CONFIRMED',
      toStatus: 'CONFIRMED',
      startAt: SECOND_INSTANT,
      endAt: SECOND_END_INSTANT,
      previousStartAt: INSTANT,
      previousEndAt: END_INSTANT,
    }),
    createBookingEvent({
      eventType: 'CANCELLED',
      occurredAt: '2027-01-09T11:00:00Z',
      fromStatus: 'CONFIRMED',
      toStatus: 'CANCELLED',
      startAt: SECOND_INSTANT,
      endAt: SECOND_END_INSTANT,
    }),
    createBookingEvent({
      eventType: 'EXPIRED',
      occurredAt: '2027-01-09T12:00:00Z',
      fromStatus: 'PENDING',
      toStatus: 'EXPIRED',
      startAt: INSTANT,
      endAt: END_INSTANT,
    }),
  ]
}

describe('BookingHistoryPage', () => {
  beforeEach(() => {
    getHistoryMock.mockReset()
    getResourceMock.mockReset()
  })

  it('carga recurso e historial en contexto y muestra todos los eventos en orden estable con hora local', async () => {
    const resourceRequest = deferred<ResourceResponse>()
    const historyRequest = deferred<BookingEventResponse[]>()
    getResourceMock.mockReturnValue(resourceRequest.promise)
    getHistoryMock.mockReturnValue(historyRequest.promise)

    renderContextualHistory()

    expect(screen.getByRole('status')).toHaveTextContent(
      'Cargando historial…',
    )
    expect(getHistoryMock).toHaveBeenCalledTimes(1)
    const [historyBookingId, historySignal] = getHistoryMock.mock.calls[0]
    expect(historyBookingId).toBe(BOOKING_ID)
    expect(historySignal).toBeInstanceOf(AbortSignal)
    expect(getResourceMock).toHaveBeenCalledTimes(1)
    const [resourceId, resourceSignal] = getResourceMock.mock.calls[0]
    expect(resourceId).toBe(RESOURCE_ID)
    expect(resourceSignal).toBeInstanceOf(AbortSignal)

    await act(async () => {
      resourceRequest.resolve(createResource())
    })
    expect(screen.getByRole('status')).toHaveTextContent(
      'Cargando historial…',
    )

    await act(async () => {
      historyRequest.resolve(historyFixture())
    })

    expect(
      screen.getByRole('heading', {
        level: 1,
        name: 'Historial de la reserva',
      }),
    ).toBeInTheDocument()
    expect(screen.getByText(BOOKING_ID)).toBeInTheDocument()
    const timezoneLine = screen.getByText(/Zona horaria del recurso:/)
    expect(timezoneLine).toHaveTextContent('Cancha Central')
    expect(timezoneLine).toHaveTextContent('Europe/Madrid')

    expect(
      screen.getByRole('link', { name: 'Volver a la reserva' }),
    ).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}/bookings/${BOOKING_ID}`,
    )
    expect(
      screen.getByRole('link', { name: 'Volver al recurso' }),
    ).toHaveAttribute('href', `/resources/${RESOURCE_ID}`)

    const items = screen.getAllByRole('listitem')
    expect(items).toHaveLength(5)
    expect(items.map((item) => item.getAttribute('data-event-type'))).toEqual([
      'CREATED',
      'CONFIRMED',
      'RESCHEDULED',
      'CANCELLED',
      'EXPIRED',
    ])

    expect(
      within(items[0]).getByRole('heading', { name: 'Reserva creada' }),
    ).toBeInTheDocument()
    expect(
      within(items[0]).getByText('09/01/2027 10:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      within(items[0]).getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      within(items[1]).getByRole('heading', { name: 'Reserva confirmada' }),
    ).toBeInTheDocument()
    expect(
      within(items[1]).getByText('PENDIENTE → CONFIRMADA'),
    ).toBeInTheDocument()
    expect(
      within(items[2]).getByRole('heading', {
        name: 'Reserva reprogramada',
      }),
    ).toBeInTheDocument()
    expect(within(items[2]).getByText('Turno anterior')).toBeInTheDocument()
    expect(
      within(items[2]).getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(items[2]).getByText('Turno nuevo')).toBeInTheDocument()
    expect(
      within(items[2]).getByText('10/01/2027 12:00–13:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      within(items[3]).getByRole('heading', { name: 'Reserva cancelada' }),
    ).toBeInTheDocument()
    expect(
      within(items[4]).getByRole('heading', { name: 'Reserva vencida' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('en acceso directo no carga recurso y muestra fechas, turnos y reprogramación en UTC explícito', async () => {
    getHistoryMock.mockResolvedValue(historyFixture())

    renderDirectHistory()

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: 'Historial de la reserva',
      }),
    ).toBeInTheDocument()

    expect(getResourceMock).not.toHaveBeenCalled()
    expect(
      screen.getByText(/acceso directo sin contexto de recurso/),
    ).toBeInTheDocument()

    const items = screen.getAllByRole('listitem')
    expect(
      within(items[0]).getByText('09/01/2027 09:00 (UTC)'),
    ).toBeInTheDocument()
    expect(
      within(items[0]).getByText('10/01/2027 09:00–10:00 (UTC)'),
    ).toBeInTheDocument()
    expect(
      within(items[2]).getByText('09/01/2027 10:30 (UTC)'),
    ).toBeInTheDocument()
    expect(
      within(items[2]).getByText('10/01/2027 09:00–10:00 (UTC)'),
    ).toBeInTheDocument()
    expect(
      within(items[2]).getByText('10/01/2027 11:00–12:00 (UTC)'),
    ).toBeInTheDocument()

    expect(
      screen.getByRole('link', { name: 'Volver a la reserva' }),
    ).toHaveAttribute('href', `/bookings/${BOOKING_ID}`)
    expect(
      screen.getByRole('link', { name: 'Volver al listado de recursos' }),
    ).toHaveAttribute('href', '/resources')
  })

  it('muestra un estado vacío explicativo sin tratarlo como error ni reconstruir eventos', async () => {
    getHistoryMock.mockResolvedValue([])

    renderDirectHistory()

    expect(
      await screen.findByRole('heading', {
        name: 'Sin eventos en el historial',
      }),
    ).toBeInTheDocument()
    expect(
      screen.getByText(
        'La reserva todavía no tiene eventos registrados.',
      ),
    ).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(screen.queryByRole('listitem')).not.toBeInTheDocument()
    expect(screen.queryByText('Reserva creada')).not.toBeInTheDocument()
    expect(
      screen.getByRole('link', { name: 'Volver a la reserva' }),
    ).toHaveAttribute('href', `/bookings/${BOOKING_ID}`)
  })

  it('muestra no encontrado cuando la reserva del historial no existe y permite volver al contexto', async () => {
    getResourceMock.mockResolvedValue(createResource())
    getHistoryMock.mockRejectedValue(
      new ApiRequestError({ status: 404, code: 'BOOKING_NOT_FOUND' }),
    )

    renderContextualHistory()

    expect(
      await screen.findByRole('heading', {
        level: 2,
        name: 'Reserva no encontrada',
      }),
    ).toBeInTheDocument()
    expect(
      screen.getByText(
        'La reserva solicitada no existe o ya no está disponible.',
      ),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('link', { name: 'Volver a las reservas del recurso' }),
    ).toHaveAttribute('href', `/resources/${RESOURCE_ID}/bookings`)
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('muestra error de red con reintento que vuelve a cargar el historial', async () => {
    const retryRequest = deferred<BookingEventResponse[]>()
    getHistoryMock
      .mockRejectedValueOnce(
        new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }),
      )
      .mockReturnValueOnce(retryRequest.promise)

    renderDirectHistory()

    const alert = await screen.findByRole('alert')
    expect(within(alert).getByText('No se pudo cargar el historial')).toBeInTheDocument()
    expect(within(alert).getByText(ERROR_MESSAGES.NETWORK_ERROR)).toBeInTheDocument()
    const retryButton = within(alert).getByRole('button', { name: 'Reintentar' })
    expect(getHistoryMock).toHaveBeenCalledTimes(1)

    const user = userEvent.setup()
    await user.click(retryButton)

    await waitFor(() => expect(getHistoryMock).toHaveBeenCalledTimes(2))
    expect(screen.getByRole('status')).toHaveTextContent('Cargando historial…')

    await act(async () => {
      retryRequest.resolve(historyFixture())
    })

    expect(
      screen.getByRole('heading', { name: 'Reserva creada' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(getResourceMock).not.toHaveBeenCalled()
  })

  it('muestra error de servidor con opción de reintentar', async () => {
    getHistoryMock.mockRejectedValue(
      new ApiRequestError({ status: 500, code: 'INTERNAL_ERROR' }),
    )

    renderDirectHistory()

    const alert = await screen.findByRole('alert')
    expect(within(alert).getByText('No se pudo cargar el historial')).toBeInTheDocument()
    expect(within(alert).getByText(ERROR_MESSAGES.INTERNAL_ERROR)).toBeInTheDocument()
    expect(
      within(alert).getByRole('button', { name: 'Reintentar' }),
    ).toBeInTheDocument()
  })

  it('no renderiza datos personales aunque el historial incluya campos inesperados', async () => {
    const eventsWithUnexpectedData = historyFixture().map((event, index) => ({
      ...event,
      clientName: index === 0 ? 'Ana Pérez' : 'Otra Persona',
      email: index === 0 ? 'ana@example.com' : 'otra@example.com',
      phone: index === 0 ? '+34 600 123 456' : '+34 611 222 333',
      note: index === 0 ? 'Nota privada de la reserva' : 'Otra nota privada',
    })) as unknown as BookingEventResponse[]
    getHistoryMock.mockResolvedValue(eventsWithUnexpectedData)

    renderDirectHistory()

    expect(
      await screen.findByRole('heading', { name: 'Reserva creada' }),
    ).toBeInTheDocument()

    const renderedText = document.body.textContent ?? ''
    expect(renderedText).toContain('Reserva creada')
    expect(renderedText).toContain('Reserva confirmada')
    expect(renderedText).not.toContain('Ana Pérez')
    expect(renderedText).not.toContain('ana@example.com')
    expect(renderedText).not.toContain('+34 600 123 456')
    expect(renderedText).not.toContain('Nota privada de la reserva')
    expect(renderedText).not.toContain('Otra Persona')
    expect(renderedText).not.toContain('otra@example.com')
    expect(renderedText).not.toContain('+34 611 222 333')
    expect(renderedText).not.toContain('Otra nota privada')
  })
})
