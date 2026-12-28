import { describe, expect, it, vi } from 'vitest'
import {
  createBadRequestError,
  createBooking,
  createConflictError,
  createNotFoundError,
  createResource,
  createScheduleWindow,
  createServerError,
  RESOURCE_ID,
} from '../../test/fixtures'
import { ApiClient, DEFAULT_API_BASE_URL } from './apiClient'
import {
  ApiRequestError,
  fieldErrorMap,
  getErrorMessage,
  unmatchedFieldErrors,
} from './errors'
import type {
  ApiError,
  CreateBookingRequest,
  CreateResourceRequest,
  ResourceResponse,
} from './types'

function jsonResponse(body: unknown, status = 200): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: vi.fn().mockResolvedValue(body),
  } as unknown as Response
}

function invalidJsonResponse(status = 200): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: vi.fn().mockRejectedValue(new SyntaxError('Unexpected token')),
  } as unknown as Response
}

describe('ApiClient', () => {
  it('expone /api/v1 como base URL por defecto', () => {
    expect(DEFAULT_API_BASE_URL).toBe('/api/v1')
  })

  it('construye GET con query params, omite valores ausentes y parsea la respuesta', async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse([createResource()]))
    vi.stubGlobal('fetch', fetchMock)
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1/' })

    const resources = await client.get<ResourceResponse[]>('/resources', {
      query: {
        includeInactive: false,
        from: '2027-01-10',
        to: '2027-01-16',
        ignored: undefined,
        omitted: null,
      },
    })

    expect(resources).toHaveLength(1)
    expect(resources[0].id).toBe(RESOURCE_ID)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(
      'http://api.test/api/v1/resources?includeInactive=false&from=2027-01-10&to=2027-01-16',
    )
    expect(init.method).toBe('GET')
    expect(init.body).toBeUndefined()
    expect(init.headers).toMatchObject({ Accept: 'application/json' })
    expect(init.signal).toBeInstanceOf(AbortSignal)
  })

  it('envía JSON en POST y acepta respuestas 201', async () => {
    const booking = createBooking()
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(booking, 201))
    vi.stubGlobal('fetch', fetchMock)
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })
    const request: CreateBookingRequest = {
      resourceId: RESOURCE_ID,
      startAt: booking.startAt,
      clientName: booking.clientName,
      email: booking.email,
      phone: booking.phone,
      note: booking.note,
    }

    const created = await client.post<typeof booking>('/bookings', request)

    expect(created.id).toBe(booking.id)
    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(init.method).toBe('POST')
    expect(init.headers).toMatchObject({
      Accept: 'application/json',
      'Content-Type': 'application/json',
    })
    expect(init.body).toBe(JSON.stringify(request))
  })

  it('serializa correctamente peticiones de recurso con horario semanal', async () => {
    const resource = createResource()
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(resource, 201))
    vi.stubGlobal('fetch', fetchMock)
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })
    const request: CreateResourceRequest = {
      name: resource.name,
      type: resource.type,
      capacity: resource.capacity,
      location: resource.location,
      description: resource.description,
      timezone: resource.timezone,
      slotDurationMinutes: resource.slotDurationMinutes,
      bufferMinutes: resource.bufferMinutes,
      schedule: [createScheduleWindow()],
    }

    await client.post<ResourceResponse>('/resources', request)

    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(JSON.parse(init.body as string)).toEqual(request)
  })

  it('normaliza 400 con errors[] y conserva los errores de campo', async () => {
    const payload = createBadRequestError()
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse(payload, 400)))
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })

    const promise = client.post<never>('/bookings', { email: 'incorrecto' })

    await expect(promise).rejects.toMatchObject({
      name: 'ApiRequestError',
      status: 400,
      code: 'VALIDATION_ERROR',
      message: getErrorMessage('VALIDATION_ERROR'),
      path: payload.path,
      errors: payload.errors,
      suggestedSlot: null,
    })
    await expect(promise).rejects.toBeInstanceOf(ApiRequestError)
  })

  it('normaliza 404 sin datos de otra entidad', async () => {
    const payload = createNotFoundError()
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse(payload, 404)))
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })

    await expect(client.get<never>(`/resources/${RESOURCE_ID}`)).rejects.toMatchObject({
      status: 404,
      code: 'RESOURCE_NOT_FOUND',
      message: getErrorMessage('RESOURCE_NOT_FOUND'),
      path: payload.path,
    })
  })

  it('normaliza 409 con suggestedSlot y mensaje específico de conflicto', async () => {
    const payload = createConflictError()
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse(payload, 409)))
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })

    await expect(client.post<never>('/bookings', {})).rejects.toMatchObject({
      status: 409,
      code: 'SLOT_NOT_AVAILABLE',
      message: getErrorMessage('SLOT_NOT_AVAILABLE'),
      suggestedSlot: payload.suggestedSlot,
    })
  })

  it('normaliza 409 de límite pendiente por email sin suggestedSlot', async () => {
    const payload = createConflictError({
      code: 'PENDING_BOOKING_LIMIT_EXCEEDED',
      message: 'Detalle técnico del servidor',
      suggestedSlot: undefined,
    })
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse(payload, 409)))
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })

    await expect(client.post<never>('/bookings', {})).rejects.toMatchObject({
      status: 409,
      code: 'PENDING_BOOKING_LIMIT_EXCEEDED',
      message: expect.stringContaining('reserva pendiente'),
      suggestedSlot: null,
    })
  })

  it('normaliza 500 sin filtrar detalles internos', async () => {
    const payload = createServerError({ message: 'secret internal detail' })
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse(payload, 500)))
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })

    const promise = client.get<never>('/resources')

    await expect(promise).rejects.toMatchObject({
      status: 500,
      code: 'INTERNAL_ERROR',
      message: getErrorMessage('INTERNAL_ERROR'),
    })
    await expect(promise).rejects.not.toThrow('secret internal detail')
  })

  it('clasifica errores de red como ApiRequestError recuperable', async () => {
    const networkError = new TypeError('Failed to fetch')
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(networkError))
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })

    await expect(client.get<never>('/resources')).rejects.toMatchObject({
      name: 'ApiRequestError',
      status: null,
      code: 'NETWORK_ERROR',
      message: getErrorMessage('NETWORK_ERROR'),
      path: '/resources',
      cause: networkError,
    })
  })

  it('clasifica timeout como error de red sin esperas reales', async () => {
    vi.useFakeTimers()
    const fetchMock = vi.fn(
      (_url: string, init?: RequestInit) =>
        new Promise<Response>((_resolve, reject) => {
          const signal = init?.signal
          const abort = () => reject(new DOMException('Aborted', 'AbortError'))
          if (signal?.aborted) {
            abort()
          } else {
            signal?.addEventListener('abort', abort, { once: true })
          }
        }),
    )
    vi.stubGlobal('fetch', fetchMock)
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1', timeoutMs: 1000 })

    const promise = client.get<never>('/slow')
    const assertion = expect(promise).rejects.toMatchObject({
      name: 'ApiRequestError',
      status: null,
      code: 'NETWORK_ERROR',
      message: expect.stringContaining('tardó'),
    })
    await vi.advanceTimersByTimeAsync(1000)
    await assertion
  })

  it('marca una respuesta 2xx con JSON inválido como UNEXPECTED_RESPONSE', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(invalidJsonResponse(200)))
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })

    await expect(client.get<never>('/resources')).rejects.toMatchObject({
      status: 200,
      code: 'UNEXPECTED_RESPONSE',
      message: getErrorMessage('UNEXPECTED_RESPONSE'),
    })
  })

  it('normaliza un error HTTP sin JSON válido según el estado', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(invalidJsonResponse(503)))
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })

    await expect(client.get<never>('/resources')).rejects.toMatchObject({
      status: 503,
      code: 'INTERNAL_ERROR',
      message: getErrorMessage('INTERNAL_ERROR'),
    })
  })

  it('propaga la cancelación del AbortSignal del llamador sin convertirla en error de API', async () => {
    const controller = new AbortController()
    controller.abort()
    const abortError = new DOMException('The operation was aborted.', 'AbortError')
    const fetchMock = vi.fn().mockRejectedValue(abortError)
    vi.stubGlobal('fetch', fetchMock)
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })

    const promise = client.get<never>('/bookings/1', { signal: controller.signal })

    await expect(promise).rejects.toMatchObject({ name: 'AbortError' })
    await expect(promise).rejects.not.toBeInstanceOf(ApiRequestError)
    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(init.signal?.aborted).toBe(true)
  })

  it('usa el mensaje del servidor solo si el código es desconocido y no hay catálogo', async () => {
    const payload = {
      timestamp: '2027-01-09T09:00:00Z',
      status: 418,
      code: 'UNKNOWN_DOMAIN_ERROR',
      message: 'Mensaje específico del dominio.',
      path: '/api/v1/custom',
    } satisfies ApiError
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse(payload, 418)))
    const client = new ApiClient({ baseUrl: 'http://api.test/api/v1' })

    await expect(client.get<never>('/custom')).rejects.toMatchObject({
      status: 418,
      code: 'UNKNOWN_DOMAIN_ERROR',
      message: 'Mensaje específico del dominio.',
    })
  })
})

describe('utilidades de errores', () => {
  it('asocia el primer error por campo y separa los campos no visibles', () => {
    const errors = [
      { field: 'email', message: 'El email no es válido.' },
      { field: 'email', message: 'El email es obligatorio.' },
      { field: 'schedule[0].openingTime', message: 'La hora de apertura es obligatoria.' },
    ]

    expect(fieldErrorMap(errors)).toEqual({
      email: 'El email no es válido.',
      'schedule[0].openingTime': 'La hora de apertura es obligatoria.',
    })
    expect(unmatchedFieldErrors(errors, ['email'])).toEqual([
      { field: 'schedule[0].openingTime', message: 'La hora de apertura es obligatoria.' },
    ])
  })

  it('proporciona mensajes por estado cuando no hay código conocido', () => {
    expect(getErrorMessage(undefined, 400)).toBe(getErrorMessage('VALIDATION_ERROR'))
    expect(getErrorMessage(undefined, 404)).toBe(getErrorMessage('NOT_FOUND'))
    expect(getErrorMessage(undefined, 409)).toBe(getErrorMessage('CONFLICT'))
    expect(getErrorMessage(undefined, 500)).toBe(getErrorMessage('INTERNAL_ERROR'))
    expect(getErrorMessage(undefined, 418, 'Mensaje alternativo.')).toBe('Mensaje alternativo.')
  })
})
