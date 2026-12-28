import type { ReactNode } from 'react'

export type StatusBadgeTone = 'neutral' | 'info' | 'success' | 'warning' | 'danger'

export interface StatusBadgeProps {
  label: ReactNode
  tone?: StatusBadgeTone
  code?: string
}

export function StatusBadge({ label, tone = 'neutral', code }: StatusBadgeProps) {
  return (
    <span
      className={`status-badge status-badge--${tone}`}
      data-tone={tone}
      data-status={code}
    >
      {label}
    </span>
  )
}
