import type { SlotAvailabilityResponse } from '../../../shared/api/types'
import { formatLocalDateKey, formatTimeRange } from '../../../shared/utils/dateTime'

export interface AvailabilitySlotGridProps {
  slots: readonly SlotAvailabilityResponse[]
  timezone: string
  selectedSlot: SlotAvailabilityResponse | null
  onSelectSlot: (slot: SlotAvailabilityResponse) => void
}

interface SlotGroup {
  dateKey: string
  slots: SlotAvailabilityResponse[]
}

export function AvailabilitySlotGrid({
  slots,
  timezone,
  selectedSlot,
  onSelectSlot,
}: AvailabilitySlotGridProps) {
  const groups = groupSlotsByLocalDay(slots, timezone)

  return (
    <div className="availability-grid">
      <p className="availability-grid__timezone">
        Horarios en <strong>{timezone}</strong>
      </p>
      {groups.map((group) => {
        const headingId = `availability-day-${group.dateKey}`
        return (
          <section
            key={group.dateKey}
            className="availability-day"
            aria-labelledby={headingId}
          >
            <h3 id={headingId} className="availability-day__title">
              {formatDateKeyLabel(group.dateKey)}
            </h3>
            <ul className="availability-day__slots">
              {group.slots.map((slot) => {
                const selected =
                  slot.available &&
                  selectedSlot?.startAt === slot.startAt &&
                  selectedSlot?.endAt === slot.endAt
                return (
                  <li key={`${slot.startAt}-${slot.endAt}`}>
                    <button
                      type="button"
                      className={`availability-slot${
                        slot.available
                          ? ' availability-slot--free'
                          : ' availability-slot--occupied'
                      }${selected ? ' availability-slot--selected' : ''}`}
                      disabled={!slot.available}
                      aria-pressed={slot.available ? selected : undefined}
                      onClick={() => onSelectSlot(slot)}
                    >
                      <span className="availability-slot__time">
                        {formatTimeRange(slot.startAt, slot.endAt, timezone)}
                      </span>
                      <span className="availability-slot__status">
                        {slot.available ? 'Libre' : 'Ocupado'}
                      </span>
                    </button>
                  </li>
                )
              })}
            </ul>
          </section>
        )
      })}
    </div>
  )
}

function groupSlotsByLocalDay(
  slots: readonly SlotAvailabilityResponse[],
  timezone: string,
): SlotGroup[] {
  const groups = new Map<string, SlotAvailabilityResponse[]>()
  for (const slot of slots) {
    const dateKey = formatLocalDateKey(slot.startAt, timezone)
    const existing = groups.get(dateKey)
    if (existing) {
      existing.push(slot)
    } else {
      groups.set(dateKey, [slot])
    }
  }
  return Array.from(groups, ([dateKey, daySlots]) => ({
    dateKey,
    slots: daySlots,
  }))
}

function formatDateKeyLabel(dateKey: string): string {
  const [year, month, day] = dateKey.split('-')
  return year && month && day ? `${day}/${month}/${year}` : dateKey
}
