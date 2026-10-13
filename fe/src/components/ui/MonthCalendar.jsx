import { day, time } from '../../lib/format.js'

const WEEKDAYS = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN']
const TONE = {
  SCHEDULED: 'bg-primary-soft text-primary',
  COMPLETED: 'bg-[#ecfdf5] text-success',
  CANCELLED: 'bg-[#fef2f2] text-danger line-through',
}
const DOT = { SCHEDULED: 'bg-primary', COMPLETED: 'bg-success', CANCELLED: 'bg-danger/60' }

// Month grid (Mon–Sun, 6 weeks). Desktop: up to 3 sessions per day as time + class lines; phones: coloured dots.
// sessions: [{ id, startsAt, className, sessionStatus }]; clicking a day calls onSelectDay('YYYY-MM-DD').
export default function MonthCalendar({ month, sessions = [], selectedDay, onSelectDay, today }) {
  const start = month.startOf('month').startOf('isoWeek')
  const days = Array.from({ length: 42 }, (_, i) => start.add(i, 'day'))
  const byDay = {}
  for (const s of sessions) {
    const key = day(s.startsAt).format('YYYY-MM-DD')
    ;(byDay[key] ??= []).push(s)
  }
  return (
    <div className="surface overflow-hidden rounded-3xl">
      <div className="grid grid-cols-7 border-b border-line bg-[#f8fafc]">
        {WEEKDAYS.map((w) => (
          <div key={w} className="py-2.5 text-center text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">
            {w}
          </div>
        ))}
      </div>
      <div className="grid grid-cols-7">
        {days.map((d) => {
          const key = d.format('YYYY-MM-DD')
          const items = (byDay[key] ?? []).sort((a, b) => a.startsAt.localeCompare(b.startsAt))
          const inMonth = d.month() === month.month()
          const selected = key === selectedDay
          return (
            <button
              key={key}
              type="button"
              onClick={() => onSelectDay(key)}
              aria-pressed={selected}
              aria-label={`${d.format('DD/MM/YYYY')}: ${items.length} buổi`}
              className={`flex min-h-16 flex-col gap-1 border-r border-b border-line/70 p-1.5 text-left transition-colors md:min-h-28 md:p-2 [&:nth-child(7n)]:border-r-0 ${
                selected ? 'bg-primary-soft/70 ring-2 ring-primary ring-inset' : 'hover:bg-[#f8fafc]'
              } ${inMonth ? '' : 'bg-[#fafbfc] text-ink-muted/60'}`}
            >
              <span
                className={`inline-flex size-6 items-center justify-center rounded-full text-xs font-bold ${
                  key === today ? 'bg-primary text-white' : inMonth ? 'text-ink' : ''
                }`}
              >
                {d.date()}
              </span>
              {items.length > 0 && (
                <>
                  <span className="flex flex-wrap gap-1 md:hidden" aria-hidden="true">
                    {items.slice(0, 4).map((s) => (
                      <span key={s.id} className={`size-1.5 rounded-full ${DOT[s.sessionStatus] ?? 'bg-primary'}`} />
                    ))}
                  </span>
                  <span className="hidden flex-col gap-1 md:flex">
                    {items.slice(0, 3).map((s) => (
                      <span key={s.id} className={`truncate rounded-md px-1.5 py-0.5 text-[11px] font-semibold ${TONE[s.sessionStatus] ?? TONE.SCHEDULED}`}>
                        {time(s.startsAt)} {s.className}
                      </span>
                    ))}
                    {items.length > 3 && <span className="px-1.5 text-[11px] font-semibold text-ink-muted">+{items.length - 3} buổi</span>}
                  </span>
                </>
              )}
            </button>
          )
        })}
      </div>
    </div>
  )
}
