export type ResourceType = 'COURT' | 'CONSULTING_ROOM' | 'BARBER' | 'WORKSHOP' | 'OTHER'

export type DayOfWeek =
  | 'MONDAY'
  | 'TUESDAY'
  | 'WEDNESDAY'
  | 'THURSDAY'
  | 'FRIDAY'
  | 'SATURDAY'
  | 'SUNDAY'

export type BookingStatus = 'PENDING' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED'

export type BookingEventType = 'CREATED' | 'CONFIRMED' | 'CANCELLED' | 'RESCHEDULED' | 'EXPIRED'

export interface ScheduleWindowResponse {
  dayOfWeek: DayOfWeek
  openingTime: string
  closingTime: string
}

export interface ResourceSummaryResponse {
  id: string
  name: string
  type: ResourceType
  capacity: number
  active: boolean
}

export interface ResourceResponse extends ResourceSummaryResponse {
  location: string | null
  description: string | null
  timezone: string
  slotDurationMinutes: number
  bufferMinutes: number
  schedule: ScheduleWindowResponse[]
  createdAt: string
  updatedAt: string
  deactivatedAt: string | null
  activatedAt: string | null
}

export interface ScheduleWindowRequest {
  dayOfWeek: DayOfWeek
  openingTime: string
  closingTime: string
}

export interface CreateResourceRequest {
  name: string
  type: ResourceType
  capacity: number
  location?: string | null
  description?: string | null
  timezone: string
  slotDurationMinutes: number
  bufferMinutes: number
  schedule: ScheduleWindowRequest[]
}

export interface SlotAvailabilityResponse {
  startAt: string
  endAt: string
  available: boolean
}

export interface AvailabilityResponse {
  resourceId: string
  from: string
  to: string
  slots: SlotAvailabilityResponse[]
}

export interface CreateBookingRequest {
  resourceId: string
  startAt: string
  clientName: string
  email: string
  phone?: string | null
  note?: string | null
}

export interface ConfirmBookingRequest {
  email: string
}

export interface CancelBookingRequest {
  email: string
}

export interface RescheduleBookingRequest {
  startAt: string
  email: string
}

export interface BookingResponse {
  id: string
  startAt: string
  endAt: string
  status: BookingStatus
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

export interface BookingEventResponse {
  eventType: BookingEventType
  occurredAt: string
  fromStatus: BookingStatus | null
  toStatus: BookingStatus
  startAt: string
  endAt: string
  previousStartAt: string | null
  previousEndAt: string | null
}

export interface FieldViolation {
  field: string
  message: string
}

export interface SuggestedSlot {
  startAt: string
  endAt: string
}

export interface ApiError {
  timestamp: string
  status: number
  code: string
  message: string
  path: string
  errors?: FieldViolation[]
  suggestedSlot?: SuggestedSlot | null
}
