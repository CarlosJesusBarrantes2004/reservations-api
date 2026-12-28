import { useEffect, useState } from 'react'

export interface UseCountdownResult {
  remainingMs: number
  remainingSeconds: number
  expired: boolean
}

interface CountdownSnapshot {
  expiresAt: string | null
  remainingMs: number
}

export function useCountdown(
  expiresAt: string | null | undefined,
  now: () => number = Date.now,
): UseCountdownResult {
  const normalizedExpiresAt = expiresAt ?? null
  const expiresAtMs = parseExpiresAt(normalizedExpiresAt)
  const [snapshot, setSnapshot] = useState<CountdownSnapshot>(() => ({
    expiresAt: normalizedExpiresAt,
    remainingMs: remainingUntil(expiresAtMs, now),
  }))

  useEffect(() => {
    let cancelled = false
    let intervalId: ReturnType<typeof setInterval> | undefined

    const update = () => {
      const remainingMs = remainingUntil(expiresAtMs, now)
      if (!cancelled) {
        setSnapshot({ expiresAt: normalizedExpiresAt, remainingMs })
      }
      return remainingMs
    }

    const expiresAtChanged = snapshot.expiresAt !== normalizedExpiresAt
    const alreadyExpired = expiresAtMs !== null && remainingUntil(expiresAtMs, now) <= 0

    if (expiresAtMs === null || alreadyExpired) {
      if (expiresAtChanged) {
        queueMicrotask(() => {
          if (!cancelled) {
            update()
          }
        })
      }
      return () => {
        cancelled = true
      }
    }

    if (expiresAtChanged) {
      queueMicrotask(() => {
        if (!cancelled) {
          update()
        }
      })
    }

    intervalId = setInterval(() => {
      if (cancelled) {
        return
      }
      const remainingMs = update()
      if (remainingMs <= 0) {
        if (intervalId !== undefined) {
          clearInterval(intervalId)
          intervalId = undefined
        }
      }
    }, 1000)

    return () => {
      cancelled = true
      if (intervalId !== undefined) {
        clearInterval(intervalId)
      }
    }
  }, [expiresAtMs, normalizedExpiresAt, now, snapshot.expiresAt])

  const remainingMs = snapshot.remainingMs
  const expired = expiresAtMs !== null && remainingMs <= 0
  const remainingSeconds = expired ? 0 : Math.ceil(remainingMs / 1000)

  return { remainingMs, remainingSeconds, expired }
}

function parseExpiresAt(expiresAt: string | null): number | null {
  if (!expiresAt) {
    return null
  }
  const timestamp = Date.parse(expiresAt)
  return Number.isFinite(timestamp) ? timestamp : null
}

function remainingUntil(expiresAtMs: number | null, now: () => number): number {
  if (expiresAtMs === null) {
    return 0
  }
  return Math.max(0, expiresAtMs - now())
}
