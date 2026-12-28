import { cloneElement, type ReactElement, type ReactNode } from 'react'

interface FormControlProps {
  id?: string
  required?: boolean
  'aria-invalid'?: boolean
  'aria-describedby'?: string
}

export interface FormFieldProps {
  id: string
  label: ReactNode
  required?: boolean
  hint?: ReactNode
  error?: string | null
  children: ReactElement<FormControlProps>
}

export function FormField({
  id,
  label,
  required = false,
  hint,
  error,
  children,
}: FormFieldProps) {
  const hasError = Boolean(error)
  const describedBy =
    [
      children.props['aria-describedby'],
      hint ? `${id}-hint` : null,
      hasError ? `${id}-error` : null,
    ]
      .filter(Boolean)
      .join(' ') || undefined

  const control = cloneElement(children, {
    id,
    required: Boolean(required || children.props.required),
    'aria-invalid': hasError ? true : undefined,
    'aria-describedby': describedBy,
  })

  return (
    <div className="form-field">
      <label htmlFor={id} className="form-field__label">
        {label}
        {required ? (
          <span className="form-field__required" aria-hidden="true">
            {' '}
            *
          </span>
        ) : null}
      </label>
      {control}
      {hint ? (
        <p id={`${id}-hint`} className="form-field__hint">
          {hint}
        </p>
      ) : null}
      {hasError ? (
        <p id={`${id}-error`} role="alert" className="form-field__error">
          {error}
        </p>
      ) : null}
    </div>
  )
}
