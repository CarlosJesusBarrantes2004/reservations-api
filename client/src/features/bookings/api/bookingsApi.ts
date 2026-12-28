import { apiClient } from '../../../shared/api/apiClient'
import type {
  AvailabilityResponse,
  BookingEventResponse,
  BookingResponse,
  CancelBookingRequest,
  ConfirmBookingRequest,
  CreateBookingRequest,
  RescheduleBookingRequest,
} from '../../../shared/api/types'

export function getAvailability(
  resourceId: string,
  from: string,
  to: string,
  signal?: AbortSignal,
): Promise<AvailabilityResponse> {
  return apiClient.get<AvailabilityResponse>(
    `/resources/${encodeURIComponent(resourceId)}/availability`,
    { query: { from, to }, signal },
  )
}

export function createBooking(
  request: CreateBookingRequest,
  signal?: AbortSignal,
): Promise<BookingResponse> {
  return apiClient.post<BookingResponse>('/bookings', request, { signal })
}

export function listBookings(
  resourceId: string,
  from: string,
  to: string,
  signal?: AbortSignal,
): Promise<BookingResponse[]> {
  return apiClient.get<BookingResponse[]>(
    `/resources/${encodeURIComponent(resourceId)}/bookings`,
    { query: { from, to }, signal },
  )
}

export function getBooking(
  bookingId: string,
  signal?: AbortSignal,
): Promise<BookingResponse> {
  return apiClient.get<BookingResponse>(
    `/bookings/${encodeURIComponent(bookingId)}`,
    { signal },
  )
}

export function getHistory(
  bookingId: string,
  signal?: AbortSignal,
): Promise<BookingEventResponse[]> {
  return apiClient.get<BookingEventResponse[]>(
    `/bookings/${encodeURIComponent(bookingId)}/history`,
    { signal },
  )
}

export function confirm(
  bookingId: string,
  request: ConfirmBookingRequest,
  signal?: AbortSignal,
): Promise<BookingResponse> {
  return apiClient.post<BookingResponse>(
    `/bookings/${encodeURIComponent(bookingId)}/confirm`,
    request,
    { signal },
  )
}

export function cancel(
  bookingId: string,
  request: CancelBookingRequest,
  signal?: AbortSignal,
): Promise<BookingResponse> {
  return apiClient.post<BookingResponse>(
    `/bookings/${encodeURIComponent(bookingId)}/cancel`,
    request,
    { signal },
  )
}

export function reschedule(
  bookingId: string,
  request: RescheduleBookingRequest,
  signal?: AbortSignal,
): Promise<BookingResponse> {
  return apiClient.post<BookingResponse>(
    `/bookings/${encodeURIComponent(bookingId)}/reschedule`,
    request,
    { signal },
  )
}
