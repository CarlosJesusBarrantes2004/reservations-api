export const RESOURCE_ID = '11111111-1111-4111-8111-111111111111'
export const OTHER_RESOURCE_ID = '22222222-2222-4222-8222-222222222222'
export const BOOKING_ID = '33333333-3333-4333-8333-333333333333'
export const OTHER_BOOKING_ID = '44444444-4444-4444-8444-444444444444'

export const INSTANT = '2027-01-10T09:00:00Z'
export const END_INSTANT = '2027-01-10T10:00:00Z'
export const SECOND_INSTANT = '2027-01-10T11:00:00Z'
export const SECOND_END_INSTANT = '2027-01-10T12:00:00Z'

export interface ScheduleWindowFixture {
  dayOfWeek: 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY'
  openingTime: string
  closingTime: string
}

export interface ResourceSummaryFixture {
  id: string
  name: string
  type: 'COURT' | 'CONSULTING_ROOM' | 'BARBER' | 'WORKSHOP' | 'OTHER'
  capacity: number
  active: boolean
}

export interface ResourceFixture extends ResourceSummaryFixture {
  location: string | null
  description: string | null
  timezone: string
  slotDurationMinutes: number
  bufferMinutes: number
  schedule: ScheduleWindowFixture[]
  createdAt: string
  updatedAt: string
  deactivatedAt: string | null
  activatedAt: string | null
}

export interface SlotAvailabilityFixture {
  startAt: string
  endAt: string
  available: boolean
}

export interface AvailabilityFixture {
  resourceId: string
  from: string
  to: string
  slots: SlotAvailabilityFixture[]
}

export interface BookingFixture {
  id: string
  startAt: string
  endAt: string
  status: 'PENDING' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED'
  clientName: string
  email: string
  phone: string | null
  note: string | null
  expiresAt: string | null
  expiredAt: string | null
  createdAt: string
  confirmedAt: string | null
  cancelledAt: string | null
  reprogrammedAt: string | null
  previousStartAt: string | null
  previousEndAt: string | null
}

export interface BookingEventFixture {
  eventType: 'CREATED' | 'CONFIRMED' | 'CANCELLED' | 'RESCHEDULED' | 'EXPIRED'
  occurredAt: string
  fromStatus: BookingFixture['status'] | null
  toStatus: BookingFixture['status']
  startAt: string
  endAt: string
  previousStartAt: string | null
  previousEndAt: string | null
}

export interface FieldViolationFixture {
  field: string
  message: string
}

export interface SuggestedSlotFixture {
  startAt: string
  endAt: string
}

export interface ApiErrorFixture {
  timestamp: string
  status: number
  code: string
  message: string
  path: string
  errors?: FieldViolationFixture[]
  suggestedSlot?: SuggestedSlotFixture
}

export const createScheduleWindow = (
  overrides: Partial<ScheduleWindowFixture> = {},
): ScheduleWindowFixture => ({
  dayOfWeek: 'MONDAY',
  openingTime: '09:00',
  closingTime: '18:00',
  ...overrides,
})

export const createResourceSummary = (
  overrides: Partial<ResourceSummaryFixture> = {},
): ResourceSummaryFixture => ({
  id: RESOURCE_ID,
  name: 'Cancha Central',
  type: 'COURT',
  capacity: 10,
  active: true,
  ...overrides,
})

export const createResource = (overrides: Partial<ResourceFixture> = {}): ResourceFixture => ({
  ...createResourceSummary(),
  location: 'Sector Norte',
  description: 'Cancha techada con iluminación.',
  timezone: 'Europe/Madrid',
  slotDurationMinutes: 60,
  bufferMinutes: 15,
  schedule: [
    createScheduleWindow({ dayOfWeek: 'MONDAY' }),
    createScheduleWindow({ dayOfWeek: 'TUESDAY' }),
    createScheduleWindow({ dayOfWeek: 'WEDNESDAY' }),
    createScheduleWindow({ dayOfWeek: 'THURSDAY' }),
    createScheduleWindow({ dayOfWeek: 'FRIDAY' }),
  ],
  createdAt: '2026-12-01T08:00:00Z',
  updatedAt: '2026-12-01T08:00:00Z',
  deactivatedAt: null,
  activatedAt: null,
  ...overrides,
})

export const createSlotAvailability = (
  overrides: Partial<SlotAvailabilityFixture> = {},
): SlotAvailabilityFixture => ({
  startAt: INSTANT,
  endAt: END_INSTANT,
  available: true,
  ...overrides,
})

export const createAvailability = (
  overrides: Partial<AvailabilityFixture> = {},
): AvailabilityFixture => ({
  resourceId: RESOURCE_ID,
  from: '2027-01-10',
  to: '2027-01-16',
  slots: [
    createSlotAvailability(),
    createSlotAvailability({
      startAt: SECOND_INSTANT,
      endAt: SECOND_END_INSTANT,
      available: false,
    }),
  ],
  ...overrides,
})

export const createBooking = (overrides: Partial<BookingFixture> = {}): BookingFixture => ({
  id: BOOKING_ID,
  startAt: INSTANT,
  endAt: END_INSTANT,
  status: 'PENDING',
  clientName: 'Ana Pérez',
  email: 'ana@example.com',
  phone: '+34 600 123 456',
  note: 'Primera reserva',
  expiresAt: '2027-01-09T09:05:00Z',
  expiredAt: null,
  createdAt: '2027-01-09T09:00:00Z',
  confirmedAt: null,
  cancelledAt: null,
  reprogrammedAt: null,
  previousStartAt: null,
  previousEndAt: null,
  ...overrides,
})

export const createBookingEvent = (
  overrides: Partial<BookingEventFixture> = {},
): BookingEventFixture => ({
  eventType: 'CREATED',
  occurredAt: '2027-01-09T09:00:00Z',
  fromStatus: null,
  toStatus: 'PENDING',
  startAt: INSTANT,
  endAt: END_INSTANT,
  previousStartAt: null,
  previousEndAt: null,
  ...overrides,
})

export const createApiError = (overrides: Partial<ApiErrorFixture> = {}): ApiErrorFixture => ({
  timestamp: '2027-01-09T09:00:00Z',
  status: 400,
  code: 'VALIDATION_ERROR',
  message: 'Los datos de la solicitud no son válidos.',
  path: '/api/v1/bookings',
  ...overrides,
})

export const createBadRequestError = (
  overrides: Partial<ApiErrorFixture> = {},
): ApiErrorFixture =>
  createApiError({
    status: 400,
    code: 'VALIDATION_ERROR',
    errors: [{ field: 'email', message: 'El email no tiene un formato válido.' }],
    ...overrides,
  })

export const createNotFoundError = (
  overrides: Partial<ApiErrorFixture> = {},
): ApiErrorFixture =>
  createApiError({
    status: 404,
    code: 'RESOURCE_NOT_FOUND',
    message: 'No se encontró el recurso solicitado.',
    path: `/api/v1/resources/${RESOURCE_ID}`,
    ...overrides,
  })

export const createConflictError = (
  overrides: Partial<ApiErrorFixture> = {},
): ApiErrorFixture =>
  createApiError({
    status: 409,
    code: 'SLOT_NOT_AVAILABLE',
    message: 'El turno seleccionado ya no está disponible.',
    suggestedSlot: {
      startAt: SECOND_INSTANT,
      endAt: SECOND_END_INSTANT,
    },
    ...overrides,
  })

export const createServerError = (overrides: Partial<ApiErrorFixture> = {}): ApiErrorFixture =>
  createApiError({
    status: 500,
    code: 'INTERNAL_ERROR',
    message: 'No se pudo completar la solicitud.',
    ...overrides,
  })
