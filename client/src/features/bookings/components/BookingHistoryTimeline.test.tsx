import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { BookingEventResponse } from '../../../shared/api/types'
import {
  createBookingEvent,
  END_INSTANT,
  INSTANT,
  SECOND_END_INSTANT,
  SECOND_INSTANT,
} from '../../../test/fixtures'
import { BookingHistoryTimeline } from './BookingHistoryTimeline'

function historyFixture(): BookingEventResponse[] {
  return [
    createBookingEvent({
      eventType: 'CREATED',
      occurredAt: '2027-01-09T09:00:00Z',
      fromStatus: null,
      toStatus: 'PENDING',
      startAt: INSTANT,
      endAt: END_INSTANT,
    }),
    createBookingEvent({
      eventType: 'CONFIRMED',
      occurredAt: '2027-01-09T09:00:00Z',
      fromStatus: 'PENDING',
      toStatus: 'CONFIRMED',
      startAt: INSTANT,
      endAt: END_INSTANT,
    }),
    createBookingEvent({
      eventType: 'RESCHEDULED',
      occurredAt: '2027-01-09T10:30:00Z',
      fromStatus: 'CONFIRMED',
      toStatus: 'CONFIRMED',
      startAt: SECOND_INSTANT,
      endAt: SECOND_END_INSTANT,
      previousStartAt: INSTANT,
      previousEndAt: END_INSTANT,
    }),
    createBookingEvent({
      eventType: 'CANCELLED',
      occurredAt: '2027-01-09T11:00:00Z',
      fromStatus: 'CONFIRMED',
      toStatus: 'CANCELLED',
      startAt: SECOND_INSTANT,
      endAt: SECOND_END_INSTANT,
    }),
    createBookingEvent({
      eventType: 'EXPIRED',
      occurredAt: '2027-01-09T12:00:00Z',
      fromStatus: 'PENDING',
      toStatus: 'EXPIRED',
      startAt: INSTANT,
      endAt: END_INSTANT,
    }),
  ]
}

describe('BookingHistoryTimeline', () => {
  it('muestra todos los tipos de evento en orden recibido, con etiquetas españolas, transiciones, turnos locales y elementos diferenciados', () => {
    render(
      <BookingHistoryTimeline
        events={historyFixture()}
        timezone="Europe/Madrid"
      />,
    )

    const list = screen.getByRole('list', { name: 'Eventos del historial' })
    const items = within(list).getAllByRole('listitem')
    expect(items).toHaveLength(5)
    expect(items.map((item) => item.getAttribute('data-event-type'))).toEqual([
      'CREATED',
      'CONFIRMED',
      'RESCHEDULED',
      'CANCELLED',
      'EXPIRED',
    ])

    const expectedClasses = [
      'booking-history-event--created',
      'booking-history-event--confirmed',
      'booking-history-event--rescheduled',
      'booking-history-event--cancelled',
      'booking-history-event--expired',
    ]
    items.forEach((item, index) => {
      expect(item).toHaveClass(expectedClasses[index])
      const marker = item.querySelector('.booking-history-event__marker')
      expect(marker).not.toBeNull()
      expect(marker).toHaveAttribute('aria-hidden', 'true')
    })

    const created = items[0]
    expect(
      within(created).getByRole('heading', { name: 'Reserva creada' }),
    ).toBeInTheDocument()
    expect(
      within(created).getByText('09/01/2027 10:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(created).getByText('PENDIENTE')).toBeInTheDocument()
    expect(within(created).getByText('Turno')).toBeInTheDocument()
    expect(
      within(created).getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(created).queryByText('Turno anterior')).not.toBeInTheDocument()

    const confirmed = items[1]
    expect(
      within(confirmed).getByRole('heading', { name: 'Reserva confirmada' }),
    ).toBeInTheDocument()
    expect(
      within(confirmed).getByText('09/01/2027 10:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      within(confirmed).getByText('PENDIENTE → CONFIRMADA'),
    ).toBeInTheDocument()
    expect(
      within(confirmed).getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()

    const rescheduled = items[2]
    expect(
      within(rescheduled).getByRole('heading', {
        name: 'Reserva reprogramada',
      }),
    ).toBeInTheDocument()
    expect(
      within(rescheduled).getByText('09/01/2027 11:30 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      within(rescheduled).getByText('CONFIRMADA → CONFIRMADA'),
    ).toBeInTheDocument()
    expect(
      within(rescheduled).getByText('Turno anterior'),
    ).toBeInTheDocument()
    expect(
      within(rescheduled).getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(within(rescheduled).getByText('Turno nuevo')).toBeInTheDocument()
    expect(
      within(rescheduled).getByText('10/01/2027 12:00–13:00 (Europe/Madrid)'),
    ).toBeInTheDocument()

    const cancelled = items[3]
    expect(
      within(cancelled).getByRole('heading', { name: 'Reserva cancelada' }),
    ).toBeInTheDocument()
    expect(
      within(cancelled).getByText('09/01/2027 12:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      within(cancelled).getByText('CONFIRMADA → CANCELADA'),
    ).toBeInTheDocument()
    expect(
      within(cancelled).getByText('10/01/2027 12:00–13:00 (Europe/Madrid)'),
    ).toBeInTheDocument()

    const expired = items[4]
    expect(
      within(expired).getByRole('heading', { name: 'Reserva vencida' }),
    ).toBeInTheDocument()
    expect(
      within(expired).getByText('09/01/2027 13:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
    expect(
      within(expired).getByText('PENDIENTE → VENCIDA'),
    ).toBeInTheDocument()
    expect(
      within(expired).getByText('10/01/2027 10:00–11:00 (Europe/Madrid)'),
    ).toBeInTheDocument()
  })

  it('en acceso directo en UTC muestra fechas, horas, turnos y reprogramación con la zona UTC explícita', () => {
    render(
      <BookingHistoryTimeline
        timezone="UTC"
        events={[
          createBookingEvent({
            eventType: 'RESCHEDULED',
            occurredAt: '2027-01-09T10:30:00Z',
            fromStatus: 'CONFIRMED',
            toStatus: 'CONFIRMED',
            startAt: SECOND_INSTANT,
            endAt: SECOND_END_INSTANT,
            previousStartAt: INSTANT,
            previousEndAt: END_INSTANT,
          }),
        ]}
      />,
    )

    expect(
      screen.getByText('09/01/2027 10:30 (UTC)'),
    ).toBeInTheDocument()
    expect(screen.getByText('Turno anterior')).toBeInTheDocument()
    expect(
      screen.getByText('10/01/2027 09:00–10:00 (UTC)'),
    ).toBeInTheDocument()
    expect(screen.getByText('Turno nuevo')).toBeInTheDocument()
    expect(
      screen.getByText('10/01/2027 11:00–12:00 (UTC)'),
    ).toBeInTheDocument()
  })

  it('omite datos personales aunque los eventos incluyan campos inesperados', () => {
    const eventWithUnexpectedData = {
      ...createBookingEvent({
        eventType: 'CONFIRMED',
        fromStatus: 'PENDING',
        toStatus: 'CONFIRMED',
      }),
      clientName: 'Ana Pérez',
      email: 'ana@example.com',
      phone: '+34 600 123 456',
      note: 'Nota privada de la reserva',
      resourceId: '11111111-1111-4111-8111-111111111111',
    } as unknown as BookingEventResponse

    render(
      <BookingHistoryTimeline
        events={[
          eventWithUnexpectedData,
          createBookingEvent({
            eventType: 'CANCELLED',
            occurredAt: '2027-01-09T09:10:00Z',
            fromStatus: 'CONFIRMED',
            toStatus: 'CANCELLED',
            clientName: 'Luis Gómez',
            email: 'luis@example.com',
            phone: '+34 611 222 333',
            note: 'Otra nota privada',
          } as unknown as BookingEventResponse),
        ]}
        timezone="Europe/Madrid"
      />,
    )

    expect(
      screen.getByRole('heading', { name: 'Reserva confirmada' }),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('heading', { name: 'Reserva cancelada' }),
    ).toBeInTheDocument()

    const renderedText = document.body.textContent ?? ''
    expect(renderedText).not.toContain('Ana Pérez')
    expect(renderedText).not.toContain('ana@example.com')
    expect(renderedText).not.toContain('+34 600 123 456')
    expect(renderedText).not.toContain('Nota privada de la reserva')
    expect(renderedText).not.toContain('Luis Gómez')
    expect(renderedText).not.toContain('luis@example.com')
    expect(renderedText).not.toContain('+34 611 222 333')
    expect(renderedText).not.toContain('Otra nota privada')
  })
})
