import type {
  BookingEventType,
  BookingStatus,
  DayOfWeek,
  ResourceType,
} from '../api/types'

export { getErrorMessage } from '../api/errors'

const RESOURCE_TYPE_LABELS: Record<ResourceType, string> = {
  COURT: 'Cancha',
  CONSULTING_ROOM: 'Consultorio',
  BARBER: 'Barbería',
  WORKSHOP: 'Taller',
  OTHER: 'Otro',
}

const DAY_LABELS: Record<DayOfWeek, string> = {
  MONDAY: 'Lunes',
  TUESDAY: 'Martes',
  WEDNESDAY: 'Miércoles',
  THURSDAY: 'Jueves',
  FRIDAY: 'Viernes',
  SATURDAY: 'Sábado',
  SUNDAY: 'Domingo',
}

const BOOKING_STATUS_LABELS: Record<BookingStatus, string> = {
  PENDING: 'PENDIENTE',
  CONFIRMED: 'CONFIRMADA',
  CANCELLED: 'CANCELADA',
  EXPIRED: 'VENCIDA',
}

const BOOKING_EVENT_LABELS: Record<BookingEventType, string> = {
  CREATED: 'Reserva creada',
  CONFIRMED: 'Reserva confirmada',
  CANCELLED: 'Reserva cancelada',
  RESCHEDULED: 'Reserva reprogramada',
  EXPIRED: 'Reserva vencida',
}

export function getResourceTypeLabel(type: ResourceType): string {
  return RESOURCE_TYPE_LABELS[type]
}

export function getDayLabel(day: DayOfWeek): string {
  return DAY_LABELS[day]
}

export function getResourceStatusLabel(active: boolean): string {
  return active ? 'Activo' : 'Inactivo'
}

export function getBookingStatusLabel(status: BookingStatus): string {
  return BOOKING_STATUS_LABELS[status]
}

export function getBookingEventLabel(eventType: BookingEventType): string {
  return BOOKING_EVENT_LABELS[eventType]
}

export function formatBookingTransition(
  fromStatus: BookingStatus | null,
  toStatus: BookingStatus,
): string {
  const destination = getBookingStatusLabel(toStatus)
  if (fromStatus === null) {
    return destination
  }
  return `${getBookingStatusLabel(fromStatus)} → ${destination}`
}
