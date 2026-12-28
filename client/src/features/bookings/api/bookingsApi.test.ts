import { describe, expect, it, vi } from 'vitest'
import {
  createAvailability,
  createBadRequestError,
  createBooking as createBookingFixture,
  createBookingEvent,
  createConflictError,
  BOOKING_ID,
  INSTANT,
  RESOURCE_ID,
  SECOND_INSTANT,
} from '../../../test/fixtures'
import { ApiRequestError } from '../../../shared/api/errors'
import type {
  CancelBookingRequest,
  ConfirmBookingRequest,
  CreateBookingRequest,
  RescheduleBookingRequest,
} from '../../../shared/api/types'
import {
  cancel,
  confirm,
  createBooking,
  getAvailability,
  getBooking,
  getHistory,
  listBookings,
  reschedule,
} from './bookingsApi'

function jsonResponse(body: unknown, status = 200): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: vi.fn().mockResolvedValue(body),
  } as unknown as Response
}

describe('bookingsApi', () => {
  it('consulta la disponibilidad del recurso con from y to', async () => {
    const availability = createAvailability()
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(availability))
    vi.stubGlobal('fetch', fetchMock)

    const result = await getAvailability(RESOURCE_ID, '2027-01-10', '2027-01-16')

    expect(result).toEqual(availability)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(
      `/api/v1/resources/${RESOURCE_ID}/availability?from=2027-01-10&to=2027-01-16`,
    )
    expect(init.method).toBe('GET')
    expect(init.body).toBeUndefined()
  })

  it('crea una reserva con el cuerpo JSON completo y acepta 201', async () => {
    const booking = createBookingFixture()
    const request: CreateBookingRequest = {
      resourceId: RESOURCE_ID,
      startAt: INSTANT,
      clientName: 'Ana Pérez',
      email: 'ana@example.com',
      phone: '+34 600 123 456',
      note: 'Primera reserva',
    }
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(booking, 201))
    vi.stubGlobal('fetch', fetchMock)

    const result = await createBooking(request)

    expect(result).toEqual(booking)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/v1/bookings')
    expect(init.method).toBe('POST')
    expect(init.headers).toMatchObject({
      Accept: 'application/json',
      'Content-Type': 'application/json',
    })
    expect(JSON.parse(init.body as string)).toEqual(request)
  })

  it('lista las reservas del recurso en el rango indicado', async () => {
    const bookings = [
      createBookingFixture(),
      createBookingFixture({
        id: '44444444-4444-4444-8444-444444444444',
        status: 'CONFIRMED',
      }),
    ]
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(bookings))
    vi.stubGlobal('fetch', fetchMock)

    const result = await listBookings(RESOURCE_ID, '2027-01-10', '2027-01-16')

    expect(result).toEqual(bookings)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(
      `/api/v1/resources/${RESOURCE_ID}/bookings?from=2027-01-10&to=2027-01-16`,
    )
    expect(init.method).toBe('GET')
    expect(init.body).toBeUndefined()
  })

  it('obtiene el detalle de una reserva por su identificador', async () => {
    const booking = createBookingFixture()
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(booking))
    vi.stubGlobal('fetch', fetchMock)

    const result = await getBooking(BOOKING_ID)

    expect(result).toEqual(booking)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(`/api/v1/bookings/${BOOKING_ID}`)
    expect(init.method).toBe('GET')
  })

  it('obtiene el historial cronológico de una reserva', async () => {
    const events = [
      createBookingEvent(),
      createBookingEvent({
        eventType: 'CONFIRMED',
        occurredAt: '2027-01-09T09:02:00Z',
        fromStatus: 'PENDING',
        toStatus: 'CONFIRMED',
      }),
    ]
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(events))
    vi.stubGlobal('fetch', fetchMock)

    const result = await getHistory(BOOKING_ID)

    expect(result).toEqual(events)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(`/api/v1/bookings/${BOOKING_ID}/history`)
    expect(init.method).toBe('GET')
  })

  it('confirma una reserva enviando el email registrado', async () => {
    const confirmed = createBookingFixture({ status: 'CONFIRMED' })
    const request: ConfirmBookingRequest = { email: 'ana@example.com' }
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(confirmed))
    vi.stubGlobal('fetch', fetchMock)

    const result = await confirm(BOOKING_ID, request)

    expect(result).toEqual(confirmed)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(`/api/v1/bookings/${BOOKING_ID}/confirm`)
    expect(init.method).toBe('POST')
    expect(JSON.parse(init.body as string)).toEqual(request)
  })

  it('cancela una reserva enviando el email registrado', async () => {
    const cancelled = createBookingFixture({
      status: 'CANCELLED',
      cancelledAt: '2027-01-09T09:10:00Z',
    })
    const request: CancelBookingRequest = { email: 'ana@example.com' }
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(cancelled))
    vi.stubGlobal('fetch', fetchMock)

    const result = await cancel(BOOKING_ID, request)

    expect(result).toEqual(cancelled)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(`/api/v1/bookings/${BOOKING_ID}/cancel`)
    expect(init.method).toBe('POST')
    expect(JSON.parse(init.body as string)).toEqual(request)
  })

  it('reprograma una reserva enviando el nuevo inicio y el email', async () => {
    const rescheduled = createBookingFixture({
      status: 'CONFIRMED',
      startAt: SECOND_INSTANT,
      previousStartAt: INSTANT,
    })
    const request: RescheduleBookingRequest = {
      startAt: SECOND_INSTANT,
      email: 'ana@example.com',
    }
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(rescheduled))
    vi.stubGlobal('fetch', fetchMock)

    const result = await reschedule(BOOKING_ID, request)

    expect(result).toEqual(rescheduled)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(`/api/v1/bookings/${BOOKING_ID}/reschedule`)
    expect(init.method).toBe('POST')
    expect(JSON.parse(init.body as string)).toEqual(request)
  })

  it('propaga un 409 con suggestedSlot como ApiRequestError normalizado', async () => {
    const payload = createConflictError({
      status: 409,
      code: 'SLOT_NOT_AVAILABLE',
      message: 'El turno seleccionado ya no está disponible.',
      suggestedSlot: {
        startAt: SECOND_INSTANT,
        endAt: '2027-01-10T12:00:00Z',
      },
      path: '/api/v1/bookings',
    })
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse(payload, 409)))

    const promise = createBooking({
      resourceId: RESOURCE_ID,
      startAt: INSTANT,
      clientName: 'Ana Pérez',
      email: 'ana@example.com',
    })

    await expect(promise).rejects.toBeInstanceOf(ApiRequestError)
    await expect(promise).rejects.toMatchObject({
      status: 409,
      code: 'SLOT_NOT_AVAILABLE',
      suggestedSlot: {
        startAt: SECOND_INSTANT,
        endAt: '2027-01-10T12:00:00Z',
      },
    })
  })

  it('propaga un 400 de validación con los errores de campo', async () => {
    const payload = createBadRequestError({
      errors: [{ field: 'email', message: 'El email no tiene un formato válido.' }],
      path: `/api/v1/bookings/${BOOKING_ID}/confirm`,
    })
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse(payload, 400)))

    const promise = confirm(BOOKING_ID, { email: 'correo-invalido' })

    await expect(promise).rejects.toBeInstanceOf(ApiRequestError)
    await expect(promise).rejects.toMatchObject({
      status: 400,
      code: 'VALIDATION_ERROR',
      errors: [{ field: 'email', message: 'El email no tiene un formato válido.' }],
    })
  })
})
