import type { ReactNode } from 'react'

export interface LoadingStateProps {
  message?: string
}

export function LoadingState({ message = 'Cargando…' }: LoadingStateProps) {
  return (
    <div
      role="status"
      aria-live="polite"
      className="state-feedback state-feedback--loading"
    >
      <span className="state-feedback__spinner" aria-hidden="true" />
      <p>{message}</p>
    </div>
  )
}

export interface EmptyStateProps {
  title: string
  message: string
  action?: ReactNode
}

export function EmptyState({ title, message, action }: EmptyStateProps) {
  return (
    <div className="state-feedback state-feedback--empty">
      <h2>{title}</h2>
      <p>{message}</p>
      {action ? <div className="state-feedback__action">{action}</div> : null}
    </div>
  )
}

export interface ErrorStateProps {
  title?: string
  message: string
  onRetry?: () => void
  retryLabel?: string
}

export function ErrorState({
  title = 'No se pudo completar la operación',
  message,
  onRetry,
  retryLabel = 'Reintentar',
}: ErrorStateProps) {
  return (
    <div role="alert" className="state-feedback state-feedback--error">
      <h2>{title}</h2>
      <p>{message}</p>
      {onRetry ? (
        <button type="button" className="button button--secondary" onClick={onRetry}>
          {retryLabel}
        </button>
      ) : null}
    </div>
  )
}

export interface NotFoundStateProps {
  title: string
  message: string
  action?: ReactNode
}

export function NotFoundState({ title, message, action }: NotFoundStateProps) {
  return (
    <div className="state-feedback state-feedback--not-found">
      <h2>{title}</h2>
      <p>{message}</p>
      {action ? <div className="state-feedback__action">{action}</div> : null}
    </div>
  )
}
