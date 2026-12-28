import { useCallback, useEffect, useRef, useState } from 'react'

export type ApiQueryFn<T> = (signal: AbortSignal) => Promise<T>

export interface UseApiQueryResult<T> {
  data: T | null
  error: Error | null
  loading: boolean
  reload: () => void
}

interface QueryState<T> {
  key: string
  attempt: number
  resolved: boolean
  data: T | null
  error: Error | null
}

export function useApiQuery<T>(
  queryFn: ApiQueryFn<T>,
  dependencies: readonly unknown[] = [],
): UseApiQueryResult<T> {
  const queryKey = JSON.stringify(dependencies)
  const [reloadToken, setReloadToken] = useState(0)
  const [state, setState] = useState<QueryState<T>>({
    key: queryKey,
    attempt: 0,
    resolved: false,
    data: null,
    error: null,
  })

  const queryFnRef = useRef(queryFn)
  useEffect(() => {
    queryFnRef.current = queryFn
  }, [queryFn])

  useEffect(() => {
    const controller = new AbortController()
    let active = true

    let request: Promise<T>
    try {
      request = Promise.resolve(queryFnRef.current(controller.signal))
    } catch (error) {
      request = Promise.reject(error)
    }

    request.then(
      (data) => {
        if (!active) {
          return
        }
        setState({
          key: queryKey,
          attempt: reloadToken,
          resolved: true,
          data,
          error: null,
        })
      },
      (error: unknown) => {
        if (!active || controller.signal.aborted) {
          return
        }
        setState({
          key: queryKey,
          attempt: reloadToken,
          resolved: true,
          data: null,
          error: toError(error),
        })
      },
    )

    return () => {
      active = false
      controller.abort()
    }
  }, [queryKey, reloadToken])

  const reload = useCallback(() => {
    setReloadToken((token) => token + 1)
  }, [])

  const loading =
    !state.resolved || state.key !== queryKey || state.attempt !== reloadToken

  if (loading) {
    return { data: null, error: null, loading: true, reload }
  }

  return { data: state.data, error: state.error, loading: false, reload }
}

function toError(error: unknown): Error {
  if (error instanceof Error) {
    return error
  }
  return new Error(typeof error === 'string' ? error : 'Error inesperado en la consulta.')
}
