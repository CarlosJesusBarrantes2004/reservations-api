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
  createAvailability,
  createBooking as createBookingFixture,
  createResource,
  createSlotAvailability,
  END_INSTANT,
  INSTANT,
  RESOURCE_ID,
  SECOND_END_INSTANT,
  SECOND_INSTANT,
} from '../../../test/fixtures'
import { renderApp } from '../../../test/renderApp'
import { getResource } from '../../resources/api/resourcesApi'
import {
  cancel,
  confirm,
  getAvailability,
  getBooking,
  reschedule,
} from '../api/bookingsApi'
import { BookingDetailPage } from './BookingDetailPage'

vi.mock('../api/bookingsApi', () => ({
  getBooking: vi.fn(),
  confirm: vi.fn(),
  cancel: vi.fn(),
  reschedule: vi.fn(),
  getAvailability: vi.fn(),
}))

vi.mock('../../resources/api/resourcesApi', () => ({
  getResource: vi.fn(),
}))

const getBookingMock = vi.mocked(getBooking)
const getResourceMock = vi.mocked(getResource)
const confirmMock = vi.mocked(confirm)
const cancelMock = vi.mocked(cancel)
const rescheduleMock = vi.mocked(reschedule)
const getAvailabilityMock = vi.mocked(getAvailability)

const THIRD_START = '2027-01-10T12:00:00Z'
const THIRD_END = '2027-01-10T13:00:00Z'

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

function findAlertByTitle(title: string): HTMLElement {
  const titleElement = screen.getByText(title)
  const alert = titleElement.closest('[role="alert"]')
  if (!(alert instanceof HTMLElement)) {
    throw new Error(`No se encontró el aviso "${title}".`)
  }
  return alert
}

function rescheduleAvailability() {
  return createAvailability({
    slots: [
      createSlotAvailability({
        startAt: SECOND_INSTANT,
        endAt: SECOND_END_INSTANT,
        available: true,
      }),
      createSlotAvailability({
        startAt: THIRD_START,
        endAt: THIRD_END,
        available: true,
      }),
    ],
  })
}

describe('BookingDetailPage', () => {
  beforeEach(() => {
    getBookingMock.mockReset()
    getResourceMock.mockReset()
    confirmMock.mockReset()
    cancelMock.mockReset()
    rescheduleMock.mockReset()
    getAvailabilityMock.mockReset()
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

  it('confirma una reserva PENDING con email, bloquea doble envío y actualiza con la respuesta del servidor', async () => {
    const pending = createBookingFixture({
      status: 'PENDING',
      expiresAt: futureExpiresAt(),
    })
    const confirmRequest = deferred<BookingResponse>()
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(pending)
    confirmMock.mockReturnValue(confirmRequest.promise)
    const user = userEvent.setup()

    renderContextualPage()

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()
    expect(screen.getByText('PENDIENTE')).toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'Confirmar reserva' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'Cancelar reserva' }),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Confirmar reserva' }))

    const emailInput = screen.getByLabelText(/^Email registrado/)
    expect(emailInput).toBeRequired()
    await user.type(emailInput, 'ana@example.com')
    await user.click(screen.getByRole('button', { name: 'Confirmar reserva' }))

    expect(confirmMock).toHaveBeenCalledTimes(1)
    expect(confirmMock).toHaveBeenCalledWith(BOOKING_ID, {
      email: 'ana@example.com',
    })
    expect(
      screen.getByRole('button', { name: 'Confirmando reserva…' }),
    ).toBeDisabled()
    expect(screen.getByRole('status')).toHaveTextContent(
      'Procesando confirmación…',
    )
    expect(screen.getByText('PENDIENTE')).toBeInTheDocument()
    expect(screen.queryByText('Reserva confirmada')).not.toBeInTheDocument()

    fireEvent.submit(
      screen.getByRole('button', { name: 'Confirmando reserva…' }).closest(
        'form',
      )!,
    )
    expect(confirmMock).toHaveBeenCalledTimes(1)

    const confirmed = confirmedBooking()
    await act(async () => {
      confirmRequest.resolve(confirmed)
    })

    expect(await screen.findByText('Reserva confirmada')).toBeInTheDocument()
    expect(screen.getAllByText('CONFIRMADA')).toHaveLength(1)
    expect(screen.queryByText('PENDIENTE')).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Confirmar reserva' }),
    ).not.toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'Cancelar reserva' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'Reprogramar reserva' }),
    ).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(confirmMock).toHaveBeenCalledTimes(1)
  })

  it('asocia el 400 de email al campo, conserva el valor introducido y no cambia el estado', async () => {
    const pending = createBookingFixture({
      status: 'PENDING',
      expiresAt: futureExpiresAt(),
    })
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(pending)
    confirmMock.mockRejectedValue(
      new ApiRequestError({
        status: 400,
        code: 'EMAIL_MISMATCH',
        errors: [
          {
            field: 'email',
            message: 'El email no coincide con el registrado para la reserva.',
          },
        ],
      }),
    )
    const user = userEvent.setup()

    renderContextualPage()

    await screen.findByRole('heading', {
      level: 1,
      name: `Reserva ${BOOKING_ID}`,
    })
    await user.click(screen.getByRole('button', { name: 'Confirmar reserva' }))
    const emailInput = screen.getByLabelText(/^Email registrado/)
    await user.type(emailInput, 'otra@example.com')
    await user.click(screen.getByRole('button', { name: 'Confirmar reserva' }))

    const alert = await waitFor(() =>
      findAlertByTitle('No se pudo confirmar la reserva'),
    )

    expect(alert).toHaveTextContent(
      'El email no coincide con el registrado para la reserva.',
    )
    expect(alert).not.toHaveTextContent('EMAIL_MISMATCH')
    expect(emailInput).toHaveAttribute('aria-invalid', 'true')
    expect(emailInput).toHaveAccessibleDescription(
      /El email no coincide con el registrado para la reserva\./,
    )
    expect(emailInput).toHaveValue('otra@example.com')
    expect(screen.getByText('PENDIENTE')).toBeInTheDocument()
    expect(screen.queryByText('Reserva confirmada')).not.toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'Confirmar reserva' }),
    ).toBeEnabled()
    expect(confirmMock).toHaveBeenCalledTimes(1)
  })

  it('cancela con email y confirmación explícita, evita envíos duplicados y muestra el estado resultante', async () => {
    const pending = createBookingFixture({
      status: 'PENDING',
      expiresAt: futureExpiresAt(),
    })
    const cancelRequest = deferred<BookingResponse>()
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(pending)
    cancelMock.mockReturnValue(cancelRequest.promise)
    const user = userEvent.setup()

    renderContextualPage()

    await screen.findByRole('heading', {
      level: 1,
      name: `Reserva ${BOOKING_ID}`,
    })
    await user.click(screen.getByRole('button', { name: 'Cancelar reserva' }))

    const emailInput = screen.getByLabelText(/^Email registrado/)
    await user.type(emailInput, 'ana@example.com')
    await user.click(screen.getByRole('button', { name: 'Cancelar reserva' }))

    expect(cancelMock).not.toHaveBeenCalled()
    const firstDialog = screen.getByRole('dialog')
    expect(
      within(firstDialog).getByText('¿Cancelar esta reserva?'),
    ).toBeInTheDocument()
    expect(firstDialog).toHaveTextContent(
      '10/01/2027 10:00–11:00 (Europe/Madrid)',
    )

    await user.click(
      within(firstDialog).getByRole('button', {
        name: 'No, mantener reserva',
      }),
    )
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(emailInput).toHaveValue('ana@example.com')
    expect(cancelMock).not.toHaveBeenCalled()

    await user.click(screen.getByRole('button', { name: 'Cancelar reserva' }))
    const dialog = screen.getByRole('dialog')
    await user.click(
      within(dialog).getByRole('button', { name: 'Sí, cancelar reserva' }),
    )

    expect(cancelMock).toHaveBeenCalledTimes(1)
    expect(cancelMock).toHaveBeenCalledWith(BOOKING_ID, {
      email: 'ana@example.com',
    })
    expect(
      within(dialog).getByRole('button', { name: 'Procesando…' }),
    ).toBeDisabled()
    expect(
      within(dialog).getByRole('button', { name: 'No, mantener reserva' }),
    ).toBeDisabled()
    expect(screen.getByText('PENDIENTE')).toBeInTheDocument()
    expect(screen.queryByText('Reserva cancelada')).not.toBeInTheDocument()

    fireEvent.click(
      within(dialog).getByRole('button', { name: 'Procesando…' }),
    )
    expect(cancelMock).toHaveBeenCalledTimes(1)

    const cancelled = createBookingFixture({
      status: 'CANCELLED',
      expiresAt: null,
      cancelledAt: '2027-01-09T09:20:00Z',
    })
    await act(async () => {
      cancelRequest.resolve(cancelled)
    })

    expect(await screen.findByText('Reserva cancelada')).toBeInTheDocument()
    expect(screen.getAllByText('CANCELADA')).toHaveLength(1)
    expect(screen.queryByText('PENDIENTE')).not.toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Confirmar reserva' }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Cancelar reserva' }),
    ).not.toBeInTheDocument()
    expect(screen.getByText('Reprogramación no disponible')).toBeInTheDocument()
    expect(
      screen.getByText(
        'La reserva está cancelada y ya no se puede reprogramar.',
      ),
    ).toBeInTheDocument()
    expect(cancelMock).toHaveBeenCalledTimes(1)
  })

  it('ante 409 de estado actualiza la reserva con el estado real del servidor y conserva el aviso', async () => {
    const pending = createBookingFixture({
      status: 'PENDING',
      expiresAt: futureExpiresAt(),
    })
    const expired = createBookingFixture({
      status: 'EXPIRED',
      expiresAt: '2027-01-09T09:05:00Z',
      expiredAt: '2027-01-09T10:00:00Z',
    })
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock
      .mockResolvedValueOnce(pending)
      .mockResolvedValueOnce(expired)
    confirmMock.mockRejectedValue(
      new ApiRequestError({ status: 409, code: 'BOOKING_EXPIRED' }),
    )
    const user = userEvent.setup()

    renderContextualPage()

    await screen.findByRole('heading', {
      level: 1,
      name: `Reserva ${BOOKING_ID}`,
    })
    await user.click(screen.getByRole('button', { name: 'Confirmar reserva' }))
    await user.type(screen.getByLabelText(/^Email registrado/), 'ana@example.com')
    await user.click(screen.getByRole('button', { name: 'Confirmar reserva' }))

    expect(await screen.findByText('VENCIDA')).toBeInTheDocument()
    expect(getBookingMock).toHaveBeenCalledTimes(2)
    expect(screen.queryByText('PENDIENTE')).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Confirmar reserva' }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Cancelar reserva' }),
    ).not.toBeInTheDocument()
    expect(screen.queryByText('Reserva confirmada')).not.toBeInTheDocument()
    expect(screen.getByText('Reprogramación no disponible')).toBeInTheDocument()
    expect(
      screen.getByText(
        'La reserva ha vencido y ya no se puede reprogramar.',
      ),
    ).toBeInTheDocument()

    const alert = findAlertByTitle('La reserva ha vencido')
    expect(alert).toHaveTextContent(
      'La reserva ha vencido y ya no admite esta acción.',
    )
    expect(alert).not.toHaveTextContent('BOOKING_EXPIRED')
  })

  it('ante error de red al confirmar no asume el estado, permite actualizar el detalle y reintentar', async () => {
    const pending = createBookingFixture({
      status: 'PENDING',
      expiresAt: futureExpiresAt(),
    })
    const confirmed = confirmedBooking()
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock
      .mockResolvedValueOnce(pending)
      .mockResolvedValueOnce(pending)
    confirmMock
      .mockRejectedValueOnce(
        new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }),
      )
      .mockResolvedValueOnce(confirmed)
    const user = userEvent.setup()

    renderContextualPage()

    await screen.findByRole('heading', {
      level: 1,
      name: `Reserva ${BOOKING_ID}`,
    })
    await user.click(screen.getByRole('button', { name: 'Confirmar reserva' }))
    await user.type(screen.getByLabelText(/^Email registrado/), 'ana@example.com')
    await user.click(screen.getByRole('button', { name: 'Confirmar reserva' }))

    const alert = await waitFor(() =>
      findAlertByTitle('No se pudo confirmar el resultado'),
    )

    expect(alert).toHaveTextContent(
      'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
    )
    expect(screen.getByText('PENDIENTE')).toBeInTheDocument()
    expect(screen.queryByText('Reserva confirmada')).not.toBeInTheDocument()
    expect(screen.getByLabelText(/^Email registrado/)).toHaveValue(
      'ana@example.com',
    )
    expect(
      screen.getByRole('button', { name: 'Confirmar reserva' }),
    ).toBeEnabled()

    await user.click(
      within(alert).getByRole('button', { name: 'Actualizar reserva' }),
    )

    await waitFor(() => expect(getBookingMock).toHaveBeenCalledTimes(2))
    await waitFor(() =>
      expect(screen.queryByRole('alert')).not.toBeInTheDocument(),
    )
    expect(
      await screen.findByRole('button', { name: 'Confirmar reserva' }),
    ).toBeInTheDocument()
    expect(screen.getByText('PENDIENTE')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Confirmar reserva' }))
    await user.type(screen.getByLabelText(/^Email registrado/), 'ana@example.com')
    await user.click(screen.getByRole('button', { name: 'Confirmar reserva' }))

    expect(await screen.findByText('Reserva confirmada')).toBeInTheDocument()
    expect(screen.getByText('CONFIRMADA')).toBeInTheDocument()
    expect(confirmMock).toHaveBeenCalledTimes(2)
    expect(confirmMock.mock.calls[0]).toEqual(confirmMock.mock.calls[1])
  })

  it('reprograma una reserva CONFIRMED en contexto: compara turnos, bloquea doble envío y actualiza con la respuesta', async () => {
    const original = confirmedBooking()
    const rescheduleRequest = deferred<BookingResponse>()
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(original)
    getAvailabilityMock.mockResolvedValue(rescheduleAvailability())
    rescheduleMock.mockReturnValue(rescheduleRequest.promise)
    const user = userEvent.setup()

    renderContextualPage()

    await screen.findByRole('heading', {
      level: 1,
      name: `Reserva ${BOOKING_ID}`,
    })
    await user.click(
      screen.getByRole('button', { name: 'Reprogramar reserva' }),
    )

    expect(
      await screen.findByRole('heading', {
        level: 2,
        name: 'Reprogramar reserva',
      }),
    ).toBeInTheDocument()
    await waitFor(() =>
      expect(getAvailabilityMock).toHaveBeenCalledWith(
        RESOURCE_ID,
        '2027-01-10',
        '2027-01-16',
        expect.any(AbortSignal),
      ),
    )
    const panel = screen.getByRole('region', { name: 'Reprogramar reserva' })
    expect(within(panel).getByText('Turno original')).toBeInTheDocument()
    expect(
      within(panel).getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      within(panel).getByText('Selecciona un turno libre'),
    ).toBeInTheDocument()

    await user.click(
      await within(panel).findByRole('button', { name: /12:00–13:00/ }),
    )
    expect(
      within(panel).getByText('10/01/2027 12:00–13:00 (Europe/Madrid)'),
    ).toBeInTheDocument()

    await user.type(
      within(panel).getByLabelText(/^Email registrado/),
      'ana@example.com',
    )
    await user.click(
      within(panel).getByRole('button', { name: 'Reprogramar reserva' }),
    )

    expect(rescheduleMock).toHaveBeenCalledTimes(1)
    expect(rescheduleMock).toHaveBeenCalledWith(BOOKING_ID, {
      startAt: SECOND_INSTANT,
      email: 'ana@example.com',
    })
    const submitButton = within(panel).getByRole('button', {
      name: 'Reprogramando reserva…',
    })
    expect(submitButton).toBeDisabled()
    expect(within(panel).getByRole('status')).toHaveTextContent(
      'Procesando reprogramación…',
    )
    fireEvent.submit(submitButton.closest('form')!)
    expect(rescheduleMock).toHaveBeenCalledTimes(1)

    const detailArticle = screen
      .getByRole('heading', { name: 'Información de la reserva' })
      .closest('article')!
    expect(
      within(detailArticle).getByText(
        '10/01/2027 10:00–11:00 (Europe/Madrid)',
      ),
    ).toBeInTheDocument()
    expect(
      within(detailArticle).queryByText(
        '10/01/2027 12:00–13:00 (Europe/Madrid)',
      ),
    ).not.toBeInTheDocument()

    const updated = confirmedBooking({
      startAt: SECOND_INSTANT,
      endAt: SECOND_END_INSTANT,
      previousStartAt: INSTANT,
      previousEndAt: END_INSTANT,
      reprogrammedAt: '2027-01-09T10:30:00Z',
    })
    await act(async () => {
      rescheduleRequest.resolve(updated)
    })

    expect(await screen.findByText('Reserva reprogramada')).toBeInTheDocument()
    expect(
      screen.queryByRole('heading', {
        level: 2,
        name: 'Reprogramar reserva',
      }),
    ).not.toBeInTheDocument()
    expect(
      screen.getByText('10/01/2027 12:00–13:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    const previousSlot = screen.getByRole('region', {
      name: 'Turno anterior',
    })
    expect(
      within(previousSlot).getByText(
        '10/01/2027 10:00–11:00 (Europe/Madrid)',
      ),
    ).toBeInTheDocument()
    expect(screen.getAllByText('CONFIRMADA')).toHaveLength(1)
    expect(rescheduleMock).toHaveBeenCalledTimes(1)
  })

  it('ante 409 de reprogramación muestra suggestedSlot local, conserva el turno original y lo precarga sin autoenvío', async () => {
    const original = confirmedBooking()
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(original)
    getAvailabilityMock.mockResolvedValue(rescheduleAvailability())
    rescheduleMock
      .mockRejectedValueOnce(
        new ApiRequestError({
          status: 409,
          code: 'SLOT_NOT_AVAILABLE',
          suggestedSlot: { startAt: THIRD_START, endAt: THIRD_END },
        }),
      )
      .mockRejectedValueOnce(
        new ApiRequestError({ status: 409, code: 'SLOT_NOT_AVAILABLE' }),
      )
    const user = userEvent.setup()

    renderContextualPage()

    await screen.findByRole('heading', {
      level: 1,
      name: `Reserva ${BOOKING_ID}`,
    })
    await user.click(
      screen.getByRole('button', { name: 'Reprogramar reserva' }),
    )
    const panel = await screen.findByRole('region', {
      name: 'Reprogramar reserva',
    })
    await user.click(
      await within(panel).findByRole('button', { name: /12:00–13:00/ }),
    )
    await user.type(
      within(panel).getByLabelText(/^Email registrado/),
      'ana@example.com',
    )
    await user.click(
      within(panel).getByRole('button', { name: 'Reprogramar reserva' }),
    )

    const alert = await waitFor(() =>
      findAlertByTitle('El turno ya no está disponible'),
    )

    expect(alert).toHaveTextContent(
      'El turno seleccionado ya no está disponible.',
    )
    expect(alert).toHaveTextContent(
      'Sugerencia informativa (no garantizada): 10/01/2027 13:00–14:00 (Europe/Madrid)',
    )
    expect(alert).not.toHaveTextContent('SLOT_NOT_AVAILABLE')
    expect(rescheduleMock).toHaveBeenCalledTimes(1)
    const detailArticle = screen
      .getByRole('heading', { name: 'Información de la reserva' })
      .closest('article')!
    expect(
      within(detailArticle).getByText(
        '10/01/2027 10:00–11:00 (Europe/Madrid)',
      ),
    ).toBeInTheDocument()
    expect(
      within(detailArticle).queryByRole('region', { name: 'Turno anterior' }),
    ).not.toBeInTheDocument()
    expect(screen.getByText('CONFIRMADA')).toBeInTheDocument()

    await user.click(
      within(alert).getByRole('button', {
        name: 'Actualizar disponibilidad',
      }),
    )
    await waitFor(() => expect(getAvailabilityMock).toHaveBeenCalledTimes(2))
    expect(
      await within(panel).findByRole('button', { name: /12:00–13:00/ }),
    ).toBeInTheDocument()
    expect(
      screen.getByText('El turno ya no está disponible'),
    ).toBeInTheDocument()

    await user.click(
      within(alert).getByRole('button', {
        name: 'Seleccionar turno sugerido',
      }),
    )

    expect(rescheduleMock).toHaveBeenCalledTimes(1)
    expect(
      screen.queryByText('El turno ya no está disponible'),
    ).not.toBeInTheDocument()
    expect(
      within(panel).getByText('10/01/2027 13:00–14:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(panel).getByLabelText(/^Email registrado/)).toHaveValue(
      'ana@example.com',
    )

    await user.click(
      within(panel).getByRole('button', { name: 'Reprogramar reserva' }),
    )
    const nextAlert = await waitFor(() =>
      findAlertByTitle('El turno ya no está disponible'),
    )
    expect(rescheduleMock).toHaveBeenCalledTimes(2)
    expect(rescheduleMock).toHaveBeenLastCalledWith(BOOKING_ID, {
      startAt: THIRD_START,
      email: 'ana@example.com',
    })
    expect(
      within(nextAlert).queryByText(/Sugerencia informativa/),
    ).not.toBeInTheDocument()
    expect(
      within(nextAlert).queryByRole('button', {
        name: 'Seleccionar turno sugerido',
      }),
    ).not.toBeInTheDocument()
  })

  it('muestra éxito idempotente al reprogramar al mismo turno sin presentarlo como cambiado', async () => {
    const original = confirmedBooking()
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(original)
    getAvailabilityMock.mockResolvedValue(
      createAvailability({
        slots: [
          createSlotAvailability({
            startAt: INSTANT,
            endAt: END_INSTANT,
            available: true,
          }),
        ],
      }),
    )
    rescheduleMock.mockResolvedValue(original)
    const user = userEvent.setup()

    renderContextualPage()

    await screen.findByRole('heading', {
      level: 1,
      name: `Reserva ${BOOKING_ID}`,
    })
    await user.click(
      screen.getByRole('button', { name: 'Reprogramar reserva' }),
    )
    const panel = await screen.findByRole('region', {
      name: 'Reprogramar reserva',
    })
    await user.click(
      await within(panel).findByRole('button', { name: /10:00–11:00/ }),
    )
    await user.type(
      within(panel).getByLabelText(/^Email registrado/),
      'ana@example.com',
    )
    await user.click(
      within(panel).getByRole('button', { name: 'Reprogramar reserva' }),
    )

    expect(
      await screen.findByText('La reserva mantiene el turno seleccionado.'),
    ).toBeInTheDocument()
    expect(screen.getByText('Turno sin cambios')).toBeInTheDocument()
    expect(screen.getAllByText('CONFIRMADA')).toHaveLength(1)
    expect(
      screen.getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('region', { name: 'Turno anterior' }),
    ).not.toBeInTheDocument()
    expect(rescheduleMock).toHaveBeenCalledWith(BOOKING_ID, {
      startAt: INSTANT,
      email: 'ana@example.com',
    })
  })

  it('ante error de red al reprogramar no asume el cambio, conserva el turno original y permite actualizar el detalle', async () => {
    const original = confirmedBooking()
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(original)
    getAvailabilityMock.mockResolvedValue(rescheduleAvailability())
    rescheduleMock.mockRejectedValue(
      new ApiRequestError({ status: null, code: 'NETWORK_ERROR' }),
    )
    const user = userEvent.setup()

    renderContextualPage()

    await screen.findByRole('heading', {
      level: 1,
      name: `Reserva ${BOOKING_ID}`,
    })
    await user.click(
      screen.getByRole('button', { name: 'Reprogramar reserva' }),
    )
    const panel = await screen.findByRole('region', {
      name: 'Reprogramar reserva',
    })
    await user.click(
      await within(panel).findByRole('button', { name: /12:00–13:00/ }),
    )
    await user.type(
      within(panel).getByLabelText(/^Email registrado/),
      'ana@example.com',
    )
    await user.click(
      within(panel).getByRole('button', { name: 'Reprogramar reserva' }),
    )

    const alert = await waitFor(() =>
      findAlertByTitle('No se pudo confirmar el resultado'),
    )

    expect(alert).toHaveTextContent(
      'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
    )
    const detailArticle = screen
      .getByRole('heading', { name: 'Información de la reserva' })
      .closest('article')!
    expect(
      within(detailArticle).getByText(
        '10/01/2027 10:00–11:00 (Europe/Madrid)',
      ),
    ).toBeInTheDocument()
    expect(
      within(detailArticle).queryByText(
        '10/01/2027 12:00–13:00 (Europe/Madrid)',
      ),
    ).not.toBeInTheDocument()
    expect(
      within(detailArticle).queryByRole('region', { name: 'Turno anterior' }),
    ).not.toBeInTheDocument()
    expect(screen.getByText('CONFIRMADA')).toBeInTheDocument()
    expect(screen.queryByText('Reserva reprogramada')).not.toBeInTheDocument()
    expect(
      within(panel).getByRole('button', { name: 'Reprogramar reserva' }),
    ).toBeEnabled()
    expect(
      within(panel).getByLabelText(/^Email registrado/),
    ).toHaveValue('ana@example.com')

    await user.click(
      within(alert).getByRole('button', { name: 'Actualizar reserva' }),
    )

    await waitFor(() => expect(getBookingMock).toHaveBeenCalledTimes(2))
    await waitFor(() =>
      expect(
        screen.queryByRole('region', { name: 'Reprogramar reserva' }),
      ).not.toBeInTheDocument(),
    )
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(
      screen.getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(rescheduleMock).toHaveBeenCalledTimes(1)
  })

  it('asocia errores 400 de reprogramación al campo email y conserva el turno destino elegido', async () => {
    const original = confirmedBooking()
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(original)
    getAvailabilityMock.mockResolvedValue(rescheduleAvailability())
    rescheduleMock.mockRejectedValue(
      new ApiRequestError({
        status: 400,
        code: 'VALIDATION_ERROR',
        message: 'Revisa los datos de la reprogramación.',
        errors: [
          { field: 'email', message: 'El email no es válido para el servidor.' },
          { field: 'startAt', message: 'El turno destino no es válido.' },
        ],
      }),
    )
    const user = userEvent.setup()

    renderContextualPage()

    await screen.findByRole('heading', {
      level: 1,
      name: `Reserva ${BOOKING_ID}`,
    })
    await user.click(
      screen.getByRole('button', { name: 'Reprogramar reserva' }),
    )
    const panel = await screen.findByRole('region', {
      name: 'Reprogramar reserva',
    })
    await user.click(
      await within(panel).findByRole('button', { name: /12:00–13:00/ }),
    )
    const emailInput = within(panel).getByLabelText(/^Email registrado/)
    await user.type(emailInput, 'ana@example.com')
    await user.click(
      within(panel).getByRole('button', { name: 'Reprogramar reserva' }),
    )

    const alert = await waitFor(() =>
      findAlertByTitle('No se pudo reprogramar la reserva'),
    )

    expect(alert).toHaveTextContent(
      'Revisa los datos de la reprogramación. El turno destino no es válido.',
    )
    expect(alert).not.toHaveTextContent('VALIDATION_ERROR')
    expect(emailInput).toHaveAttribute('aria-invalid', 'true')
    expect(emailInput).toHaveAccessibleDescription(
      /El email no es válido para el servidor\./,
    )
    expect(emailInput).toHaveValue('ana@example.com')
    expect(
      within(panel).getByText('10/01/2027 12:00–13:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    const detailArticle = screen
      .getByRole('heading', { name: 'Información de la reserva' })
      .closest('article')!
    expect(
      within(detailArticle).getByText(
        '10/01/2027 10:00–11:00 (Europe/Madrid)',
      ),
    ).toBeInTheDocument()
    expect(screen.queryByText('Reserva reprogramada')).not.toBeInTheDocument()
    expect(rescheduleMock).toHaveBeenCalledTimes(1)
  })

  it('no ofrece acciones ni reprogramación en una reserva cancelada y explica el motivo', async () => {
    getResourceMock.mockResolvedValue(createResource())
    getBookingMock.mockResolvedValue(
      createBookingFixture({
        status: 'CANCELLED',
        expiresAt: null,
        cancelledAt: '2027-01-09T09:15:00Z',
      }),
    )

    renderContextualPage()

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()
    expect(screen.getByText('CANCELADA')).toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Confirmar reserva' }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: 'Cancelar reserva' }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: /reprogramar/i }),
    ).not.toBeInTheDocument()
    expect(screen.getByText('Reprogramación no disponible')).toBeInTheDocument()
    expect(
      screen.getByText(
        'La reserva está cancelada y ya no se puede reprogramar.',
      ),
    ).toBeInTheDocument()
  })

  it('limita las acciones cuando el recurso está inactivo y explica que no se puede reprogramar', async () => {
    getResourceMock.mockResolvedValue(createResource({ active: false }))
    getBookingMock.mockResolvedValue(confirmedBooking())

    renderContextualPage()

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: `Reserva ${BOOKING_ID}`,
      }),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: /reprogramar/i }),
    ).not.toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent(
      'Tampoco está disponible la reprogramación mientras el recurso permanezca inactivo.',
    )
    expect(
      screen.getByRole('button', { name: 'Cancelar reserva' }),
    ).toBeInTheDocument()
  })

  it('oculta la confirmación en un recurso inactivo pero mantiene disponible la cancelación', async () => {
    getResourceMock.mockResolvedValue(createResource({ active: false }))
    getBookingMock.mockResolvedValue(
      createBookingFixture({
        status: 'PENDING',
        expiresAt: futureExpiresAt(),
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
      screen.queryByRole('button', { name: 'Confirmar reserva' }),
    ).not.toBeInTheDocument()
    expect(
      screen.getByRole('button', { name: 'Cancelar reserva' }),
    ).toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: /reprogramar/i }),
    ).not.toBeInTheDocument()
  })
})
