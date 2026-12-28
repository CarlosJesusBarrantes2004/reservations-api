import type { FieldViolation, SuggestedSlot } from './types'

export const ERROR_MESSAGES = {
  VALIDATION_ERROR: 'Los datos de la solicitud no son válidos.',
  MALFORMED_REQUEST: 'La solicitud no tiene un formato válido.',
  INVALID_PARAMETER: 'Alguno de los parámetros de la consulta no es válido.',
  INVALID_SCHEDULE: 'El horario semanal no es válido.',
  RESOURCE_NOT_FOUND: 'No se encontró el recurso solicitado.',
  DUPLICATE_RESOURCE_NAME: 'Ya existe un recurso con ese nombre.',
  RESOURCE_HAS_FUTURE_BOOKINGS:
    'No se puede desactivar el recurso porque tiene reservas futuras pendientes o confirmadas.',
  RESOURCE_BUSY: 'El recurso está ocupado. Actualiza los datos e inténtalo de nuevo.',
  INTERNAL_ERROR: 'El servicio no está disponible en este momento. Inténtalo de nuevo.',
  BOOKING_NOT_FOUND: 'No se encontró la reserva solicitada.',
  INVALID_DATE_RANGE: 'El rango de fechas no es válido.',
  INVALID_SLOT: 'El turno seleccionado no es válido.',
  EMAIL_MISMATCH: 'El email no coincide con el registrado para la reserva.',
  RESOURCE_INACTIVE: 'El recurso está inactivo y no admite nuevas reservas.',
  SLOT_NOT_AVAILABLE: 'El turno seleccionado ya no está disponible.',
  PENDING_BOOKING_LIMIT_EXCEEDED:
    'El email ya tiene una reserva pendiente vigente. Confírmala, cancélala o espera a que expire antes de crear otra.',
  BOOKING_EXPIRED: 'La reserva ha vencido y ya no admite esta acción.',
  BOOKING_ALREADY_STARTED: 'La reserva ya ha comenzado y no admite esta acción.',
  INVALID_BOOKING_STATE: 'La reserva no permite esta acción en su estado actual.',
  NETWORK_ERROR: 'No se pudo conectar con el servicio. Comprueba tu conexión e inténtalo de nuevo.',
  UNEXPECTED_RESPONSE: 'El servicio devolvió una respuesta inesperada. Inténtalo de nuevo.',
  NOT_FOUND: 'No se encontró el recurso solicitado.',
  CONFLICT: 'La operación entra en conflicto con el estado actual. Actualiza los datos e inténtalo de nuevo.',
} as const

const HTTP_ERROR_CODES: Readonly<Record<number, keyof typeof ERROR_MESSAGES>> = {
  400: 'VALIDATION_ERROR',
  404: 'NOT_FOUND',
  409: 'CONFLICT',
  500: 'INTERNAL_ERROR',
}

export interface ApiRequestErrorInit {
  status: number | null
  code: string
  message?: string
  errors?: readonly FieldViolation[]
  suggestedSlot?: SuggestedSlot | null
  path?: string | null
  cause?: unknown
}

export class ApiRequestError extends Error {
  readonly status: number | null
  readonly code: string
  readonly errors: FieldViolation[]
  readonly suggestedSlot: SuggestedSlot | null
  readonly path: string | null
  readonly cause?: unknown

  constructor(init: ApiRequestErrorInit) {
    super(init.message ?? getErrorMessage(init.code, init.status))
    this.name = 'ApiRequestError'
    this.status = init.status
    this.code = init.code
    this.errors = init.errors ? init.errors.map((error) => ({ ...error })) : []
    this.suggestedSlot = init.suggestedSlot ? { ...init.suggestedSlot } : null
    this.path = init.path ?? null
    if (init.cause !== undefined) {
      this.cause = init.cause
    }
  }

  get isNetworkError(): boolean {
    return this.status === null
  }

  get isServerError(): boolean {
    return this.status !== null && this.status >= 500
  }
}

export function getErrorMessage(
  code?: string | null,
  status?: number | null,
  fallback?: string | null,
): string {
  const normalizedCode = code?.trim()
  if (normalizedCode && normalizedCode in ERROR_MESSAGES) {
    return ERROR_MESSAGES[normalizedCode as keyof typeof ERROR_MESSAGES]
  }

  const normalizedFallback = fallback?.trim()
  if (normalizedFallback) {
    return normalizedFallback
  }

  if (status != null) {
    const httpCode = HTTP_ERROR_CODES[status]
    if (httpCode) {
      return ERROR_MESSAGES[httpCode]
    }
    if (status >= 500) {
      return ERROR_MESSAGES.INTERNAL_ERROR
    }
  }

  return ERROR_MESSAGES.UNEXPECTED_RESPONSE
}

export function normalizeApiRequestError(
  status: number,
  payload: unknown,
  requestPath: string,
): ApiRequestError {
  const record = isRecord(payload) ? payload : null
  const code = nonEmptyString(record?.code) ?? fallbackCodeForStatus(status)
  const serverMessage = nonEmptyString(record?.message)
  const errors = parseFieldViolations(record?.errors)
  const suggestedSlot = parseSuggestedSlot(record?.suggestedSlot)
  const path = nonEmptyString(record?.path) ?? requestPath

  return new ApiRequestError({
    status,
    code,
    message: getErrorMessage(code, status, serverMessage),
    errors,
    suggestedSlot,
    path,
  })
}

export function fieldErrorMap(errors: readonly FieldViolation[]): Record<string, string> {
  return errors.reduce<Record<string, string>>((result, violation) => {
    const field = violation.field.trim()
    if (field && !(field in result)) {
      result[field] = violation.message
    }
    return result
  }, {})
}

export function unmatchedFieldErrors(
  errors: readonly FieldViolation[],
  visibleFields: Iterable<string>,
): FieldViolation[] {
  const knownFields = new Set(visibleFields)
  return errors.filter((error) => !knownFields.has(error.field))
}

function fallbackCodeForStatus(status: number): string {
  if (HTTP_ERROR_CODES[status]) {
    return HTTP_ERROR_CODES[status]
  }
  return status >= 500 ? 'INTERNAL_ERROR' : 'UNEXPECTED_RESPONSE'
}

function parseFieldViolations(value: unknown): FieldViolation[] {
  if (!Array.isArray(value)) {
    return []
  }
  return value.flatMap((item) => {
    if (!isRecord(item)) {
      return []
    }
    const field = nonEmptyString(item.field)
    const message = nonEmptyString(item.message)
    return field !== null && message !== null ? [{ field, message }] : []
  })
}

function parseSuggestedSlot(value: unknown): SuggestedSlot | null {
  if (!isRecord(value)) {
    return null
  }
  const startAt = nonEmptyString(value.startAt)
  const endAt = nonEmptyString(value.endAt)
  return startAt !== null && endAt !== null ? { startAt, endAt } : null
}

function nonEmptyString(value: unknown): string | null {
  return typeof value === 'string' && value.trim() ? value.trim() : null
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}
