import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { toast } from 'sonner'
import {
  Banknote,
  CalendarCheck,
  ChevronRight,
  Clock,
  CalendarDays,
  ClipboardList,
  Copy,
  GraduationCap,
  Info,
  MapPin,
  Pencil,
  Plus,
  RefreshCw,
  School,
  UserPlus,
  Users,
  ChartColumn,
} from 'lucide-react'
import Tabs from '../../../components/ui/Tabs.jsx'
import Button from '../../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import DataTable from '../../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import ConfirmDialog from '../../../components/ui/ConfirmDialog.jsx'
import { Field, Input } from '../../../components/ui/Field.jsx'
import ClassFormModal from '../../../features/teacher/components/ClassFormModal.jsx'
import ScheduleEditModal from '../../../features/teacher/components/ScheduleEditModal.jsx'
import SessionFormModal from '../../../features/teacher/components/SessionFormModal.jsx'
import AttendanceModal from '../../../features/teacher/components/AttendanceModal.jsx'
import EnrollModal from '../../../features/teacher/components/EnrollModal.jsx'
import StudentFormModal from '../../../features/teacher/components/StudentFormModal.jsx'
import EnrollmentTuitionModal from '../../../features/teacher/components/EnrollmentTuitionModal.jsx'
import GenerateInvoicesModal from '../../../features/teacher/components/GenerateInvoicesModal.jsx'
import InvoiceDetailModal from '../../../features/teacher/components/InvoiceDetailModal.jsx'
import Gradebook from '../../../features/teacher/components/Gradebook.jsx'
import AttendanceSummary from '../../../features/teacher/components/AttendanceSummary.jsx'
import CopyFromClassModal from '../../../features/teacher/components/CopyFromClassModal.jsx'
import ClassDiscountsCard from '../../../features/teacher/components/ClassDiscountsCard.jsx'
import {
  useClass,
  useClassSessions,
  useClassStatus,
  useCopyTuitionPolicy,
  useInvoices,
  usePauseEnrollment,
  useRoster,
  useRotateJoinCode,
  useWithdraw,
} from '../../../features/teacher/api.js'
import { CLASS_STATUS, ENROLLMENT_STATUS, invoiceBadge, SESSION_STATUS, SESSION_TYPE } from '../../../lib/labels.js'
import { date, DAY_LABELS, feeLabel, isoDate, money, shortTime, time } from '../../../lib/format.js'
import { errorMessage } from '../../../lib/api.js'

const TABS = [
  { value: 'overview', label: 'Tổng quan', icon: Info },
  { value: 'sessions', label: 'Buổi học', icon: CalendarDays },
  { value: 'students', label: 'Học viên', icon: Users },
  { value: 'tuition', label: 'Học phí', icon: Banknote },
  { value: 'grades', label: 'Bảng điểm', icon: GraduationCap },
]

function Overview({ c }) {
  const [today] = useState(() => isoDate(new Date()))
  const [thirtyDaysAgo] = useState(() => isoDate(new Date(Date.now() - 29 * 86_400_000)))
  const [editing, setEditing] = useState(false)
  const [editingSchedule, setEditingSchedule] = useState(false)
  const changeStatus = useClassStatus(c.id)
  const rotate = useRotateJoinCode(c.id)
  // Status awaiting confirmation: 'ENDED' | 'CANCELLED' | null
  const [confirmStatus, setConfirmStatus] = useState(null)
  const setStatus = (status, message) =>
    changeStatus.mutate(status, {
      onSuccess: () => {
        toast.success(message)
        setConfirmStatus(null)
      },
      onError: (e) => toast.error(errorMessage(e)),
    })

  return (
    <div className="grid grid-cols-1 gap-5 xl:grid-cols-3">
      <Reveal variant="app" className="xl:col-span-2">
        <Card>
          <CardHeader
            title="Thông tin lớp học & mô tả"
            icon={Info}
            actions={
              c.classStatus !== 'CANCELLED' && (
                <Button variant="secondary" size="sm" onClick={() => setEditing(true)}>
                  <Pencil className="size-4" strokeWidth={1.5} /> Sửa
                </Button>
              )
            }
          />
          <CardBody>
            {c.publicDescription && <p className="mb-5 text-sm leading-relaxed text-ink-muted md:text-base">{c.publicDescription}</p>}
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              {[
                {
                  icon: Clock,
                  label: 'Lịch học cố định',
                  value: c.weeklySlots.map((s) => DAY_LABELS[s.dayOfWeek]).join(', ') || 'Chưa có lịch',
                  extra: c.weeklySlots[0] && `${shortTime(c.weeklySlots[0].startTime)} – ${shortTime(c.weeklySlots[0].endTime)}`,
                },
                {
                  icon: CalendarDays,
                  label: 'Thời gian',
                  value: `${date(c.startDate)} → ${c.endDate ? date(c.endDate) : 'không giới hạn'}`,
                },
                {
                  icon: MapPin,
                  label: 'Địa điểm & phòng học',
                  value: c.location || (c.defaultMeetingUrl ? 'Học online' : 'Chưa ghi địa điểm'),
                  extra: c.defaultMeetingUrl && (
                    <a
                      href={c.defaultMeetingUrl}
                      target="_blank"
                      rel="noreferrer"
                      className="inline-flex min-h-11 items-center break-all hover:underline md:min-h-0"
                    >
                      Mở phòng học online
                    </a>
                  ),
                },
                {
                  icon: Banknote,
                  label: 'Học phí',
                  value: feeLabel(c.tuitionPolicy?.feeModel, c.tuitionPolicy?.feeAmount, c.tuitionPolicy?.packageSessionCount),
                  extra: [
                    c.tuitionPolicy?.feeModel === 'PER_SESSION' &&
                      (c.tuitionPolicy.chargesUnexcusedAbsence || c.tuitionPolicy.chargesExcusedAbsence
                        ? 'Buổi vắng có tính tiền'
                        : 'Buổi vắng không tính tiền'),
                    c.tuitionPolicy?.earlyDiscountType &&
                      `Đóng trong ${c.tuitionPolicy.earlyDiscountDays} ngày giảm ${
                        c.tuitionPolicy.earlyDiscountType === 'PERCENTAGE'
                          ? `${c.tuitionPolicy.earlyDiscountValue}%`
                          : money(c.tuitionPolicy.earlyDiscountValue)
                      }`,
                  ]
                    .filter(Boolean)
                    .join(' · '),
                },
              ].map((tile) => (
                <div key={tile.label} className="flex gap-3 rounded-2xl bg-[#f1f5f9] p-4">
                  <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-xl bg-paper text-primary">
                    <tile.icon className="size-5" strokeWidth={1.75} />
                  </span>
                  <div className="min-w-0 text-sm">
                    <p className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">{tile.label}</p>
                    <p className="mt-1 font-bold text-ink">{tile.value}</p>
                    {tile.extra && <p className="mt-0.5 text-xs font-semibold text-primary">{tile.extra}</p>}
                  </div>
                </div>
              ))}
            </div>
          </CardBody>
        </Card>
        <Card className="mt-5">
          <CardHeader icon={ChartColumn} title="Chuyên cần 30 ngày qua" subtitle="Tính trên các lượt điểm danh của lớp" />
          <CardBody>
            <AttendanceSummary from={thirtyDaysAgo} to={today} classId={c.id} />
          </CardBody>
        </Card>
      </Reveal>
      <div className="flex flex-col gap-5">
        <Reveal variant="app">
          <Card>
            <CardHeader
              title="Lịch tuần"
              actions={
                c.classStatus === 'ACTIVE' && (
                  <Button variant="ghost" size="xs" onClick={() => setEditingSchedule(true)}>
                    Sửa lịch
                  </Button>
                )
              }
            />
            <ul className="divide-y divide-line">
              {c.weeklySlots.map((s) => (
                <li key={s.id} className="flex items-center justify-between px-5 py-3 text-sm">
                  <span className="font-medium">{DAY_LABELS[s.dayOfWeek]}</span>
                  <span className="text-ink-muted">
                    {shortTime(s.startTime)} – {shortTime(s.endTime)}
                  </span>
                </li>
              ))}
            </ul>
          </Card>
        </Reveal>
        <Reveal variant="app">
          <Card>
            <CardHeader title="Mã lớp" subtitle="Học viên đã đăng nhập nhập mã để xin vào lớp" />
            <CardBody className="flex flex-col gap-3">
              <div className="flex items-center justify-between gap-3">
                <span className="font-mono text-2xl font-semibold tracking-[0.2em] text-ink">{c.joinCode ?? '—'}</span>
                <div className="flex gap-1">
                  <Button
                    variant="ghost"
                    size="icon"
                    aria-label="Sao chép mã lớp"
                    onClick={() => navigator.clipboard?.writeText(c.joinCode).then(() => toast.success('Đã sao chép mã lớp'))}
                  >
                    <Copy className="size-4" strokeWidth={1.5} />
                  </Button>
                  <Button
                    variant="ghost"
                    size="icon"
                    aria-label="Tạo mã mới"
                    onClick={() => rotate.mutate(null, { onSuccess: () => toast.success('Đã tạo mã lớp mới, mã cũ hết hiệu lực') })}
                  >
                    <RefreshCw className="size-4" strokeWidth={1.5} />
                  </Button>
                </div>
              </div>
              <Button variant="secondary" size="sm" onClick={() => rotate.mutate(!c.acceptingJoinRequests)}>
                {c.acceptingJoinRequests ? 'Tạm ngừng nhận học viên mới' : 'Mở nhận học viên mới'}
              </Button>
            </CardBody>
          </Card>
        </Reveal>
        <Reveal variant="app">
          <Card>
            <CardHeader title="Trạng thái lớp" />
            <CardBody className="flex flex-col gap-2">
              {c.classStatus === 'ACTIVE' && (
                <Button variant="secondary" size="sm" onClick={() => setStatus('PAUSED', 'Đã tạm dừng lớp')}>
                  Tạm dừng lớp
                </Button>
              )}
              {c.classStatus === 'PAUSED' && (
                <Button
                  variant="solid"
                  size="sm"
                  onClick={() => setStatus('ACTIVE', 'Lớp hoạt động lại — các buổi bị huỷ do tạm dừng đã được khôi phục')}
                >
                  Mở lại lớp
                </Button>
              )}
              {['ACTIVE', 'PAUSED'].includes(c.classStatus) && (
                <>
                  <Button variant="secondary" size="sm" onClick={() => setConfirmStatus('ENDED')}>
                    Kết thúc lớp
                  </Button>
                  <Button variant="danger-ghost" size="sm" onClick={() => setConfirmStatus('CANCELLED')}>
                    Huỷ lớp
                  </Button>
                </>
              )}
              {c.classStatus === 'ENDED' && (
                <>
                  <p className="text-sm text-ink-muted">Lớp đã kết thúc. Mở lại để tiếp tục xếp buổi theo lịch tuần.</p>
                  <Button
                    variant="solid"
                    size="sm"
                    disabled={changeStatus.isPending}
                    onClick={() => setStatus('ACTIVE', 'Lớp hoạt động lại — các buổi bị huỷ khi kết thúc lớp đã được khôi phục')}
                  >
                    Mở lại lớp
                  </Button>
                </>
              )}
              {c.classStatus === 'CANCELLED' && <p className="text-sm text-ink-muted">Lớp đã huỷ, không thể mở lại.</p>}
            </CardBody>
          </Card>
        </Reveal>
      </div>
      <ClassFormModal open={editing} onClose={() => setEditing(false)} classroom={c} />
      {editingSchedule && <ScheduleEditModal open onClose={() => setEditingSchedule(false)} classroom={c} />}
      <ConfirmDialog
        open={confirmStatus === 'ENDED'}
        onClose={() => setConfirmStatus(null)}
        tone="primary"
        title="Kết thúc lớp?"
        description="Các buổi tương lai sẽ bị huỷ. Bạn có thể mở lại lớp sau trong mục Trạng thái lớp."
        confirmLabel="Kết thúc lớp"
        pending={changeStatus.isPending}
        onConfirm={() => setStatus('ENDED', 'Đã kết thúc lớp')}
      />
      <ConfirmDialog
        open={confirmStatus === 'CANCELLED'}
        onClose={() => setConfirmStatus(null)}
        title="Huỷ lớp?"
        description="Không thể hoàn tác."
        confirmLabel="Huỷ lớp"
        pending={changeStatus.isPending}
        onConfirm={() => setStatus('CANCELLED', 'Đã huỷ lớp')}
      />
    </div>
  )
}

const DAY_MS = 24 * 60 * 60 * 1000

/** Finished, non-cancelled sessions of the last 14 days with no attendance yet, newest first (max 10). */
function unmarkedSessions(list, now) {
  return list
    .filter((s) => s.sessionStatus !== 'CANCELLED' && s.attendanceCount === 0)
    .filter((s) => new Date(s.endsAt).getTime() < now && new Date(s.endsAt).getTime() >= now - 14 * DAY_MS)
    .sort((a, b) => new Date(b.startsAt) - new Date(a.startsAt))
    .slice(0, 10)
}

/** Session the hero attendance button opens: today's closest session, else the latest unmarked one, else null. */
function pickAttendanceTarget(list, now) {
  const today = new Date(now).toDateString()
  const todays = list.filter((s) => s.sessionStatus !== 'CANCELLED' && new Date(s.startsAt).toDateString() === today)
  const upcoming = todays.filter((s) => new Date(s.endsAt).getTime() >= now).sort((a, b) => new Date(a.startsAt) - new Date(b.startsAt))
  if (upcoming.length) return upcoming[0]
  const past = todays.sort((a, b) => new Date(b.startsAt) - new Date(a.startsAt))
  if (past.length) return past[0]
  return unmarkedSessions(list, now)[0] ?? null
}

function Sessions({ c }) {
  const sessions = useClassSessions(c.id)
  const [selected, setSelected] = useState(null)
  const [adding, setAdding] = useState(false)
  const [showPast, setShowPast] = useState(false)
  const [now] = useState(() => Date.now())
  const missing = sessions.data ? unmarkedSessions(sessions.data, now).length : 0

  return (
    <Card>
      <CardHeader
        title="Buổi học"
        subtitle={`Buổi học được tạo tự động theo lịch tuần (8 tuần tới).${missing > 0 ? ` · ${missing} buổi chưa điểm danh` : ''}`}
        actions={
          <>
            <Button variant="ghost" size="sm" onClick={() => setShowPast((v) => !v)}>
              {showPast ? 'Xem buổi sắp tới' : 'Xem buổi đã qua'}
            </Button>
            <Button variant="solid" size="sm" onClick={() => setAdding(true)} disabled={c.classStatus === 'CANCELLED'}>
              <Plus className="size-4" strokeWidth={1.5} /> Thêm buổi
            </Button>
          </>
        }
      />
      <QueryState query={sessions}>
        {(list) => {
          const unmarked = showPast ? [] : unmarkedSessions(list, now)
          const unmarkedIds = new Set(unmarked.map((s) => s.id))
          const rows = [
            ...unmarked,
            ...list
              .filter((s) => (showPast ? new Date(s.startsAt).getTime() < now : new Date(s.endsAt).getTime() >= now))
              .sort((a, b) => (showPast ? new Date(b.startsAt) - new Date(a.startsAt) : new Date(a.startsAt) - new Date(b.startsAt))),
          ]
          return (
            <>
              <DataTable
                rows={rows}
                onRowClick={setSelected}
                mobileTitle={(s) => `${date(s.startsAt)} · ${time(s.startsAt)}–${time(s.endsAt)}`}
                empty={<EmptyState title={showPast ? 'Chưa có buổi đã qua' : 'Không có buổi sắp tới'} />}
                columns={[
                  {
                    key: 'date',
                    header: 'Ngày',
                    hideOnMobile: true,
                    render: (s) => <span className="font-medium">{date(s.startsAt)}</span>,
                  },
                  { key: 'time', header: 'Giờ', hideOnMobile: true, render: (s) => `${time(s.startsAt)}–${time(s.endsAt)}` },
                  {
                    key: 'type',
                    header: 'Loại',
                    render: (s) =>
                      s.sessionType === 'REGULAR' ? SESSION_TYPE.REGULAR : <Badge tone="info">{SESSION_TYPE[s.sessionType]}</Badge>,
                  },
                  {
                    key: 'topic',
                    header: 'Nội dung',
                    render: (s) => (
                      <div>
                        <p>{s.lessonTopic || s.cancellationReason || '—'}</p>
                        {s.location && <p className="text-xs text-ink-muted">{s.location}</p>}
                      </div>
                    ),
                  },
                  { key: 'attendance', header: 'Điểm danh', render: (s) => (s.attendanceCount ? `${s.attendanceCount} học viên` : '—') },
                  {
                    key: 'status',
                    header: 'Trạng thái',
                    render: (s) =>
                      unmarkedIds.has(s.id) ? (
                        <Badge tone="warning">Chưa điểm danh</Badge>
                      ) : (
                        <StatusBadge status={SESSION_STATUS[s.sessionStatus]} />
                      ),
                  },
                ]}
              />
              <SessionFormModal
                open={adding}
                onClose={() => setAdding(false)}
                classId={c.id}
                cancelledSessions={list.filter((s) => s.sessionStatus === 'CANCELLED')}
              />
            </>
          )
        }}
      </QueryState>
      <AttendanceModal session={selected} onClose={() => setSelected(null)} />
    </Card>
  )
}

function Students({ c }) {
  const roster = useRoster(c.id)
  const withdraw = useWithdraw()
  const pause = usePauseEnrollment()
  const [adding, setAdding] = useState(false)
  const [creating, setCreating] = useState(false)
  const [tuitionEntry, setTuitionEntry] = useState(null)
  const [today] = useState(() => isoDate(new Date()))
  // Roster entry being withdrawn and the chosen leaving day
  const [leaving, setLeaving] = useState(null)
  const [leftOn, setLeftOn] = useState('')

  const askWithdraw = (entry) => {
    setLeftOn(today)
    setLeaving(entry)
  }
  const confirmWithdraw = () =>
    withdraw.mutate(
      { enrollmentId: leaving.enrollmentId, leftOn },
      {
        onSuccess: () => {
          toast.success('Đã cho học viên nghỉ lớp')
          setLeaving(null)
        },
        onError: (e) => toast.error(errorMessage(e)),
      },
    )

  return (
    <Card>
      <CardHeader
        title="Học viên trong lớp"
        actions={
          <>
            <Button variant="secondary" size="sm" onClick={() => setAdding(true)}>
              Thêm học viên có sẵn
            </Button>
            <Button variant="solid" size="sm" onClick={() => setCreating(true)}>
              <Plus className="size-4" strokeWidth={1.5} /> Học viên mới
            </Button>
          </>
        }
      />
      <QueryState query={roster}>
        {(rows) => (
          <>
            <DataTable
              rows={rows}
              rowKey="enrollmentId"
              mobileTitle={(r) => r.displayName}
              empty={
                <EmptyState
                  icon={Users}
                  title="Lớp chưa có học viên"
                  description="Thêm học viên hoặc gửi mã lớp để học viên xin vào lớp."
                />
              }
              columns={[
                {
                  key: 'displayName',
                  header: 'Học viên',
                  hideOnMobile: true,
                  render: (r) => <span className="font-medium">{r.displayName}</span>,
                },
                {
                  key: 'account',
                  header: 'Tài khoản',
                  render: (r) => (r.hasAccount ? <Badge tone="info">Có tài khoản</Badge> : <Badge>Không tài khoản</Badge>),
                },
                { key: 'enrolledOn', header: 'Vào lớp', render: (r) => date(r.enrolledOn) },
                { key: 'attendance', header: 'Có mặt / vắng', render: (r) => `${r.presentCount} / ${r.absentCount}` },
                { key: 'status', header: 'Trạng thái', render: (r) => <StatusBadge status={ENROLLMENT_STATUS[r.enrollmentStatus]} /> },
                {
                  key: 'actions',
                  header: '',
                  className: 'text-right',
                  render: (r) =>
                    r.enrollmentStatus !== 'WITHDRAWN' && (
                      <div className="flex flex-wrap justify-end gap-1">
                        <Button variant="ghost" size="xs" onClick={() => setTuitionEntry(r)}>
                          Học phí riêng
                        </Button>
                        <Button
                          variant="ghost"
                          size="xs"
                          onClick={() => pause.mutate({ id: r.enrollmentId, paused: r.enrollmentStatus === 'ACTIVE' })}
                        >
                          {r.enrollmentStatus === 'ACTIVE' ? 'Tạm nghỉ' : 'Học lại'}
                        </Button>
                        <Button variant="danger-ghost" size="xs" onClick={() => askWithdraw(r)}>
                          Nghỉ học
                        </Button>
                      </div>
                    ),
                },
              ]}
            />
            <EnrollModal
              open={adding}
              onClose={() => setAdding(false)}
              classId={c.id}
              enrolledStudentIds={rows.filter((r) => r.enrollmentStatus !== 'WITHDRAWN').map((r) => r.studentId)}
            />
          </>
        )}
      </QueryState>
      <StudentFormModal open={creating} onClose={() => setCreating(false)} defaultClassId={c.id} />
      <EnrollmentTuitionModal entry={tuitionEntry} onClose={() => setTuitionEntry(null)} />
      <ConfirmDialog
        open={!!leaving}
        onClose={() => setLeaving(null)}
        title={leaving ? `Cho ${leaving.displayName} nghỉ học lớp này?` : 'Nghỉ học'}
        description="Điểm danh và phiếu đã lập được giữ nguyên — phiếu đã lập không tự thay đổi."
        confirmLabel="Nghỉ học"
        pending={withdraw.isPending}
        onConfirm={confirmWithdraw}
      >
        <Field label="Ngày nghỉ" required hint={leaving ? `Từ ngày vào lớp ${date(leaving.enrolledOn)} đến hôm nay.` : undefined}>
          {(id) => (
            <Input
              id={id}
              type="date"
              min={leaving?.enrolledOn ?? undefined}
              max={today}
              value={leftOn}
              onChange={(e) => setLeftOn(e.target.value)}
            />
          )}
        </Field>
      </ConfirmDialog>
    </Card>
  )
}

function Tuition({ c }) {
  const invoices = useInvoices({ classId: c.id })
  const [copying, setCopying] = useState(false)
  const copyPolicy = useCopyTuitionPolicy(c.id)
  const [generating, setGenerating] = useState(false)
  const [selected, setSelected] = useState(null)
  return (
    <div className="flex flex-col gap-5">
      <ClassDiscountsCard classId={c.id} feeModel={c.tuitionPolicy?.feeModel} disabled={c.classStatus === 'CANCELLED'} />
      <Card>
        <CardHeader
          title="Phiếu học phí của lớp"
          actions={
            <>
              <Button variant="secondary" size="sm" onClick={() => setCopying(true)} disabled={c.classStatus === 'CANCELLED'}>
                <Copy className="size-4" strokeWidth={1.5} /> Sao chép học phí
              </Button>
              <Button variant="solid" size="sm" onClick={() => setGenerating(true)}>
                <ClipboardList className="size-4" strokeWidth={1.5} /> Lập phiếu theo kỳ
              </Button>
            </>
          }
        />
        <QueryState query={invoices}>
          {(rows) => (
            <DataTable
              rows={rows}
              onRowClick={(i) => setSelected(i.id)}
              mobileTitle={(i) => i.studentName}
              empty={
                <EmptyState
                  icon={Banknote}
                  title="Chưa có phiếu học phí"
                  description="Lập phiếu theo kỳ để hệ thống tự tính từ điểm danh."
                />
              }
              columns={[
                { key: 'invoiceNumber', header: 'Số phiếu', render: (i) => <span className="font-mono text-xs">{i.invoiceNumber}</span> },
                { key: 'studentName', header: 'Học viên', hideOnMobile: true },
                { key: 'period', header: 'Kỳ', render: (i) => `${date(i.periodStart)} – ${date(i.periodEnd)}` },
                { key: 'total', header: 'Phải đóng', className: 'text-right', render: (i) => money(i.totalAmount) },
                { key: 'remaining', header: 'Còn lại', className: 'text-right', render: (i) => money(i.remainingAmount) },
                { key: 'status', header: 'Trạng thái', render: (i) => <StatusBadge status={invoiceBadge(i)} /> },
              ]}
            />
          )}
        </QueryState>
        {copying && (
          <CopyFromClassModal
            classId={c.id}
            title="Sao chép học phí từ lớp khác"
            subtitle="Cách tính, mức học phí, quy tắc buổi vắng và ưu đãi đóng sớm được áp dụng từ hôm nay; phiếu đã lập không đổi."
            label="Lấy học phí của lớp"
            successMessage="Đã sao chép cấu hình học phí"
            mutation={copyPolicy}
            canCopy={(x) => !!x.feeModel}
            preview={(x) => feeLabel(x.feeModel, x.feeAmount)}
            onClose={() => setCopying(false)}
          />
        )}
        <GenerateInvoicesModal open={generating} onClose={() => setGenerating(false)} defaultClassId={c.id} />
        <InvoiceDetailModal invoiceId={selected} onClose={() => setSelected(null)} />
      </Card>
    </div>
  )
}

function ClassHero({ c, onTab }) {
  const sessions = useClassSessions(c.id)
  const [now] = useState(() => Date.now())
  const [marking, setMarking] = useState(null)
  const target = sessions.data ? pickAttendanceTarget(sessions.data, now) : null
  const copyCode = () => navigator.clipboard?.writeText(c.joinCode).then(() => toast.success('Đã sao chép mã lớp'))
  return (
    <>
      <Reveal variant="app" className="surface mb-6 rounded-3xl p-5 md:p-7">
        <div className="flex flex-col gap-5 lg:flex-row lg:items-center lg:justify-between">
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge status={CLASS_STATUS[c.classStatus]} />
              {c.joinCode && (
                <button
                  type="button"
                  onClick={copyCode}
                  className="inline-flex min-h-11 items-center gap-1.5 rounded-full bg-[#f1f5f9] px-3 md:min-h-7 text-xs font-bold text-ink hover:bg-primary-soft"
                >
                  Mã lớp: {c.joinCode} <Copy className="size-3.5" strokeWidth={2} />
                </button>
              )}
              <Badge tone="primary">
                <Users className="size-3.5" strokeWidth={2} /> {c.studentCount}
                {c.capacity ? `/${c.capacity}` : ''} học viên
              </Badge>
              {c.tuitionPolicy && (
                <Badge tone="accent">
                  <Banknote className="size-3.5" strokeWidth={2} />
                  {feeLabel(c.tuitionPolicy.feeModel, c.tuitionPolicy.feeAmount, c.tuitionPolicy.packageSessionCount)}
                </Badge>
              )}
            </div>
            <h1 className="mt-3 text-[1.75rem] leading-tight font-extrabold tracking-tight text-ink md:text-[2.5rem]">
              {c.className}
              {(c.subjectName || c.gradeLevel) && (
                <span className="font-semibold text-ink-muted"> ({[c.subjectName, c.gradeLevel].filter(Boolean).join(' · ')})</span>
              )}
            </h1>
          </div>
          {['ACTIVE', 'PAUSED'].includes(c.classStatus) && (
            <div className="flex flex-wrap gap-2 lg:shrink-0">
              <Button onClick={() => (target ? setMarking(target) : onTab('sessions'))}>
                <CalendarCheck className="size-4" strokeWidth={2} /> Điểm danh buổi học
              </Button>
              <Button variant="secondary" onClick={() => onTab('students')}>
                <UserPlus className="size-4" strokeWidth={2} /> Thêm học viên
              </Button>
            </div>
          )}
        </div>
      </Reveal>
      <AttendanceModal session={marking} onClose={() => setMarking(null)} />
    </>
  )
}

export default function ClassDetailPage() {
  const { classId } = useParams()
  const classroom = useClass(classId)
  const [tab, setTab] = useState('overview')
  // Number of unsaved scores reported by the gradebook (0 when it is not open)
  const [gradesDirty, setGradesDirty] = useState(0)

  /** Switches tab, asking first when the gradebook still holds unsaved scores. */
  const changeTab = (next) => {
    if (tab === 'grades' && next !== 'grades' && gradesDirty > 0) {
      if (!window.confirm(`Còn ${gradesDirty} điểm chưa lưu. Rời khỏi bảng điểm?`)) return
    }
    setTab(next)
  }

  return (
    <QueryState query={classroom}>
      {(c) => (
        <>
          <nav aria-label="Đường dẫn" className="mb-4 flex items-center gap-2 text-sm text-ink-muted">
            <Link to="/app/classes" className="inline-flex min-h-11 items-center gap-1.5 hover:text-primary md:min-h-0">
              <School className="size-4" strokeWidth={1.75} /> Lớp học
            </Link>
            <ChevronRight className="size-4" strokeWidth={1.75} />
            <span className="font-semibold text-ink">Chi tiết lớp học</span>
          </nav>
          <ClassHero c={c} onTab={changeTab} />
          <Tabs
            tabs={TABS.map((t) => (t.value === 'students' ? { ...t, label: `Học viên (${c.studentCount})` } : t))}
            value={tab}
            onChange={changeTab}
            className="mb-6"
          />
          {tab === 'overview' && <Overview c={c} />}
          {tab === 'sessions' && <Sessions c={c} />}
          {tab === 'students' && <Students c={c} />}
          {tab === 'tuition' && <Tuition c={c} />}
          {tab === 'grades' && <Gradebook classId={c.id} onDirtyChange={setGradesDirty} />}
        </>
      )}
    </QueryState>
  )
}
