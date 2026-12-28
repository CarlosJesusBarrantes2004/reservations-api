import { describe, expect, it, vi } from 'vitest'
import {
  createConflictError,
  createResource as createResourceFixture,
  createResourceSummary,
  createScheduleWindow,
  OTHER_RESOURCE_ID,
  RESOURCE_ID,
} from '../../../test/fixtures'
import { ApiRequestError } from '../../../shared/api/errors'
import type { CreateResourceRequest } from '../../../shared/api/types'
import {
  createResource,
  deactivateResource,
  getResource,
  listResources,
} from './resourcesApi'

function jsonResponse(body: unknown, status = 200): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: vi.fn().mockResolvedValue(body),
  } as unknown as Response
}

describe('resourcesApi', () => {
  it('lista recursos activos por defecto con includeInactive=false', async () => {
    const resources = [createResourceSummary()]
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(resources))
    vi.stubGlobal('fetch', fetchMock)

    const result = await listResources()

    expect(result).toEqual(resources)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/v1/resources?includeInactive=false')
    expect(init.method).toBe('GET')
  })

  it('solicita también los recursos inactivos cuando includeInactive es true', async () => {
    const resources = [
      createResourceSummary(),
      createResourceSummary({ id: OTHER_RESOURCE_ID, name: 'Taller Sur', active: false }),
    ]
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(resources))
    vi.stubGlobal('fetch', fetchMock)

    const result = await listResources(true)

    expect(result).toEqual(resources)
    const [url] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/v1/resources?includeInactive=true')
  })

  it('obtiene el detalle de un recurso por su identificador', async () => {
    const resource = createResourceFixture()
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(resource))
    vi.stubGlobal('fetch', fetchMock)

    const result = await getResource(RESOURCE_ID)

    expect(result).toEqual(resource)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(`/api/v1/resources/${RESOURCE_ID}`)
    expect(init.method).toBe('GET')
  })

  it('crea un recurso enviando el cuerpo JSON completo y acepta 201', async () => {
    const resource = createResourceFixture()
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
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(resource, 201))
    vi.stubGlobal('fetch', fetchMock)

    const result = await createResource(request)

    expect(result).toEqual(resource)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/v1/resources')
    expect(init.method).toBe('POST')
    expect(init.headers).toMatchObject({
      Accept: 'application/json',
      'Content-Type': 'application/json',
    })
    expect(JSON.parse(init.body as string)).toEqual(request)
  })

  it('desactiva un recurso con POST sin cuerpo', async () => {
    const resource = createResourceFixture({
      active: false,
      deactivatedAt: '2027-01-09T10:00:00Z',
    })
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(resource))
    vi.stubGlobal('fetch', fetchMock)

    const result = await deactivateResource(RESOURCE_ID)

    expect(result).toEqual(resource)
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(`/api/v1/resources/${RESOURCE_ID}/deactivate`)
    expect(init.method).toBe('POST')
    expect(init.body).toBeUndefined()
    expect(init.headers).not.toHaveProperty('Content-Type')
  })

  it('propaga el conflicto de desactivación como ApiRequestError normalizado', async () => {
    const payload = createConflictError({
      status: 409,
      code: 'RESOURCE_HAS_FUTURE_BOOKINGS',
      message: 'El recurso tiene reservas futuras.',
      suggestedSlot: undefined,
      path: `/api/v1/resources/${RESOURCE_ID}/deactivate`,
    })
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse(payload, 409)))

    const promise = deactivateResource(RESOURCE_ID)

    await expect(promise).rejects.toBeInstanceOf(ApiRequestError)
    await expect(promise).rejects.toMatchObject({
      status: 409,
      code: 'RESOURCE_HAS_FUTURE_BOOKINGS',
      message: expect.stringContaining('reservas futuras'),
    })
  })
})
