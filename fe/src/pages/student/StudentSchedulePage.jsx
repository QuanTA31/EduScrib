import { useMemo, useState } from 'react'
import dayjs from 'dayjs'
import { toast } from 'sonner'
import { AlertTriangle, CalendarClock, CalendarDays, ChartColumn, ChevronLeft, ChevronRight, MapPin, MessageSquareText, Video } from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../components/ui/Badge.jsx'
import Modal from '../../components/ui/Modal.jsx'
import Segmented from '../../components/ui/Segmented.jsx'
import MonthCalendar from '../../components/ui/MonthCalendar.jsx'
import { monthGridRange } from '../../lib/calendar.js'
import { Field, Textarea } from '../../components/ui/Field.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import { EmptyState, QueryState, Skeleton } from '../../components/ui/Feedback.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import {
  useCancelAbsence,
  useMyAbsenceRequests,
  useRequestAbsence,
  useStudentAttendance,
  useStudentClasses,
  useStudentSessions,
} from '../../features/student/api.js'
import PortalFilter from '../../features/student/components/PortalFilter.jsx'
import NoClassState from '../../features/student/components/NoClassState.jsx'
import { matchPortalFilter } from '../../features/student/portalFilter.js'
import { errorMessage } from '../../lib/api.js'
import { date, day, time } from '../../lib/format.js'
import { ABSENCE_STATUS, ATTENDANCE, SESSION_TYPE } from '../../lib/labels.js'

/** Asks the teacher to excuse one upcoming session. */
function AbsenceModal({ session, onClose }) {
  const request = useRequestAbsence()
  const [reason, setReason] = useState('')
  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title="Xin nghỉ buổi học"
      subtitle={`${session.className} · ${date(session.startsAt)} ${time(session.startsAt)}. Thầy cô duyệt đơn sẽ ghi "vắng có phép".`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button
            variant="solid"
            disabled={!reason.trim() || request.isPending}
            onClick={() =>
              request.mutate(
                { sessionId: session.id, reason: reason.trim() },
                { onSuccess: () => (toast.success('Đã gửi đơn xin nghỉ'), onClose()), onError: (e) => toast.error(errorMessage(e)) },
              )
            }
          >
            Gửi đơn
          </Button>
        </>
      }
    >
      <Field label="Lý do xin nghỉ" required>
        {(id) => (
          <Textarea
            id={id}
            rows={3}
            maxLength={500}
            placeholder="VD: Con bị ốm, xin phép nghỉ buổi này."
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
        )}
      </Field>
    </Modal>
  )
}

/** One session of the student: time, class, teacher, attendance, absence request and online-room link. */
function SessionItem({ s, now, request, onAsk }) {
  const cancelAbsence = useCancelAbsence()
  return (
    <li className={`flex items-start gap-3 px-4 py-3 ${s.sessionStatus === 'CANCELLED' ? 'opacity-60' : ''}`}>
      <p className="w-12 shrink-0 text-sm font-semibold">{time(s.startsAt)}</p>
      <div className="min-w-0 flex-1">
        <p className={`truncate font-medium ${s.sessionStatus === 'CANCELLED' ? 'line-through' : ''}`}>{s.className}</p>
        <p className="truncate text-xs text-ink-muted">
          {s.teacherName} · đến {time(s.endsAt)}
          {s.sessionType !== 'REGULAR' ? ` · ${SESSION_TYPE[s.sessionType]}` : ''}
        </p>
        {s.location && (
          <p className="flex items-center gap-1 truncate text-xs text-ink-muted">
            <MapPin className="size-3 shrink-0" strokeWidth={2} aria-hidden="true" /> {s.location}
          </p>
        )}
        {s.attendanceNote && <p className="text-xs text-ink-muted">Ghi chú: {s.attendanceNote}</p>}
        <div className="mt-1 flex flex-wrap gap-1.5">
          {s.sessionStatus === 'CANCELLED' && <StatusBadge status={{ label: 'Nghỉ', tone: 'danger' }} />}
          {s.myAttendance && <StatusBadge status={ATTENDANCE[s.myAttendance]} />}
          {s.absenceRequestStatus && (
            <Badge tone={ABSENCE_STATUS[s.absenceRequestStatus].tone}>Đơn nghỉ · {ABSENCE_STATUS[s.absenceRequestStatus].label}</Badge>
          )}
          {s.overlapsOtherClass && (
            <span className="inline-flex items-center gap-1 text-xs font-medium text-danger">
              <AlertTriangle className="size-3" strokeWidth={2} /> Trùng giờ
            </span>
          )}
          {s.rescheduledFrom && (
            <span className="inline-flex items-center gap-1 text-xs text-ink-muted">
              <CalendarClock className="size-3" strokeWidth={2} /> Đã dời từ {day(s.rescheduledFrom).format('DD/MM HH:mm')}
            </span>
          )}
        </div>
        {s.sessionStatus === 'SCHEDULED' && new Date(s.endsAt).getTime() > now && (
          <div className="mt-2">
            {s.absenceRequestStatus === 'PENDING' && request ? (
              <Button
                variant="ghost"
                size="xs"
                disabled={cancelAbsence.isPending}
                onClick={() =>
                  cancelAbsence.mutate(request.id, {
                    onSuccess: () => toast.success('Đã rút đơn xin nghỉ'),
                    onError: (e) => toast.error(errorMessage(e)),
                  })
                }
              >
                Rút đơn xin nghỉ
              </Button>
            ) : (
              s.absenceRequestStatus !== 'APPROVED' && (
                <Button variant="soft" size="xs" onClick={() => onAsk(s)}>
                  <MessageSquareText className="size-3.5" strokeWidth={2} /> Xin nghỉ
                </Button>
              )
            )}
          </div>
        )}
      </div>
      {s.meetingUrl && s.sessionStatus !== 'CANCELLED' && (
        <Button variant="ghost" size="icon" href={s.meetingUrl} target="_blank" rel="noreferrer" aria-label="Vào phòng học online">
          <Video className="size-4" strokeWidth={1.5} />
        </Button>
      )}
    </li>
  )
}

const ATTENDANCE_ITEMS = [
  ['present', 'Đúng giờ', 'bg-success'],
  ['late', 'Đi muộn', 'bg-warning'],
  ['absentExcused', 'Có phép', 'bg-info'],
  ['absentUnexcused', 'Không phép', 'bg-danger'],
]

/** Counts and rate (percent, same formula as the server: (present + late) / total) of attendance rows. */
function summarize(rows) {
  const count = (status) => rows.filter((r) => r.status === status).length
  const present = count('PRESENT')
  const late = count('LATE')
  return {
    present,
    late,
    absentExcused: count('ABSENT_EXCUSED'),
    absentUnexcused: count('ABSENT_UNEXCUSED'),
    rate: rows.length ? ((present + late) * 100) / rows.length : 0,
  }
}

/** Own attendance across all teachers, narrowed by the teacher/class filter: counts, rate and the latest marks. */
function AttendanceCard({ filter, classes }) {
  const attendance = useStudentAttendance()
  const [showAll, setShowAll] = useState(false)
  const allRows = attendance.data?.history
  if (allRows && allRows.length === 0) return null
  const multiTeacher = new Set((allRows ?? []).map((r) => r.teacherName)).size > 1
  return (
    <Card>
      <CardHeader
        icon={ChartColumn}
        title="Chuyên cần của bạn"
        subtitle={filter ? `Theo bộ lọc: ${filter.slice(2)}` : 'Tính trên các buổi thầy cô đã điểm danh'}
      />
      <QueryState query={attendance} skeleton={<Skeleton className="m-5 h-24 rounded-2xl" />}>
        {(a) => {
          const history = a.history.filter((r) => matchPortalFilter(r, filter, classes))
          const stats = summarize(history)
          const rows = showAll ? history : history.slice(0, 5)
          return (
            <CardBody className="flex flex-col gap-4">
              <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-5">
                <div className="col-span-2 rounded-2xl bg-primary-soft p-3 sm:col-span-1">
                  <p className="text-xs font-semibold text-primary">Tỉ lệ chuyên cần</p>
                  <p className="mt-0.5 text-xl font-extrabold text-primary tabular-nums">
                    {history.length ? `${Math.round(stats.rate)}%` : '—'}
                  </p>
                </div>
                {ATTENDANCE_ITEMS.map(([key, label, dot]) => (
                  <div key={key} className="rounded-2xl bg-[#f1f5f9] p-3">
                    <p className="flex items-center gap-1.5 text-xs font-semibold text-ink-muted">
                      <span className={`size-2 rounded-full ${dot}`} aria-hidden="true" /> {label}
                    </p>
                    <p className="mt-0.5 text-xl font-extrabold tabular-nums">{stats[key]}</p>
                  </div>
                ))}
              </div>
              {history.length === 0 && <p className="text-center text-sm text-ink-muted">Chưa có buổi điểm danh nào của lựa chọn này</p>}
              {history.length > 0 && (
                <ul className="divide-y divide-line rounded-2xl border border-line">
                  {rows.map((r) => (
                    <li key={r.sessionId} className="flex items-center justify-between gap-3 px-4 py-2.5 text-sm">
                      <span className="min-w-0">
                        <span className="block truncate font-semibold">{r.className}</span>
                        <span className="text-xs text-ink-muted">
                          {date(r.startsAt)} {time(r.startsAt)}
                          {multiTeacher && r.teacherName ? ` · ${r.teacherName}` : ''}
                          {r.note ? ` · ${r.note}` : ''}
                        </span>
                      </span>
                      <StatusBadge status={ATTENDANCE[r.status]} />
                    </li>
                  ))}
                </ul>
              )}
              {history.length > 5 && (
                <Button variant="ghost" size="sm" className="self-center" onClick={() => setShowAll((v) => !v)}>
                  {showAll ? 'Thu gọn' : `Xem tất cả ${history.length} buổi`}
                </Button>
              )}
            </CardBody>
          )
        }}
      </QueryState>
    </Card>
  )
}

const VIEWS = [
  { value: 'week', label: 'Tuần' },
  { value: 'month', label: 'Tháng' },
]

export default function StudentSchedulePage() {
  const [view, setView] = useState('week')
  const [weekStart, setWeekStart] = useState(() => dayjs().startOf('isoWeek'))
  const [month, setMonth] = useState(() => dayjs().startOf('month'))
  const [focusDay, setFocusDay] = useState(() => dayjs().format('YYYY-MM-DD'))
  const [filter, setFilter] = useState('')
  const monthly = view === 'month'
  const range = monthly ? monthGridRange(month) : { from: weekStart.format('YYYY-MM-DD'), to: weekStart.add(6, 'day').format('YYYY-MM-DD') }
  const sessions = useStudentSessions(range.from, range.to)
  const classesQuery = useStudentClasses()
  const classes = classesQuery.data ?? []
  const noClass = classesQuery.data?.length === 0
  const days = useMemo(() => Array.from({ length: 7 }, (_, i) => weekStart.add(i, 'day')), [weekStart])
  const today = dayjs().format('YYYY-MM-DD')
  const [now] = useState(() => Date.now())
  const absences = useMyAbsenceRequests()
  const [asking, setAsking] = useState(null)
  const move = (step) => {
    if (monthly) {
      const next = month.add(step, 'month')
      setMonth(next)
      setFocusDay(next.isSame(dayjs(), 'month') ? today : next.format('YYYY-MM-DD'))
    } else setWeekStart((w) => w.add(step, 'week'))
  }
  const changeView = (next) => {
    setView(next)
    if (next === 'month') setMonth(dayjs(focusDay).startOf('month'))
    else setWeekStart(dayjs(focusDay).startOf('isoWeek'))
  }
  // Latest request per session, to withdraw a pending one
  const requestBySession = Object.fromEntries((absences.data ?? []).map((r) => [r.sessionId, r]))

  return (
    <>
      <PageHeader
        icon={CalendarDays}
        eyebrow="Cổng học viên"
        title="Lịch học & điểm danh"
        description="Gộp lịch của tất cả thầy cô. Buổi trùng giờ được đánh dấu để bạn báo lại."
        actions={
          <div className="flex items-center gap-1 surface rounded-2xl p-1 ">
            <Button variant="ghost" size="icon" aria-label={monthly ? 'Tháng trước' : 'Tuần trước'} onClick={() => move(-1)}>
              <ChevronLeft className="size-4" strokeWidth={1.5} />
            </Button>
            <span className="px-2 text-sm font-medium whitespace-nowrap">
              {monthly ? `Tháng ${month.format('MM/YYYY')}` : `${weekStart.format('DD/MM')} – ${weekStart.add(6, 'day').format('DD/MM')}`}
            </span>
            <Button variant="ghost" size="icon" aria-label={monthly ? 'Tháng sau' : 'Tuần sau'} onClick={() => move(1)}>
              <ChevronRight className="size-4" strokeWidth={1.5} />
            </Button>
          </div>
        }
      />
      <Reveal variant="app" className="mb-5 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <Segmented options={VIEWS} value={view} onChange={changeView} label="Kiểu xem lịch" />
        <PortalFilter value={filter} onChange={setFilter} />
      </Reveal>
      <QueryState query={sessions} skeleton={<Skeleton className="h-96" />}>
        {(all) => {
          if (noClass && all.length === 0) return <NoClassState framed />
          const list = all.filter((s) => matchPortalFilter(s, filter, classes))
          if (monthly) {
            const items = list.filter((s) => day(s.startsAt).format('YYYY-MM-DD') === focusDay)
            return (
              <div className="grid grid-cols-1 gap-5 xl:grid-cols-3">
                <Reveal variant="app" className="xl:col-span-2">
                  <MonthCalendar month={month} sessions={list} selectedDay={focusDay} onSelectDay={setFocusDay} today={today} />
                </Reveal>
                <Reveal variant="app">
                  <Card>
                    <div className="flex items-center justify-between border-b border-line px-4 py-2.5">
                      <p className="text-sm font-semibold capitalize">{dayjs(focusDay).format('dddd, DD/MM/YYYY')}</p>
                      {focusDay === today && <span className="text-xs font-semibold text-primary">Hôm nay</span>}
                    </div>
                    {items.length === 0 ? (
                      <EmptyState icon={CalendarDays} title="Không có buổi học" description="Chọn ngày khác trên lịch." />
                    ) : (
                      <ul className="divide-y divide-line">
                        {items.map((s) => (
                          <SessionItem key={s.id} s={s} now={now} request={requestBySession[s.id]} onAsk={setAsking} />
                        ))}
                      </ul>
                    )}
                  </Card>
                </Reveal>
              </div>
            )
          }
          const dayItems = days.map((d) => ({
            d,
            items: list.filter((s) => day(s.startsAt).format('YYYY-MM-DD') === d.format('YYYY-MM-DD')),
          }))
          const emptyDays = dayItems.filter((x) => x.items.length === 0).map((x) => x.d)
          return (
            <>
              {emptyDays.length === 7 ? (
                <div className="surface rounded-3xl md:hidden">
                  <EmptyState icon={CalendarDays} title="Tuần này không có buổi học" description="Chuyển tuần khác để xem lịch." />
                </div>
              ) : (
                emptyDays.length > 0 && (
                  <p className="mb-3 border-b border-line pb-3 text-sm text-ink-muted md:hidden">
                    Không có buổi:{' '}
                    {emptyDays.map((d, i) => (
                      <span key={d.valueOf()}>
                        {i > 0 && ', '}
                        {d.format('YYYY-MM-DD') === today ? <strong className="font-bold text-ink">Hôm nay</strong> : d.format('dd DD/MM')}
                      </span>
                    ))}
                  </p>
                )
              )}
              <RevealGroup className="grid grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-3">
                {dayItems.map(({ d, items }) => {
                  const isToday = d.format('YYYY-MM-DD') === today
                  return (
                    <RevealItem key={d.valueOf()} variant="app" className={items.length === 0 ? 'hidden md:block' : ''}>
                      <Card className={`h-full ${isToday ? 'ring-1 ring-primary/40' : ''}`}>
                        <div className="flex items-center justify-between border-b border-line px-4 py-2.5">
                          <p className="text-sm font-semibold capitalize">{d.format('dddd, DD/MM')}</p>
                          {isToday && <span className="text-xs font-semibold text-primary">Hôm nay</span>}
                        </div>
                        <ul className="divide-y divide-line">
                          {items.length === 0 && <li className="px-4 py-3 text-sm text-ink-muted">Không có buổi học</li>}
                          {items.map((s) => (
                            <SessionItem key={s.id} s={s} now={now} request={requestBySession[s.id]} onAsk={setAsking} />
                          ))}
                        </ul>
                      </Card>
                    </RevealItem>
                  )
                })}
              </RevealGroup>
            </>
          )
        }}
      </QueryState>
      {!noClass && (
        <Reveal variant="app" className="mt-6">
          <AttendanceCard filter={filter} classes={classes} />
        </Reveal>
      )}
      {asking && <AbsenceModal session={asking} onClose={() => setAsking(null)} />}
    </>
  )
}
