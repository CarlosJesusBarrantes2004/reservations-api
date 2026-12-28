import { ApiRequestError, normalizeApiRequestError } from './errors'

export const DEFAULT_API_BASE_URL = '/api/v1'
export const DEFAULT_TIMEOUT_MS = 15_000

type HttpMethod = 'GET' | 'POST'
type QueryParamValue = string | number | boolean | null | undefined

export interface ApiRequestOptions {
  method?: HttpMethod
  query?: Record<string, QueryParamValue>
  body?: unknown
  signal?: AbortSignal
  headers?: Record<string, string>
  timeoutMs?: number
}

export interface ApiClientOptions {
  baseUrl?: string
  timeoutMs?: number
}

export class ApiClient {
  private readonly baseUrl: string
  private readonly timeoutMs: number

  constructor(options: ApiClientOptions = {}) {
    this.baseUrl = resolveApiBaseUrl(options.baseUrl)
    this.timeoutMs = options.timeoutMs ?? DEFAULT_TIMEOUT_MS
  }

  get<T>(
    path: string,
    options: Omit<ApiRequestOptions, 'method' | 'body'> = {},
  ): Promise<T> {
    return this.request<T>(path, { ...options, method: 'GET' })
  }

  post<T>(
    path: string,
    body?: unknown,
    options: Omit<ApiRequestOptions, 'method' | 'body'> = {},
  ): Promise<T> {
    return this.request<T>(path, { ...options, method: 'POST', body })
  }

  async request<T>(path: string, options: ApiRequestOptions = {}): Promise<T> {
    const method = options.method ?? 'GET'
    const url = buildUrl(this.baseUrl, path, options.query)
    const headers: Record<string, string> = {
      Accept: 'application/json',
      ...options.headers,
    }
    let body: BodyInit | undefined
    if (options.body !== undefined && method !== 'GET') {
      if (!hasHeader(headers, 'Content-Type')) {
        headers['Content-Type'] = 'application/json'
      }
      body = JSON.stringify(options.body)
    }

    const controller = new AbortController()
    const callerSignal = options.signal
    let timedOut = false
    let timeoutId: ReturnType<typeof setTimeout> | undefined
    const abortFromCaller = () => controller.abort(callerSignal?.reason)

    if (callerSignal) {
      if (callerSignal.aborted) {
        abortFromCaller()
      } else {
        callerSignal.addEventListener('abort', abortFromCaller, { once: true })
      }
    }

    const timeoutMs = options.timeoutMs ?? this.timeoutMs
    if (timeoutMs > 0) {
      timeoutId = setTimeout(() => {
        timedOut = true
        controller.abort()
      }, timeoutMs)
    }

    try {
      const response = await fetch(url, {
        method,
        headers,
        body,
        signal: controller.signal,
      })

      if (!response.ok) {
        let payload: unknown
        try {
          payload = await response.json()
        } catch (error) {
          if (timedOut) {
            throw timeoutError(path, error)
          }
          if (callerSignal?.aborted) {
            throw error
          }
          payload = undefined
        }
        throw normalizeApiRequestError(response.status, payload, path)
      }

      try {
        return (await response.json()) as T
      } catch (error) {
        if (callerSignal?.aborted) {
          throw error
        }
        if (timedOut) {
          throw timeoutError(path, error)
        }
        throw new ApiRequestError({
          status: response.status,
          code: 'UNEXPECTED_RESPONSE',
          path,
        })
      }
    } catch (error) {
      if (error instanceof ApiRequestError) {
        throw error
      }
      if (timedOut) {
        throw timeoutError(path, error)
      }
      if (callerSignal?.aborted) {
        throw error
      }
      throw new ApiRequestError({
        status: null,
        code: 'NETWORK_ERROR',
        path,
        cause: error,
      })
    } finally {
      if (timeoutId !== undefined) {
        clearTimeout(timeoutId)
      }
      callerSignal?.removeEventListener('abort', abortFromCaller)
    }
  }
}

export const apiClient = new ApiClient()

function resolveApiBaseUrl(explicitBaseUrl?: string): string {
  const configured = explicitBaseUrl ?? import.meta.env.VITE_API_BASE_URL
  if (typeof configured === 'string' && configured.trim()) {
    return configured.trim().replace(/\/+$/, '')
  }
  return DEFAULT_API_BASE_URL
}

function buildUrl(
  baseUrl: string,
  path: string,
  query?: Record<string, QueryParamValue>,
): string {
  const normalizedPath = path.startsWith('/') ? path : `/${path}`
  const queryString = buildQueryString(query)
  return `${baseUrl}${normalizedPath}${queryString}`
}

function buildQueryString(query?: Record<string, QueryParamValue>): string {
  if (!query) {
    return ''
  }
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null) {
      params.set(key, String(value))
    }
  }
  const serialized = params.toString()
  return serialized ? `?${serialized}` : ''
}

function hasHeader(headers: Record<string, string>, expectedName: string): boolean {
  const expected = expectedName.toLowerCase()
  return Object.keys(headers).some((name) => name.toLowerCase() === expected)
}

function timeoutError(path: string, cause: unknown): ApiRequestError {
  return new ApiRequestError({
    status: null,
    code: 'NETWORK_ERROR',
    message: 'El servicio tardó demasiado en responder. Inténtalo de nuevo.',
    path,
    cause,
  })
}
