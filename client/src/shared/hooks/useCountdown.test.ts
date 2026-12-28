import { act, renderHook } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { useCountdown } from './useCountdown'

const START = Date.parse('2027-01-10T09:00:00Z')

describe('useCountdown', () => {
  it('calcula el tiempo restante con reloj inyectado y actualiza cada segundo', () => {
    vi.useFakeTimers()
    let current = START
    const now = vi.fn(() => current)

    const { result } = renderHook(() =>
      useCountdown('2027-01-10T09:05:00Z', now),
    )

    expect(result.current).toEqual({
      remainingMs: 300_000,
      remainingSeconds: 300,
      expired: false,
    })
    expect(now).toHaveBeenCalled()

    current += 1_000
    act(() => {
      vi.advanceTimersByTime(1_000)
    })

    expect(result.current.remainingMs).toBe(299_000)
    expect(result.current.remainingSeconds).toBe(299)
    expect(result.current.expired).toBe(false)
  })

  it('marca vencida al llegar a cero y deja de programar actualizaciones', () => {
    vi.useFakeTimers()
    let current = START
    const now = () => current

    const { result } = renderHook(() =>
      useCountdown('2027-01-10T09:00:03Z', now),
    )

    expect(result.current.remainingMs).toBe(3_000)
    expect(result.current.expired).toBe(false)

    for (let second = 0; second < 3; second += 1) {
      current += 1_000
      act(() => {
        vi.advanceTimersByTime(1_000)
      })
    }

    expect(result.current).toEqual({
      remainingMs: 0,
      remainingSeconds: 0,
      expired: true,
    })
    expect(vi.getTimerCount()).toBe(0)
  })

  it('limpia el intervalo al desmontar sin seguir consultando el reloj', () => {
    vi.useFakeTimers()
    let current = START
    const now = vi.fn(() => current)

    const { unmount } = renderHook(() =>
      useCountdown('2027-01-10T09:05:00Z', now),
    )
    expect(vi.getTimerCount()).toBeGreaterThan(0)

    const callsBeforeUnmount = now.mock.calls.length
    unmount()

    expect(vi.getTimerCount()).toBe(0)
    current += 5_000
    act(() => {
      vi.advanceTimersByTime(5_000)
    })
    expect(now.mock.calls.length).toBe(callsBeforeUnmount)
  })

  it('trata un instante ya vencido como vencido y una expiración ausente como inactiva', () => {
    vi.useFakeTimers()
    const current = START
    const now = () => current

    const expired = renderHook(() =>
      useCountdown('2027-01-10T08:59:59Z', now),
    )
    expect(expired.result.current).toEqual({
      remainingMs: 0,
      remainingSeconds: 0,
      expired: true,
    })
    expect(vi.getTimerCount()).toBe(0)
    expired.unmount()

    const withoutExpiration = renderHook(() => useCountdown(null, now))
    expect(withoutExpiration.result.current).toEqual({
      remainingMs: 0,
      remainingSeconds: 0,
      expired: false,
    })
    expect(vi.getTimerCount()).toBe(0)
  })

  it('recalcula la cuenta regresiva cuando cambia expiresAt', async () => {
    vi.useFakeTimers()
    const current = START
    const now = () => current

    const { result, rerender } = renderHook(
      ({ expiresAt }) => useCountdown(expiresAt, now),
      { initialProps: { expiresAt: '2027-01-10T09:05:00Z' } },
    )
    expect(result.current.remainingMs).toBe(300_000)

    await act(async () => {
      rerender({ expiresAt: '2027-01-10T09:02:00Z' })
      await Promise.resolve()
    })

    expect(result.current.remainingMs).toBe(120_000)
    expect(result.current.remainingSeconds).toBe(120)
    expect(result.current.expired).toBe(false)
  })
})
