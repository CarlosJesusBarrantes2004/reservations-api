import { act, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { BookingCountdown } from './BookingCountdown'

const EXPIRES_AT = '2027-01-10T09:05:00Z'

describe('BookingCountdown', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2027-01-10T09:00:00Z'))
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('muestra el tiempo restante actualizado cada segundo y la expiración en la zona local', () => {
    const onExpiredChange = vi.fn()

    render(
      <BookingCountdown
        expiresAt={EXPIRES_AT}
        timezone="Europe/Madrid"
        onExpiredChange={onExpiredChange}
      />,
    )

    expect(screen.getByText(/Tiempo restante:/)).toHaveTextContent(
      'Tiempo restante: 05:00',
    )
    expect(screen.getByText('10/01/2027 10:05 (Europe/Madrid)')).toBeInTheDocument()
    expect(onExpiredChange).toHaveBeenLastCalledWith(false)

    act(() => {
      vi.advanceTimersByTime(1000)
    })

    expect(screen.getByText(/Tiempo restante:/)).toHaveTextContent(
      'Tiempo restante: 04:59',
    )
    expect(onExpiredChange).toHaveBeenLastCalledWith(false)
  })

  it('al llegar a cero muestra el aviso de vencimiento sin presentar éxito garantizado', () => {
    const onExpiredChange = vi.fn()

    render(
      <BookingCountdown
        expiresAt={EXPIRES_AT}
        timezone="Europe/Madrid"
        onExpiredChange={onExpiredChange}
      />,
    )

    act(() => {
      vi.advanceTimersByTime(300_000)
    })

    expect(
      screen.getByText(
        'El bloqueo temporal ha vencido. La reserva ya no está garantizada; el servidor confirmará su estado real en la próxima acción.',
      ),
    ).toBeInTheDocument()
    expect(screen.queryByText(/Tiempo restante:/)).not.toBeInTheDocument()
    expect(screen.queryByText(/éxito|garantizada como confirmada/i)).not.toBeInTheDocument()
    expect(onExpiredChange).toHaveBeenLastCalledWith(true)
  })
})
