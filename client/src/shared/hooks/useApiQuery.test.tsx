import { act, renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { ApiRequestError } from '../api/errors'
import { useApiQuery } from './useApiQuery'

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason?: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

describe('useApiQuery', () => {
  it('expone el estado de carga y después el resultado exitoso con señal de aborto', async () => {
    const request = deferred<string>()
    const queryFn = vi.fn((signal: AbortSignal) => {
      expect(signal).toBeInstanceOf(AbortSignal)
      return request.promise
    })

    const { result } = renderHook(() => useApiQuery(queryFn, []))

    expect(result.current.loading).toBe(true)
    expect(result.current.data).toBeNull()
    expect(result.current.error).toBeNull()
    expect(queryFn).toHaveBeenCalledTimes(1)
    const signal = queryFn.mock.calls[0][0]
    expect(signal).toBeInstanceOf(AbortSignal)
    expect(signal.aborted).toBe(false)

    await act(async () => {
      request.resolve('contenido')
    })

    expect(result.current.loading).toBe(false)
    expect(result.current.data).toBe('contenido')
    expect(result.current.error).toBeNull()
  })

  it('conserva el error normalizado cuando la consulta falla', async () => {
    const error = new ApiRequestError({ status: 500, code: 'INTERNAL_ERROR' })
    const queryFn = vi.fn(() => Promise.reject(error))

    const { result } = renderHook(() => useApiQuery(queryFn, []))

    await waitFor(() => expect(result.current.loading).toBe(false))

    expect(result.current.data).toBeNull()
    expect(result.current.error).toBe(error)
    expect(result.current.error).toBeInstanceOf(ApiRequestError)
  })

  it('reload vuelve a mostrar carga, limpia datos previos y aborta la solicitud anterior', async () => {
    const first = deferred<string>()
    const second = deferred<string>()
    const queryFn = vi
      .fn<(signal: AbortSignal) => Promise<string>>()
      .mockImplementationOnce(() => first.promise)
      .mockImplementationOnce(() => second.promise)

    const { result } = renderHook(() => useApiQuery(queryFn, []))

    await act(async () => {
      first.resolve('primero')
    })
    expect(result.current.data).toBe('primero')
    const firstSignal = queryFn.mock.calls[0][0]

    act(() => {
      result.current.reload()
    })

    expect(result.current.loading).toBe(true)
    expect(result.current.data).toBeNull()
    expect(result.current.error).toBeNull()
    expect(firstSignal.aborted).toBe(true)
    expect(queryFn).toHaveBeenCalledTimes(2)

    await act(async () => {
      second.resolve('segundo')
    })

    expect(result.current.loading).toBe(false)
    expect(result.current.data).toBe('segundo')
  })

  it('permite reintentar tras un error y refleja el nuevo resultado', async () => {
    const queryFn = vi
      .fn<(signal: AbortSignal) => Promise<string>>()
      .mockRejectedValueOnce(new Error('Fallo temporal'))
      .mockResolvedValueOnce('recuperado')

    const { result } = renderHook(() => useApiQuery(queryFn, []))

    await waitFor(() => expect(result.current.error).not.toBeNull())
    expect(result.current.loading).toBe(false)

    act(() => {
      result.current.reload()
    })

    expect(result.current.loading).toBe(true)
    expect(result.current.error).toBeNull()

    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(result.current.data).toBe('recuperado')
    expect(result.current.error).toBeNull()
  })

  it('descarta respuestas obsoletas y aborta la petición anterior al cambiar dependencias', async () => {
    const requests = new Map<string, ReturnType<typeof deferred<string>>>()
    const signals = new Map<string, AbortSignal>()

    const { result, rerender } = renderHook(
      ({ filter }) =>
        useApiQuery((signal) => {
          const request = deferred<string>()
          requests.set(filter, request)
          signals.set(filter, signal)
          return request.promise
        }, [filter]),
      { initialProps: { filter: 'active' } },
    )

    expect(result.current.loading).toBe(true)
    expect(requests.has('active')).toBe(true)
    const activeRequest = requests.get('active')!
    const activeSignal = signals.get('active')!

    rerender({ filter: 'inactive' })

    expect(result.current.loading).toBe(true)
    expect(result.current.data).toBeNull()
    expect(activeSignal.aborted).toBe(true)
    expect(requests.has('inactive')).toBe(true)
    const inactiveRequest = requests.get('inactive')!

    await act(async () => {
      inactiveRequest.resolve('lista inactiva')
    })
    expect(result.current.loading).toBe(false)
    expect(result.current.data).toBe('lista inactiva')

    await act(async () => {
      activeRequest.resolve('lista activa obsoleta')
    })

    expect(result.current.loading).toBe(false)
    expect(result.current.data).toBe('lista inactiva')
  })

  it('aborta la petición en curso al desmontar e ignora su resolución', async () => {
    const request = deferred<string>()
    let signal: AbortSignal | undefined
    const queryFn = vi.fn((nextSignal: AbortSignal) => {
      signal = nextSignal
      return request.promise
    })

    const { unmount } = renderHook(() => useApiQuery(queryFn, []))
    expect(signal?.aborted).toBe(false)

    unmount()
    expect(signal?.aborted).toBe(true)

    await act(async () => {
      request.resolve('respuesta tardía')
    })
  })
})
