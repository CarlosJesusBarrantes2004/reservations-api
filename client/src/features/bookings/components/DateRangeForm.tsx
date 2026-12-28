import { useState, type FormEvent } from 'react'
import { FormField } from '../../../shared/components/FormField'
import type { DateRange } from '../../../shared/utils/dateTime'

export interface DateRangeFormProps {
  from: string
  to: string
  onChange: (range: DateRange) => void
  onSubmit: (range: DateRange) => void
  idPrefix?: string
  submitLabel?: string
}

interface DateRangeErrors {
  from?: string
  to?: string
}

export function DateRangeForm({
  from,
  to,
  onChange,
  onSubmit,
  idPrefix = 'date-range',
  submitLabel = 'Consultar disponibilidad',
}: DateRangeFormProps) {
  const [errors, setErrors] = useState<DateRangeErrors>({})
  const fromId = `${idPrefix}-from`
  const toId = `${idPrefix}-to`

  const updateField = (field: keyof DateRange, value: string) => {
    setErrors({})
    onChange(field === 'from' ? { from: value, to } : { from, to: value })
  }

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const nextErrors: DateRangeErrors = {}

    if (!from.trim()) {
      nextErrors.from = 'La fecha inicial es obligatoria.'
    } else if (!isValidDateInput(from)) {
      nextErrors.from = 'La fecha inicial no es válida.'
    }

    if (!to.trim()) {
      nextErrors.to = 'La fecha final es obligatoria.'
    } else if (!isValidDateInput(to)) {
      nextErrors.to = 'La fecha final no es válida.'
    }

    if (!nextErrors.from && !nextErrors.to && to < from) {
      nextErrors.to = 'La fecha final debe ser igual o posterior a la inicial.'
    }

    if (nextErrors.from || nextErrors.to) {
      setErrors(nextErrors)
      return
    }

    setErrors({})
    onSubmit({ from, to })
  }

  return (
    <form className="date-range-form" noValidate onSubmit={handleSubmit}>
      <div className="date-range-form__fields">
        <FormField id={fromId} label="Fecha inicial" required error={errors.from}>
          <input
            type="date"
            value={from}
            onChange={(event) => updateField('from', event.target.value)}
          />
        </FormField>
        <FormField id={toId} label="Fecha final" required error={errors.to}>
          <input
            type="date"
            value={to}
            onChange={(event) => updateField('to', event.target.value)}
          />
        </FormField>
      </div>
      <div className="date-range-form__actions">
        <button type="submit" className="button button--primary">
          {submitLabel}
        </button>
      </div>
    </form>
  )
}

function isValidDateInput(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) {
    return false
  }
  const date = new Date(`${value}T00:00:00Z`)
  return !Number.isNaN(date.getTime()) && date.toISOString().slice(0, 10) === value
}
