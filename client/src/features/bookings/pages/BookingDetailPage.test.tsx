import { act, screen, within } from '@testing-library/react'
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
  RESOURCE_ID,
} from '../../../test/fixtures'
import { renderApp } from '../../../test/renderApp'
import { getResource } from '../../resources/api/resourcesApi'
import { getBooking } from '../api/bookingsApi'
import { BookingDetailPage } from './BookingDetailPage'

vi.mock('../api/bookingsApi', () => ({
  getBooking: vi.fn(),
}))

vi.mock('../../resources/api/resourcesApi', () => ({
  getResource: vi.fn(),
}))

const getBookingMock = vi.mocked(getBooking)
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

function renderContextualPage() {
  return renderApp(<BookingDetailPage />, {
    initialEntries: [`/resources/${RESOURCE_ID}/bookings/${BOOKING_ID}`],
    path: '/resources/:resourceId/bookings/:bookingId',
  })
}

function renderDirectPage() {
  return renderApp(<BookingDetailPage />, {
    initialEntries: [`/bookings/${BOOKING_ID}`],
    path: '/bookings/:bookingId',
  })
}

function futureExpiresAt(): string {
  return new Date(Date.now() + 5 * 60_000).toISOString()
}

function confirmedBooking(
  overrides: Partial<BookingResponse> = {},
): BookingResponse {
  return createBookingFixture({
    status: 'CONFIRMED',
    expiresAt: null,
    confirmedAt: '2027-01-09T09:05:00Z',
    ...overrides,
  })
}

describe('BookingDetailPage', () => {
  beforeEach(() => {
    getBookingMock.mockReset()
    getResourceMock.mockReset()
  })

  it('carga recurso y reserva en contexto y muestra el detalle en hora local con cuenta regresiva y enlaces', async () => {
    const resourceRequest = deferred<ResourceResponse>()
    const bookingRequest = deferred<BookingResponse>()
    getResourceMock.mockReturnValue(resourceRequest.promise)
    getBookingMock.mockReturnValue(bookingRequest.promise)

    renderContextualPage()

    expect(screen.getByRole('status')).toHaveTextContent('Cargando reserva…')
    expect(getResourceMock).toHaveBeenCalledTimes(1)
    const [resourceId, resourceSignal] = getResourceMock.mock.calls[0]
    expect(resourceId).toBe(RESOURCE_ID)
    expect(resourceSignal).toBeInstanceOf(AbortSignal)
    expect(getBookingMock).toHaveBeenCalledTimes(1)
    const [bookingId, bookingSignal] = getBookingMock.mock.calls[0]
    expect(bookingId).toBe(BOOKING_ID)
    expect(bookingSignal).toBeInstanceOf(AbortSignal)

    await act(async () => {
      resourceRequest.resolve(createResource())
      bookingRequest.resolve(
        createBookingFixture({
          status: 'PENDING',
          expiresAt: futureExpiresAt(),
        }),
      )
    })

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()

    const statusBadge = screen.getByText('PENDIENTE')
    expect(statusBadge).toHaveClass('status-badge--warning')
    expect(statusBadge).toHaveAttribute('data-status', 'PENDING')

    const timezoneLine = screen.getByText(/Zona horaria del recurso:/)
    expect(timezoneLine).toHaveTextContent('Cancha Central')
    expect(timezoneLine).toHaveTextContent('Europe/Madrid')

    expect(
      screen.getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()

    const contact = screen.getByRole('region', { name: 'Contacto' })
    expect(within(contact).getByText('Ana Pérez')).toBeInTheDocument()
    expect(within(contact).getByText('ana@example.com')).toBeInTheDocument()
    expect(within(contact).getByText('+34 600 123 456')).toBeInTheDocument()
    expect(within(contact).getByText('Primera reserva')).toBeInTheDocument()

    const management = screen.getByRole('region', { name: 'Gestión' })
    expect(within(management).getByText('Creada')).toBeInTheDocument()
    expect(
      within(management).getByText('09/01/2027 10:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(management).queryByText('Expira')).not.toBeInTheDocument()

    expect(screen.getByText(/Tiempo restante:/)).toBeInTheDocument()
    expect(screen.getByText(/Expira:/)).toHaveTextContent('Europe/Madrid')

    expect(
      screen.getByRole('link', { name: 'Volver al recurso' }),
    ).toHaveAttribute('href', `/resources/${RESOURCE_ID}`)
    expect(
      screen.getByRole('link', { name: 'Ver reservas del recurso' }),
    ).toHaveAttribute('href', `/resources/${RESOURCE_ID}/bookings`)
    expect(screen.getByRole('link', { name: 'Ver historial' })).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}/bookings/${BOOKING_ID}/history`,
    )
    expect(
      screen.queryByText('Reprogramación no disponible'),
    ).not.toBeInTheDocument()
    expect(screen.queryByRole('status')).not.toBeInTheDocument()
  })

  it('en acceso directo muestra fechas y horas en UTC sin reprogramación ni datos inventados del recurso', async () => {
    getBookingMock.mockResolvedValue(
      confirmedBooking({ expiresAt: '2027-01-09T09:10:00Z' }),
    )

    renderDirectPage()

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()

    expect(getResourceMock).not.toHaveBeenCalled()
    expect(screen.queryByText('Cancha Central')).not.toBeInTheDocument()
    expect(
      screen.queryByText(/Zona horaria del recurso:/),
    ).not.toBeInTheDocument()

    const timezoneLine = screen.getByText(/Fechas y horas en/)
    expect(timezoneLine).toHaveTextContent('UTC')

    const statusBadge = screen.getByText('CONFIRMADA')
    expect(statusBadge).toHaveClass('status-badge--success')
    expect(statusBadge).toHaveAttribute('data-status', 'CONFIRMED')

    expect(
      screen.getByText('10/01/2027 09:00–10:00 (UTC)'),
    ).toBeInTheDocument()

    const management = screen.getByRole('region', { name: 'Gestión' })
    expect(
      within(management).getByText('09/01/2027 09:00 (UTC)'),
    ).toBeInTheDocument()
    expect(
      within(management).getByText('09/01/2027 09:05 (UTC)'),
    ).toBeInTheDocument()
    expect(within(management).queryByText('Expira')).not.toBeInTheDocument()

    expect(screen.getByText('Reprogramación no disponible')).toBeInTheDocument()
    expect(
      screen.getByText(/El acceso directo no tiene contexto del recurso/),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('link', { name: 'Ir al listado de recursos' }),
    ).toHaveAttribute('href', '/resources')
    expect(
      screen.getByRole('link', { name: 'Volver al listado de recursos' }),
    ).toHaveAttribute('href', '/resources')
    expect(screen.getByRole('link', { name: 'Ver historial' })).toHaveAttribute(
      'href',
      `/bookings/${BOOKING_ID}/history`,
    )
    expect(
      screen.queryByRole('button', { name: /reprogramar/i }),
    ).not.toBeInTheDocument()
  })

  it('muestra el turno anterior y la fecha de reprogramación en hora local', async () => {
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(
      confirmedBooking({
        previousStartAt: '2027-01-09T08:00:00Z',
        previousEndAt: '2027-01-09T09:00:00Z',
        reprogrammedAt: '2027-01-09T10:30:00Z',
      }),
    )

    renderContextualPage()

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()

    expect(
      screen.getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    const previousSlot = screen.getByRole('region', { name: 'Turno anterior' })
    expect(
      within(previousSlot).getByText('09/01/2027 09:00–10:00 (Europe/Madrid)'),
    ).toBeInTheDocument()

    const management = screen.getByRole('region', { name: 'Gestión' })
    expect(within(management).getByText('Reprogramada')).toBeInTheDocument()
    expect(
      within(management).getByText('09/01/2027 11:30 (Europe/Madrid)'),
    ).toBeInTheDocument()
  })

  it('muestra cuenta regresiva vencida sin inventar el estado EXPIRED', async () => {
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(
      createBookingFixture({
        status: 'PENDING',
        expiresAt: '2020-01-01T09:05:00Z',
      }),
    )

    renderContextualPage()

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()

    expect(screen.getByText('PENDIENTE')).toHaveAttribute(
      'data-status',
      'PENDING',
    )
    expect(
      screen.getByText(
        'El bloqueo temporal ha vencido. La reserva ya no está garantizada; el servidor confirmará su estado real en la próxima acción.',
      ),
    ).toBeInTheDocument()
    expect(screen.queryByText(/Tiempo restante:/)).not.toBeInTheDocument()
    expect(screen.queryByText('VENCIDA')).not.toBeInTheDocument()
  })

  it('muestra no encontrado si la reserva responde 404 y ofrece volver al listado en acceso directo', async () => {
    getBookingMock.mockRejectedValue(
      new ApiRequestError({ status: 404, code: 'BOOKING_NOT_FOUND' }),
    )

    renderDirectPage()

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
      screen.getByRole('link', { name: 'Volver al listado de recursos' }),
    ).toHaveAttribute('href', '/resources')
    expect(
      screen.queryByRole('heading', { level: 1 }),
    ).not.toBeInTheDocument()
    expect(getResourceMock).not.toHaveBeenCalled()
  })

  it('muestra no encontrado si la reserva responde 404 en contexto y ofrece volver a las reservas del recurso', async () => {
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockRejectedValue(
      new ApiRequestError({ status: 404, code: 'BOOKING_NOT_FOUND' }),
    )

    renderContextualPage()

    expect(
      await screen.findByRole('heading', {
        level: 2,
        name: 'Reserva no encontrada',
      }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('link', { name: 'Volver a las reservas del recurso' }),
    ).toHaveAttribute('href', `/resources/${RESOURCE_ID}/bookings`)
  })

  it('muestra error de red al cargar la reserva y permite reintentar hasta ver el detalle', async () => {
    const retryRequest = deferred<BookingResponse>()
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock
      .mockRejectedValueOnce(
        new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }),
      )
      .mockReturnValueOnce(retryRequest.promise)
    const user = userEvent.setup()

    renderContextualPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo cargar la reserva')
    expect(alert).toHaveTextContent(
      'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
    )
    expect(getBookingMock).toHaveBeenCalledTimes(1)

    await user.click(within(alert).getByRole('button', { name: 'Reintentar' }))

    expect(getBookingMock).toHaveBeenCalledTimes(2)
    const [retryBookingId, retrySignal] = getBookingMock.mock.calls[1]
    expect(retryBookingId).toBe(BOOKING_ID)
    expect(retrySignal).toBeInstanceOf(AbortSignal)
    expect(screen.getByRole('status')).toHaveTextContent('Cargando reserva…')

    await act(async () => {
      retryRequest.resolve(confirmedBooking())
    })

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('muestra error del servidor al cargar la reserva sin exponer códigos internos', async () => {
    getBookingMock.mockRejectedValue(
      new ApiRequestError({ status: 500, code: 'INTERNAL_ERROR' }),
    )

    renderDirectPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo cargar la reserva')
    expect(alert).toHaveTextContent(
      'El servicio no está disponible en este momento. Inténtalo de nuevo.',
    )
    expect(alert).not.toHaveTextContent('INTERNAL_ERROR')
  })

  it('muestra el detalle y el historial de una reserva de recurso inactivo señalando su estado', async () => {
    getResourceMock.mockResolvedValue(createResource({ active: false }))
    getBookingMock.mockResolvedValue(confirmedBooking())

    renderContextualPage()

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()

    const inactiveBadge = screen.getByText('Inactivo')
    expect(inactiveBadge).toHaveClass('status-badge--neutral')
    expect(inactiveBadge).toHaveAttribute('data-status', 'INACTIVE')

    const notice = screen.getByRole('status')
    expect(notice).toHaveTextContent('Recurso inactivo')
    expect(notice).toHaveTextContent(/El recurso está inactivo/)

    expect(
      screen.getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver historial' })).toHaveAttribute(
      'href',
      `/resources/${RESOURCE_ID}/bookings/${BOOKING_ID}/history`,
    )
  })

  it('muestra recurso no encontrado en contexto sin presentar el detalle de la reserva', async () => {
    getResourceMock.mockRejectedValue(
      new ApiRequestError({ status: 404, code: 'RESOURCE_NOT_FOUND' }),
    )
    getBookingMock.mockResolvedValue(confirmedBooking())

    renderContextualPage()

    expect(
      await screen.findByRole('heading', {
        level: 2,
        name: 'Recurso no encontrado',
      }),
    ).toBeInTheDocument()
    expect(
      screen.getByText(
        'El recurso solicitado no existe o ya no está disponible.',
      ),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver al listado' })).toHaveAttribute(
      'href',
      '/resources',
    )
    expect(
      screen.queryByRole('heading', { level: 1 }),
    ).not.toBeInTheDocument()
  })

  it('muestra error de red al cargar el recurso en contexto y permite reintentar', async () => {
    getBookingMock.mockResolvedValue(confirmedBooking())
    getResourceMock
      .mockRejectedValueOnce(
        new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }),
      )
      .mockResolvedValueOnce(createResource())
    const user = userEvent.setup()

    renderContextualPage()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('No se pudo cargar el recurso')
    expect(alert).toHaveTextContent(
      'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
    )

    await user.click(within(alert).getByRole('button', { name: 'Reintentar' }))

    expect(getResourceMock).toHaveBeenCalledTimes(2)
    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })
})
