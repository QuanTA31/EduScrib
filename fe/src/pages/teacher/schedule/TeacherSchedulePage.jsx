import { useMemo, useState } from 'react'
import dayjs from 'dayjs'
import { AlertTriangle, CalendarClock, CalendarDays, ChartColumn, ChevronLeft, ChevronRight, CircleCheck, Clock, MapPin, Video } from 'lucide-react'
import PageHeader from '../../../components/ui/PageHeader.jsx'
import Button from '../../../components/ui/Button.jsx'
import { StatusBadge } from '../../../components/ui/Badge.jsx'
import Segmented from '../../../components/ui/Segmented.jsx'
import MonthCalendar from '../../../components/ui/MonthCalendar.jsx'
import { monthGridRange } from '../../../lib/calendar.js'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { EmptyState, QueryState, Skeleton } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import AttendanceModal from '../../../features/teacher/components/AttendanceModal.jsx'
import AttendanceSummary from '../../../features/teacher/components/AttendanceSummary.jsx'
import AbsenceRequestsCard from '../../../features/teacher/components/AbsenceRequestsCard.jsx'
import AttendanceAlertsCard from '../../../features/teacher/components/AttendanceAlertsCard.jsx'
import { useSessions } from '../../../features/teacher/api.js'
import { day, DAY_LABELS, DAY_SHORT, time } from '../../../lib/format.js'
import { SESSION_STATUS, SESSION_TYPE } from '../../../lib/labels.js'

const BAR = { SCHEDULED: 'bg-primary', COMPLETED: 'bg-success', CANCELLED: 'bg-danger/60' }
const isoDay = (d) => (d.day() === 0 ? 7 : d.day())

function sessionNote(s) {
  if (s.sessionStatus === 'COMPLETED') return `Đã điểm danh ${s.attendanceCount}`
  if (s.sessionStatus === 'CANCELLED') return 'Đã huỷ'
  return 'Chưa điểm danh'
}

// Compact block inside the week grid
function SessionChip({ s, onClick }) {
  return (
    <button
      type="button"
      onClick={() => onClick(s)}
      className={`w-full rounded-xl px-3 py-2.5 text-left transition-colors ${
        s.sessionStatus === 'CANCELLED' ? 'bg-[#fef2f2] opacity-75' : s.sessionStatus === 'COMPLETED' ? 'bg-[#ecfdf5]' : 'bg-primary-soft'
      } hover:ring-2 hover:ring-primary/20`}
    >
      <p
        className={`text-xs font-bold ${s.sessionStatus === 'COMPLETED' ? 'text-success' : s.sessionStatus === 'CANCELLED' ? 'text-danger' : 'text-primary'}`}
      >
        {time(s.startsAt)} – {time(s.endsAt)}
      </p>
      <p className={`mt-0.5 truncate text-sm font-bold ${s.sessionStatus === 'CANCELLED' ? 'text-ink-muted line-through' : 'text-ink'}`}>
        {s.className}
      </p>
      {s.location && <p className="truncate text-xs text-ink-muted">{s.location}</p>}
      <p className="truncate text-xs text-ink-muted">{sessionNote(s)}</p>
      {s.hasConflict && (
        <p className="mt-1 inline-flex items-center gap-1 text-xs font-bold text-danger">
          <AlertTriangle className="size-3" strokeWidth={2} aria-hidden="true" /> Trùng giờ
        </p>
      )}
    </button>
  )
}

// Full row in the selected-day panel
function SessionRow({ s, onOpen }) {
  return (
    <li className="flex flex-col gap-4 rounded-2xl bg-[#f1f5f9] p-4 sm:flex-row sm:items-center">
      <span className={`hidden w-1.5 self-stretch rounded-full sm:block ${BAR[s.sessionStatus]}`} aria-hidden="true" />
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-center gap-2">
          <span className="rounded-full bg-primary px-2.5 py-0.5 text-xs font-bold text-white">
            {time(s.startsAt)} – {time(s.endsAt)}
          </span>
          {s.sessionType !== 'REGULAR' && (
            <span className="rounded-full bg-paper px-2.5 py-0.5 text-xs font-bold text-ink">{SESSION_TYPE[s.sessionType]}</span>
          )}
          {s.hasConflict && (
            <span className="inline-flex items-center gap-1 rounded-full bg-[#fef2f2] px-2.5 py-0.5 text-xs font-bold text-danger">
              <AlertTriangle className="size-3" strokeWidth={2} /> Trùng giờ
            </span>
          )}
        </div>
        <p className={`mt-2 text-base font-bold ${s.sessionStatus === 'CANCELLED' ? 'text-ink-muted line-through' : 'text-ink'}`}>
          {s.className}
        </p>
        {s.lessonTopic && <p className="mt-0.5 text-sm text-ink-muted">{s.lessonTopic}</p>}
        {s.rescheduledFrom && (
          <p className="mt-0.5 flex items-center gap-1 text-xs text-ink-muted">
            <CalendarClock className="size-3.5" strokeWidth={1.75} aria-hidden="true" /> Đã dời từ{' '}
            {day(s.rescheduledFrom).format('DD/MM HH:mm')}
          </p>
        )}
        {s.location && (
          <p className="mt-0.5 flex items-center gap-1 text-xs text-ink-muted">
            <MapPin className="size-3.5" strokeWidth={1.75} aria-hidden="true" /> {s.location}
          </p>
        )}
      </div>
      <div className="flex flex-wrap items-center gap-2 sm:shrink-0 sm:justify-end">
        <StatusBadge status={SESSION_STATUS[s.sessionStatus]} />
        {s.meetingUrl && s.sessionStatus !== 'CANCELLED' && (
          <Button href={s.meetingUrl} target="_blank" rel="noreferrer" variant="secondary" size="sm">
            <Video className="size-4" strokeWidth={2} /> Vào lớp
          </Button>
        )}
        <Button size="sm" variant={s.sessionStatus === 'SCHEDULED' ? 'primary' : 'soft'} onClick={() => onOpen(s)}>
          <CircleCheck className="size-4" strokeWidth={2} /> {s.sessionStatus === 'SCHEDULED' ? 'Điểm danh' : 'Chi tiết'}
        </Button>
      </div>
    </li>
  )
}

const VIEWS = [
  { value: 'week', label: 'Tuần' },
  { value: 'month', label: 'Tháng' },
]

export default function TeacherSchedulePage() {
  const [view, setView] = useState('week')
  const [weekStart, setWeekStart] = useState(() => dayjs().startOf('isoWeek'))
  const [month, setMonth] = useState(() => dayjs().startOf('month'))
  const [focusDay, setFocusDay] = useState(() => dayjs().format('YYYY-MM-DD'))
  const [selected, setSelected] = useState(null)
  const monthly = view === 'month'
  const range = monthly ? monthGridRange(month) : { from: weekStart.format('YYYY-MM-DD'), to: weekStart.add(6, 'day').format('YYYY-MM-DD') }
  // Statistics cover the calendar month (not the 6-week grid) in month view
  const statsFrom = monthly ? month.format('YYYY-MM-DD') : range.from
  const statsTo = monthly ? month.endOf('month').format('YYYY-MM-DD') : range.to
  const sessions = useSessions(range.from, range.to)
  const days = useMemo(() => Array.from({ length: 7 }, (_, i) => weekStart.add(i, 'day')), [weekStart])
  const today = dayjs().format('YYYY-MM-DD')
  const focus = monthly ? dayjs(focusDay) : (days.find((d) => d.format('YYYY-MM-DD') === focusDay) ?? days[0])
  const periodLabel = monthly
    ? `Tháng ${month.format('MM/YYYY')}`
    : `${weekStart.format('DD/MM')} – ${weekStart.add(6, 'day').format('DD/MM/YYYY')}`

  const byDay = (list, d) => list.filter((s) => day(s.startsAt).format('YYYY-MM-DD') === d.format('YYYY-MM-DD'))
  const moveWeek = (next) => {
    setWeekStart(next)
    setFocusDay(next.format('YYYY-MM-DD') <= today && today <= next.add(6, 'day').format('YYYY-MM-DD') ? today : next.format('YYYY-MM-DD'))
  }
  const moveMonth = (next) => {
    setMonth(next)
    setFocusDay(next.isSame(dayjs(), 'month') ? today : next.format('YYYY-MM-DD'))
  }
  const move = (step) => (monthly ? moveMonth(month.add(step, 'month')) : moveWeek(weekStart.add(step, 'week')))
  const goToday = () => (monthly ? moveMonth(dayjs().startOf('month')) : moveWeek(dayjs().startOf('isoWeek')))
  const changeView = (next) => {
    setView(next)
    // Keep the focused day visible in the new view
    if (next === 'month') setMonth(dayjs(focusDay).startOf('month'))
    else setWeekStart(dayjs(focusDay).startOf('isoWeek'))
  }

  return (
    <>
      <PageHeader
        eyebrow={monthly ? periodLabel : `Tuần ${periodLabel}`}
        icon={CalendarDays}
        title="Lịch dạy & điểm danh buổi học"
        description="Bấm vào một buổi để điểm danh, ghi nội dung, huỷ buổi hoặc xem chi tiết."
      />

      <Reveal variant="app" className="surface mb-6 flex flex-col gap-3 rounded-3xl p-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-center gap-2">
          <Button variant="ghost" size="icon" aria-label={monthly ? 'Tháng trước' : 'Tuần trước'} onClick={() => move(-1)}>
            <ChevronLeft className="size-5" strokeWidth={1.75} />
          </Button>
          <span className="flex min-h-11 items-center gap-2 rounded-full bg-[#f1f5f9] px-4 text-sm font-bold whitespace-nowrap text-ink">
            <CalendarDays className="size-4 text-primary" strokeWidth={2} />
            {periodLabel}
          </span>
          <Button variant="ghost" size="icon" aria-label={monthly ? 'Tháng sau' : 'Tuần sau'} onClick={() => move(1)}>
            <ChevronRight className="size-5" strokeWidth={1.75} />
          </Button>
        </div>
        <div className="flex items-center gap-2">
          <Segmented options={VIEWS} value={view} onChange={changeView} label="Kiểu xem lịch" className="sm:w-auto" />
          <Button variant="soft" size="sm" onClick={goToday}>
            Hôm nay
          </Button>
        </div>
      </Reveal>

      <QueryState query={sessions} skeleton={<Skeleton className="h-96 rounded-3xl" />}>
        {(list) => {
          const period = monthly ? list.filter((s) => day(s.startsAt).isSame(month, 'month')) : list
          const done = period.filter((s) => s.sessionStatus === 'COMPLETED').length
          const active = period.filter((s) => s.sessionStatus !== 'CANCELLED').length
          const conflicts = period.filter((s) => s.hasConflict).length
          const unit = monthly ? 'tháng' : 'tuần'
          const focusItems = byDay(list, focus)
          return (
            <div className="flex flex-col gap-6">
              <Reveal
                variant="app"
                className="relative overflow-hidden rounded-3xl bg-gradient-to-br from-night via-night-800 to-[#4c1d95] p-6 text-white shadow-float md:p-7"
              >
                <div className="flex flex-col gap-5 md:flex-row md:items-center md:justify-between">
                  <div>
                    <span className="rounded-full bg-white/15 px-3 py-1 text-[11px] font-bold tracking-[0.06em] uppercase">
                      Tiến độ điểm danh {unit}
                    </span>
                    <p className="mt-3 text-xl font-extrabold md:text-2xl">
                      Đã điểm danh {done}/{active} buổi trong {unit}
                    </p>
                    <p className="mt-1 text-sm text-white/70">
                      {conflicts > 0
                        ? `Có ${conflicts} buổi bị trùng giờ — hệ thống chỉ cảnh báo, không chặn.`
                        : `Không có buổi nào bị trùng giờ trong ${unit} này.`}
                    </p>
                  </div>
                  <div className="flex items-center gap-4 rounded-2xl bg-white/10 px-5 py-4">
                    <div>
                      <p className="text-xs font-semibold text-white/70">Hoàn thành</p>
                      <p className="text-3xl font-extrabold">{active ? Math.round((done / active) * 100) : 0}%</p>
                    </div>
                    <span className="inline-flex size-12 items-center justify-center rounded-full bg-primary">
                      <CircleCheck className="size-6" strokeWidth={2} />
                    </span>
                  </div>
                </div>
              </Reveal>

              <Reveal variant="app">
                <Card>
                  <CardHeader
                    icon={Clock}
                    title={`${DAY_LABELS[isoDay(focus)]}, ${focus.format('DD/MM/YYYY')}`}
                    subtitle={`${focusItems.length} buổi dạy${focus.format('YYYY-MM-DD') === today ? ' · Hôm nay' : ''}`}
                  />
                  <CardBody>
                    {focusItems.length === 0 ? (
                      <EmptyState icon={CalendarDays} title="Không có buổi dạy" description={`Chọn ngày khác trong ${unit} ở bên dưới.`} />
                    ) : (
                      <ul className="flex flex-col gap-3">
                        {focusItems.map((s) => (
                          <SessionRow key={s.id} s={s} onOpen={setSelected} />
                        ))}
                      </ul>
                    )}
                  </CardBody>
                </Card>
              </Reveal>

              {monthly ? (
                <Reveal variant="app">
                  <MonthCalendar month={month} sessions={list} selectedDay={focusDay} onSelectDay={setFocusDay} today={today} />
                </Reveal>
              ) : (
                <Reveal variant="app" className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-7">
                  {days.map((d) => {
                    const key = d.format('YYYY-MM-DD')
                    const items = byDay(list, d)
                    const focused = key === focus.format('YYYY-MM-DD')
                    return (
                      <div
                        key={key}
                        className={`flex flex-col rounded-3xl p-3 ${focused ? 'bg-paper ring-2 ring-primary' : 'surface'} ${items.length ? '' : 'opacity-80'}`}
                      >
                        <button
                          type="button"
                          onClick={() => setFocusDay(key)}
                          className="flex min-h-11 items-baseline justify-between px-1 text-left"
                          aria-pressed={focused}
                        >
                          <span className={`font-extrabold ${key === today ? 'text-primary' : 'text-ink'}`}>{DAY_SHORT[isoDay(d)]}</span>
                          <span className="text-xs font-bold text-ink-muted">{d.format('DD/MM')}</span>
                        </button>
                        <div className="mt-1 flex flex-1 flex-col gap-2">
                          {items.map((s) => (
                            <SessionChip key={s.id} s={s} onClick={setSelected} />
                          ))}
                          {items.length === 0 && <p className="px-1 py-3 text-center text-xs text-ink-muted">Không có buổi</p>}
                        </div>
                        <p className="mt-2 text-center text-xs font-semibold text-ink-muted">{items.length} buổi</p>
                      </div>
                    )
                  })}
                </Reveal>
              )}
            </div>
          )
        }}
      </QueryState>

      <Reveal variant="app" className="mt-6">
        <Card>
          <CardHeader
            icon={ChartColumn}
            title={`Thống kê chuyên cần ${monthly ? 'tháng' : 'tuần'}`}
            subtitle={`Tính trên các lượt điểm danh đã ghi trong ${monthly ? 'tháng' : 'tuần'} đang xem`}
          />
          <CardBody>
            <AttendanceSummary from={statsFrom} to={statsTo} />
          </CardBody>
        </Card>
      </Reveal>
      <div className="mt-6 grid grid-cols-1 gap-6 xl:grid-cols-2">
        <Reveal variant="app">
          <AbsenceRequestsCard />
        </Reveal>
        <Reveal variant="app">
          <AttendanceAlertsCard />
        </Reveal>
      </div>
      <AttendanceModal session={selected} onClose={() => setSelected(null)} />
    </>
  )
}
