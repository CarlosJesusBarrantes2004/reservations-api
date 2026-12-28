import type { ReactNode } from 'react'

export type FeedbackBannerVariant = 'success' | 'error' | 'info'

export interface FeedbackBannerProps {
  variant: FeedbackBannerVariant
  title?: ReactNode
  children?: ReactNode
  onDismiss?: () => void
  dismissLabel?: string
}

export function FeedbackBanner({
  variant,
  title,
  children,
  onDismiss,
  dismissLabel = 'Cerrar aviso',
}: FeedbackBannerProps) {
  const isError = variant === 'error'

  return (
    <div
      role={isError ? 'alert' : 'status'}
      aria-live={isError ? 'assertive' : 'polite'}
      className={`feedback-banner feedback-banner--${variant}`}
    >
      <div className="feedback-banner__content">
        {title ? <p className="feedback-banner__title">{title}</p> : null}
        {children ? <div className="feedback-banner__body">{children}</div> : null}
      </div>
      {onDismiss ? (
        <button
          type="button"
          className="feedback-banner__dismiss"
          aria-label={dismissLabel}
          onClick={onDismiss}
        >
          <span aria-hidden="true">×</span>
        </button>
      ) : null}
    </div>
  )
}
