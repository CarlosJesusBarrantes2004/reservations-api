import type {
  DayOfWeek,
  ScheduleWindowResponse,
} from '../../../shared/api/types'
import { formatClockTime } from '../../../shared/utils/dateTime'
import { getDayLabel } from '../../../shared/utils/labels'

const DAYS_OF_WEEK: readonly DayOfWeek[] = [
  'MONDAY',
  'TUESDAY',
  'WEDNESDAY',
  'THURSDAY',
  'FRIDAY',
  'SATURDAY',
  'SUNDAY',
]

export interface ResourceScheduleProps {
  schedule: readonly ScheduleWindowResponse[]
  timezone: string
}

export function ResourceSchedule({ schedule, timezone }: ResourceScheduleProps) {
  return (
    <section
      className="resource-schedule"
      aria-labelledby="resource-schedule-title"
    >
      <div className="resource-schedule__header">
        <h2 id="resource-schedule-title">Horario semanal</h2>
        <p className="resource-schedule__timezone">
          Zona horaria del recurso: <strong>{timezone}</strong>
        </p>
      </div>
      <div className="resource-schedule__table-wrapper">
        <table className="resource-schedule__table">
          <thead>
            <tr>
              <th scope="col">Día</th>
              <th scope="col">Horario</th>
            </tr>
          </thead>
          <tbody>
            {DAYS_OF_WEEK.map((day) => {
              const windows = schedule.filter((window) => window.dayOfWeek === day)
              return (
                <tr key={day}>
                  <th scope="row">{getDayLabel(day)}</th>
                  <td>
                    {windows.length === 0
                      ? 'Cerrado'
                      : windows
                          .map(
                            (window) =>
                              `${formatClockTime(window.openingTime)}–${formatClockTime(window.closingTime)}`,
                          )
                          .join(', ')}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
      <p className="resource-schedule__hint">
        Las horas se expresan en la zona horaria del recurso.
      </p>
    </section>
  )
}
