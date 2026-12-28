import { describe, expect, it } from 'vitest'
import {
  formatBookingTransition,
  getBookingEventLabel,
  getBookingStatusLabel,
  getDayLabel,
  getErrorMessage,
  getResourceStatusLabel,
  getResourceTypeLabel,
} from './labels'

describe('labels', () => {
  it('traduce los tipos de recurso al español', () => {
    expect(getResourceTypeLabel('COURT')).toBe('Cancha')
    expect(getResourceTypeLabel('CONSULTING_ROOM')).toBe('Consultorio')
    expect(getResourceTypeLabel('BARBER')).toBe('Barbería')
    expect(getResourceTypeLabel('WORKSHOP')).toBe('Taller')
    expect(getResourceTypeLabel('OTHER')).toBe('Otro')
  })

  it('traduce los días de la semana al español', () => {
    expect(getDayLabel('MONDAY')).toBe('Lunes')
    expect(getDayLabel('TUESDAY')).toBe('Martes')
    expect(getDayLabel('WEDNESDAY')).toBe('Miércoles')
    expect(getDayLabel('THURSDAY')).toBe('Jueves')
    expect(getDayLabel('FRIDAY')).toBe('Viernes')
    expect(getDayLabel('SATURDAY')).toBe('Sábado')
    expect(getDayLabel('SUNDAY')).toBe('Domingo')
  })

  it('traduce los estados de recurso y de reserva', () => {
    expect(getResourceStatusLabel(true)).toBe('Activo')
    expect(getResourceStatusLabel(false)).toBe('Inactivo')
    expect(getBookingStatusLabel('PENDING')).toBe('PENDIENTE')
    expect(getBookingStatusLabel('CONFIRMED')).toBe('CONFIRMADA')
    expect(getBookingStatusLabel('CANCELLED')).toBe('CANCELADA')
    expect(getBookingStatusLabel('EXPIRED')).toBe('VENCIDA')
  })

  it('traduce todos los tipos de evento del historial', () => {
    expect(getBookingEventLabel('CREATED')).toBe('Reserva creada')
    expect(getBookingEventLabel('CONFIRMED')).toBe('Reserva confirmada')
    expect(getBookingEventLabel('CANCELLED')).toBe('Reserva cancelada')
    expect(getBookingEventLabel('RESCHEDULED')).toBe('Reserva reprogramada')
    expect(getBookingEventLabel('EXPIRED')).toBe('Reserva vencida')
  })

  it('describe transiciones de estado con etiquetas legibles', () => {
    expect(formatBookingTransition(null, 'PENDING')).toBe('PENDIENTE')
    expect(formatBookingTransition('PENDING', 'CONFIRMED')).toBe('PENDIENTE → CONFIRMADA')
    expect(formatBookingTransition('CONFIRMED', 'CANCELLED')).toBe('CONFIRMADA → CANCELADA')
  })

  it('proporciona mensajes claros en español para códigos de dominio y errores de red', () => {
    expect(getErrorMessage('SLOT_NOT_AVAILABLE')).toBe(
      'El turno seleccionado ya no está disponible.',
    )
    expect(getErrorMessage('PENDING_BOOKING_LIMIT_EXCEEDED')).toContain('reserva pendiente')
    expect(getErrorMessage('EMAIL_MISMATCH')).toContain('email')
    expect(getErrorMessage('NETWORK_ERROR')).toContain('conectar')
    expect(getErrorMessage(undefined, 404)).toContain('No se encontró')
  })
})
