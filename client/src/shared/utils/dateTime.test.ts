import { describe, expect, it } from 'vitest'
import {
  formatClockTime,
  formatCountdown,
  formatDateTime,
  formatDateTimeWithZone,
  formatLocalDateKey,
  formatTime,
  formatTimeRange,
  getDefaultDateRange,
} from './dateTime'

describe('dateTime', () => {
  it('convierte un instante UTC a la zona horaria local del recurso', () => {
    expect(formatDateTime('2027-01-10T09:00:00Z', 'Europe/Madrid')).toBe('10/01/2027 10:00')
    expect(formatTime('2027-01-10T09:00:00Z', 'Europe/Madrid')).toBe('10:00')
  })

  it('presenta el instante en UTC cuando se indica explícitamente', () => {
    expect(formatDateTime('2027-01-10T09:00:00Z', 'UTC')).toBe('10/01/2027 09:00')
    expect(formatDateTimeWithZone('2027-01-10T09:00:00Z', 'UTC')).toBe(
      '10/01/2027 09:00 (UTC)',
    )
  })

  it('incluye la zona horaria del recurso junto a la fecha y hora', () => {
    expect(formatDateTimeWithZone('2027-01-10T09:00:00Z', 'Europe/Madrid')).toBe(
      '10/01/2027 10:00 (Europe/Madrid)',
    )
  })

  it('formatea rangos horarios de turnos en la zona indicada', () => {
    expect(
      formatTimeRange(
        '2027-01-10T09:00:00Z',
        '2027-01-10T10:00:00Z',
        'Europe/Madrid',
      ),
    ).toBe('10:00–11:00')
  })

  it('obtiene la clave de fecha local YYYY-MM-DD según la zona horaria', () => {
    expect(formatLocalDateKey('2027-01-10T09:00:00Z', 'Europe/Madrid')).toBe('2027-01-10')
    expect(formatLocalDateKey('2027-01-10T23:30:00Z', 'Europe/Madrid')).toBe('2027-01-11')
    expect(formatLocalDateKey('2027-01-10T23:30:00Z', 'UTC')).toBe('2027-01-10')
  })

  it('calcula el rango inicial de siete días en la fecha local del recurso', () => {
    expect(
      getDefaultDateRange('Europe/Madrid', new Date('2027-01-10T23:30:00Z')),
    ).toEqual({
      from: '2027-01-11',
      to: '2027-01-17',
    })
  })

  it('mantiene el rango de fechas correcto al cruzar un cambio de horario de verano', () => {
    expect(
      getDefaultDateRange('Europe/Madrid', new Date('2027-03-27T23:30:00Z')),
    ).toEqual({
      from: '2027-03-28',
      to: '2027-04-03',
    })
  })

  it('presenta correctamente instantes UTC en zonas con DST sin recalcular turnos', () => {
    expect(formatDateTime('2027-03-28T01:30:00Z', 'Europe/Madrid')).toBe('28/03/2027 03:30')
    expect(formatDateTime('2027-10-31T00:30:00Z', 'Europe/Madrid')).toBe('31/10/2027 02:30')
    expect(formatDateTime('2027-10-31T01:30:00Z', 'Europe/Madrid')).toBe('31/10/2027 02:30')
  })

  it('formatea horas de horario semanal y elimina segundos si existen', () => {
    expect(formatClockTime('09:00')).toBe('09:00')
    expect(formatClockTime('18:30:00')).toBe('18:30')
  })

  it('formatea la cuenta regresiva en minutos y segundos y nunca muestra valores negativos', () => {
    expect(formatCountdown(4 * 60_000 + 5_000)).toBe('04:05')
    expect(formatCountdown(299_000)).toBe('04:59')
    expect(formatCountdown(65 * 60_000)).toBe('65:00')
    expect(formatCountdown(0)).toBe('00:00')
    expect(formatCountdown(-1_000)).toBe('00:00')
  })
})
