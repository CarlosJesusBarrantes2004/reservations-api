const DATE_TIME_OPTIONS: Intl.DateTimeFormatOptions = {
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
}

const TIME_OPTIONS: Intl.DateTimeFormatOptions = {
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
}

export interface DateRange {
  from: string
  to: string
}

export function formatDateTime(instant: string, timeZone: string): string {
  const parts = getFormatter(timeZone, DATE_TIME_OPTIONS).formatToParts(new Date(instant))
  const date = `${part(parts, 'day')}/${part(parts, 'month')}/${part(parts, 'year')}`
  const time = `${part(parts, 'hour')}:${part(parts, 'minute')}`
  return `${date} ${time}`
}

export function formatTime(instant: string, timeZone: string): string {
  const parts = getFormatter(timeZone, TIME_OPTIONS).formatToParts(new Date(instant))
  return `${part(parts, 'hour')}:${part(parts, 'minute')}`
}

export function formatDateTimeWithZone(instant: string, timeZone: string): string {
  return `${formatDateTime(instant, timeZone)} (${timeZone})`
}

export function formatTimeRange(startAt: string, endAt: string, timeZone: string): string {
  return `${formatTime(startAt, timeZone)}–${formatTime(endAt, timeZone)}`
}

export function formatLocalDateKey(instant: string, timeZone: string): string {
  const parts = getFormatter(timeZone, {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date(instant))
  return `${part(parts, 'year')}-${part(parts, 'month')}-${part(parts, 'day')}`
}

export function getDefaultDateRange(timeZone: string, now: Date = new Date()): DateRange {
  const from = formatLocalDateKey(now.toISOString(), timeZone)
  return {
    from,
    to: addCalendarDays(from, 6),
  }
}

export function formatClockTime(value: string): string {
  const match = /^(\d{1,2}):(\d{2})(?::\d{2})?$/.exec(value.trim())
  if (!match) {
    return value
  }
  return `${match[1].padStart(2, '0')}:${match[2]}`
}

export function formatCountdown(milliseconds: number): string {
  const safeMilliseconds = Number.isFinite(milliseconds) ? Math.max(0, milliseconds) : 0
  const totalSeconds = Math.floor(safeMilliseconds / 1000)
  const minutes = Math.floor(totalSeconds / 60)
  const seconds = totalSeconds % 60
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

function getFormatter(timeZone: string, options: Intl.DateTimeFormatOptions) {
  return new Intl.DateTimeFormat('es-ES', { ...options, timeZone })
}

function part(parts: Intl.DateTimeFormatPart[], type: Intl.DateTimeFormatPartTypes): string {
  return parts.find((item) => item.type === type)?.value ?? ''
}

function addCalendarDays(dateKey: string, days: number): string {
  const [year, month, day] = dateKey.split('-').map(Number)
  const date = new Date(Date.UTC(year, month - 1, day + days))
  const resultYear = String(date.getUTCFullYear()).padStart(4, '0')
  const resultMonth = String(date.getUTCMonth() + 1).padStart(2, '0')
  const resultDay = String(date.getUTCDate()).padStart(2, '0')
  return `${resultYear}-${resultMonth}-${resultDay}`
}
