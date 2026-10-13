import { useDeferredValue, useState } from 'react'
import { toast } from 'sonner'
import { Check, Download, KeyRound, Link2, Merge, Pencil, Plus, Search, TriangleAlert, UserCheck, Users, Wallet, X } from 'lucide-react'
import PageHeader from '../../../components/ui/PageHeader.jsx'
import StatCard from '../../../components/ui/StatCard.jsx'
import Tabs from '../../../components/ui/Tabs.jsx'
import Button from '../../../components/ui/Button.jsx'
import Badge, { StatusBadge } from '../../../components/ui/Badge.jsx'
import Avatar from '../../../components/ui/Avatar.jsx'
import Modal from '../../../components/ui/Modal.jsx'
import { Card } from '../../../components/ui/Card.jsx'
import { Field, Input, Select } from '../../../components/ui/Field.jsx'
import DataTable from '../../../components/ui/DataTable.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import StudentFormModal from '../../../features/teacher/components/StudentFormModal.jsx'
import {
  useClaimInvite,
  useJoinRequests,
  useMergeStudents,
  useResetStudentPassword,
  useReviewJoinRequest,
  useClasses,
  useStudentSummary,
  useStudents,
} from '../../../features/teacher/api.js'
import { errorMessage } from '../../../lib/api.js'
import { LOGIN_METHOD } from '../../../lib/labels.js'
import { compactParams, dateTime, money, points } from '../../../lib/format.js'
import { downloadFile } from '../../../lib/download.js'

const RELATION = {
  ACTIVE: { label: 'Đang học', tone: 'success' },
  PAUSED: { label: 'Tạm nghỉ', tone: 'warning' },
  ENDED: { label: 'Đã nghỉ', tone: 'neutral' },
}

function SecretModal({ secret, onClose }) {
  return (
    <Modal
      open={!!secret}
      onClose={onClose}
      size="sm"
      title={secret?.title}
      footer={
        <Button variant="solid" onClick={onClose}>
          Đã ghi lại
        </Button>
      }
    >
      {secret && (
        <div className="flex flex-col items-center gap-3 text-center">
          <p className="rounded-lg bg-app px-6 py-4 font-mono text-3xl font-semibold tracking-[0.2em] text-ink">{secret.value}</p>
          <p className="text-sm text-ink-muted">{secret.description}</p>
          <Button
            variant="secondary"
            size="sm"
            onClick={() => navigator.clipboard?.writeText(secret.value).then(() => toast.success('Đã sao chép'))}
          >
            Sao chép
          </Button>
        </div>
      )}
    </Modal>
  )
}

/** Merge a teacher-created, account-less profile into another profile (usually the student's own account). */
function MergeModal({ source, onClose }) {
  // Loaded only while the dialog is open
  const students = useStudents().data ?? []
  const merge = useMergeStudents()
  const [targetId, setTargetId] = useState('')
  const candidates = students.filter((s) => s.id !== source?.id)
  return (
    <Modal
      open
      onClose={onClose}
      size="md"
      title={`Gộp hồ sơ ${source?.displayName ?? ''}`}
      subtitle="Lớp, điểm danh, học phí, điểm và bài làm được chuyển sang hồ sơ bạn chọn; hồ sơ tự tạo sẽ bị xoá."
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button
            variant="solid"
            disabled={!targetId || merge.isPending}
            onClick={() =>
              merge.mutate(
                { sourceId: source.id, targetId: Number(targetId) },
                { onSuccess: () => (toast.success('Đã gộp hồ sơ'), onClose()), onError: (e) => toast.error(errorMessage(e)) },
              )
            }
          >
            Gộp hồ sơ
          </Button>
        </>
      }
    >
      <Field label="Gộp vào học viên" hint="Thường là tài khoản học viên tự đăng ký cho cùng một người.">
        {(id) => (
          <Select id={id} value={targetId} onChange={(e) => setTargetId(e.target.value)}>
            <option value="">— Chọn học viên —</option>
            {candidates.map((c) => (
              <option key={c.id} value={c.id}>
                {c.displayName} {c.hasAccount ? '(có tài khoản)' : '(không tài khoản)'}
              </option>
            ))}
          </Select>
        )}
      </Field>
      <p className="mt-3 rounded-md bg-warning/10 p-3 text-xs text-accent-strong">
        Không gộp được khi cả hai hồ sơ đang cùng học một lớp: hãy cho một hồ sơ nghỉ lớp đó trước.
      </p>
    </Modal>
  )
}

const ACADEMIC_FILTERS = [
  { value: '', label: 'Tình trạng học tập: Tất cả' },
  { value: 'GOOD', label: 'Điểm TB ≥ 8' },
  { value: 'NEEDS_SUPPORT', label: 'Cần hỗ trợ (TB < 6,5 hoặc vắng > 2 buổi)' },
  { value: 'ABSENT', label: 'Vắng > 2 buổi / 30 ngày' },
]
const TUITION_FILTERS = [
  { value: '', label: 'Học phí: Tất cả' },
  { value: 'UNPAID', label: 'Còn nợ học phí' },
  { value: 'OVERDUE', label: 'Có phiếu quá hạn' },
  { value: 'PAID', label: 'Đã đóng đủ' },
]

function AverageCell({ metrics }) {
  const avg = metrics?.averageScore
  if (avg == null) return <span className="text-ink-muted">—</span>
  const weak = Number(avg) < 6.5
  return (
    <div className="flex items-center gap-2">
      <span className={`text-base font-extrabold tabular-nums ${weak ? 'text-danger' : 'text-ink'}`}>{points(avg)}</span>
      {weak && <Badge tone="danger">Cần hỗ trợ</Badge>}
    </div>
  )
}

function AttendanceCell({ metrics }) {
  const rate = metrics?.attendanceRate
  if (rate == null) return <span className="text-ink-muted">Chưa điểm danh</span>
  const absences = metrics.absencesLast30Days
  const low = absences > 2
  return (
    <div className="min-w-32">
      <div className="flex items-center justify-between gap-3 text-xs">
        <span className="font-bold tabular-nums">{Math.round(rate)}%</span>
        <span className={low ? 'font-bold text-danger' : 'text-ink-muted'}>{absences ? `Vắng ${absences} buổi` : '0 vắng'}</span>
      </div>
      <div className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-primary-soft" aria-hidden="true">
        <div className={`h-full rounded-full ${low ? 'bg-danger' : 'bg-primary'}`} style={{ width: `${Math.min(100, rate)}%` }} />
      </div>
    </div>
  )
}

function TuitionCell({ metrics }) {
  if (!metrics || metrics.unpaidAmount === 0) return <Badge tone="success">Đã đóng đủ</Badge>
  return (
    <div className="flex flex-col items-end gap-1 md:items-start">
      <span className="font-bold tabular-nums">{money(metrics.unpaidAmount)}</span>
      <Badge tone={metrics.overdueAmount > 0 ? 'danger' : 'warning'}>{metrics.overdueAmount > 0 ? 'Có phiếu quá hạn' : 'Chưa đóng'}</Badge>
    </div>
  )
}

function StudentFilters({ filters, onChange }) {
  const classes = useClasses()
  const set = (key) => (e) => onChange({ ...filters, [key]: e.target.value })
  const active = Object.values(compactParams({ ...filters, q: '' })).length > 0
  return (
    <div className="grid grid-cols-1 gap-3 px-5 pt-5 pb-3 sm:grid-cols-2 md:px-6 xl:grid-cols-4">
      <Input
        icon={Search}
        type="search"
        value={filters.q}
        onChange={set('q')}
        placeholder="Tên, mã học viên, SĐT phụ huynh…"
        aria-label="Tìm học viên"
        className="rounded-full"
      />
      <Select aria-label="Lọc theo lớp" value={filters.classId} onChange={set('classId')} className="rounded-full">
        <option value="">Tất cả các lớp</option>
        {classes.data?.map((c) => (
          <option key={c.id} value={c.id}>
            {c.className}
          </option>
        ))}
      </Select>
      <Select aria-label="Lọc theo tình trạng học tập" value={filters.academic} onChange={set('academic')} className="rounded-full">
        {ACADEMIC_FILTERS.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </Select>
      <Select aria-label="Lọc theo học phí" value={filters.tuition} onChange={set('tuition')} className="rounded-full">
        {TUITION_FILTERS.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </Select>
      {active && (
        <div className="sm:col-span-2 xl:col-span-4">
          <Button variant="ghost" size="xs" onClick={() => onChange({ ...filters, classId: '', academic: '', tuition: '' })}>
            <X className="size-3.5" strokeWidth={1.5} /> Xoá bộ lọc
          </Button>
        </div>
      )}
    </div>
  )
}

function StudentList({ filters, onFiltersChange, onCreate }) {
  const query = useDeferredValue(filters.q.trim())
  const students = useStudents(compactParams({ ...filters, q: query }))
  const resetPassword = useResetStudentPassword()
  const claimInvite = useClaimInvite()
  const [editing, setEditing] = useState(null)
  const [secret, setSecret] = useState(null)
  const [merging, setMerging] = useState(null)

  const reset = (s) => {
    if (!window.confirm(`Tạo mật khẩu tạm cho ${s.displayName}? Học viên sẽ phải đặt mật khẩu mới khi đăng nhập.`)) return
    resetPassword.mutate(s.id, {
      onSuccess: (r) =>
        setSecret({
          title: `Mật khẩu tạm của ${s.displayName}`,
          value: r.temporaryPassword,
          description: `Dùng một lần, hết hạn lúc ${dateTime(r.expiresAt)}. Bạn không xem được mật khẩu học viên tự đặt sau đó.`,
        }),
      onError: (e) => toast.error(errorMessage(e)),
    })
  }
  const invite = (s) =>
    claimInvite.mutate(s.id, {
      onSuccess: (r) =>
        setSecret({
          title: `Mã nhận hồ sơ của ${s.displayName}`,
          value: r.code,
          description: `Học viên tạo tài khoản rồi nhập mã này ở mục "Vào lớp mới" để nhận hồ sơ và lịch sử học. Hết hạn ${dateTime(r.expiresAt)}.`,
        }),
      onError: (e) => toast.error(errorMessage(e)),
    })

  return (
    <Card>
      <StudentFilters filters={filters} onChange={onFiltersChange} />
      <QueryState query={students}>
        {(rows) => {
          const filtered = Object.values(compactParams(filters)).length > 0
          return (
            <DataTable
              rows={rows}
              mobileTitle={(s) => (
                <div className="flex items-center gap-2">
                  <span>{s.displayName}</span>
                  {s.studentCode && <span className="text-xs font-semibold text-ink-muted">{s.studentCode}</span>}
                </div>
              )}
              empty={
                <EmptyState
                  icon={Users}
                  title={filtered ? 'Không tìm thấy học viên' : 'Chưa có học viên'}
                  description={
                    filtered
                      ? 'Thử đổi từ khoá hoặc xoá bộ lọc.'
                      : 'Thêm học viên không cần tài khoản, hoặc gửi mã lớp để học viên tự xin vào lớp.'
                  }
                  action={
                    !filtered && (
                      <Button onClick={onCreate}>
                        <Plus className="size-4" strokeWidth={2} /> Thêm học viên mới
                      </Button>
                    )
                  }
                />
              }
              columns={[
                {
                  key: 'name',
                  header: 'Học viên',
                  hideOnMobile: true,
                  render: (s) => (
                    <div className="flex min-w-48 items-center gap-3">
                      <Avatar name={s.displayName} size="sm" />
                      <div className="min-w-0">
                        <p className="flex flex-wrap items-center gap-x-2 font-bold whitespace-nowrap">
                          {s.displayName}
                          {s.relationshipStatus !== 'ACTIVE' && <StatusBadge status={RELATION[s.relationshipStatus]} />}
                        </p>
                        <p className="text-xs whitespace-nowrap text-ink-muted">
                          {[s.studentCode, LOGIN_METHOD[s.loginMethod]?.label].filter(Boolean).join(' · ')}
                        </p>
                        {(s.guardianName || s.guardianPhone) && (
                          <p className="text-xs whitespace-nowrap text-ink-muted">
                            PH: {[s.guardianName, s.guardianPhone].filter(Boolean).join(' · ')}
                          </p>
                        )}
                      </div>
                    </div>
                  ),
                },
                {
                  key: 'guardian',
                  header: 'Phụ huynh',
                  mobileOnly: true,
                  render: (s) => [s.guardianName, s.guardianPhone].filter(Boolean).join(' · ') || '—',
                },
                { key: 'login', header: 'Đăng nhập', mobileOnly: true, render: (s) => <StatusBadge status={LOGIN_METHOD[s.loginMethod]} /> },
                {
                  key: 'classes',
                  header: 'Lớp đang học',
                  render: (s) => {
                    const active = s.classes.filter((c) => c.enrollmentStatus !== 'WITHDRAWN')
                    return active.length ? (
                      <div className="flex flex-wrap gap-1.5 md:justify-start">
                        {active.map((c) => (
                          <Badge key={c.className} tone="primary">
                            {c.className}
                          </Badge>
                        ))}
                      </div>
                    ) : (
                      '—'
                    )
                  },
                },
                { key: 'average', header: 'Điểm TB', render: (s) => <AverageCell metrics={s.metrics} /> },
                { key: 'attendance', header: 'Chuyên cần', render: (s) => <AttendanceCell metrics={s.metrics} /> },
                { key: 'tuition', header: 'Học phí còn nợ', render: (s) => <TuitionCell metrics={s.metrics} /> },
                {
                  key: 'status',
                  header: 'Trạng thái',
                  mobileOnly: true,
                  render: (s) => <StatusBadge status={RELATION[s.relationshipStatus]} />,
                },
                {
                  key: 'actions',
                  header: '',
                  className: 'text-right',
                  render: (s) => (
                    <div className="flex justify-end gap-0.5">
                      <Button variant="ghost" size="icon" aria-label={`Sửa ${s.displayName}`} title="Sửa" onClick={() => setEditing(s)}>
                        <Pencil className="size-4" strokeWidth={1.75} />
                      </Button>
                      {s.loginMethod === 'USERNAME' && (
                        <Button variant="ghost" size="icon" aria-label="Đặt lại mật khẩu" title="Đặt lại mật khẩu" onClick={() => reset(s)}>
                          <KeyRound className="size-4" strokeWidth={1.75} />
                        </Button>
                      )}
                      {s.createdByMe && !s.hasAccount && (
                        <>
                          <Button variant="ghost" size="icon" aria-label="Mã nhận hồ sơ" title="Mã nhận hồ sơ" onClick={() => invite(s)}>
                            <Link2 className="size-4" strokeWidth={1.75} />
                          </Button>
                          <Button variant="ghost" size="icon" aria-label="Gộp hồ sơ" title="Gộp hồ sơ" onClick={() => setMerging(s)}>
                            <Merge className="size-4" strokeWidth={1.75} />
                          </Button>
                        </>
                      )}
                    </div>
                  ),
                },
              ]}
            />
          )
        }}
      </QueryState>
      <StudentFormModal open={!!editing} onClose={() => setEditing(null)} student={editing ?? undefined} />
      <SecretModal secret={secret} onClose={() => setSecret(null)} />
      {merging && <MergeModal key={merging.id} source={merging} onClose={() => setMerging(null)} />}
    </Card>
  )
}

function JoinRequests() {
  const requests = useJoinRequests()
  const review = useReviewJoinRequest()
  const act = (r, approve) =>
    review.mutate(
      { id: r.id, approve, reason: approve ? null : 'Giáo viên chưa nhận thêm học viên' },
      {
        onSuccess: () => toast.success(approve ? `Đã thêm ${r.displayName} vào ${r.className}` : 'Đã từ chối yêu cầu'),
        onError: (e) => toast.error(errorMessage(e)),
      },
    )
  return (
    <Card>
      <QueryState query={requests}>
        {(rows) => (
          <DataTable
            rows={rows}
            mobileTitle={(r) => r.displayName}
            empty={<EmptyState title="Không có yêu cầu nào" description="Học viên nhập mã lớp sẽ xuất hiện ở đây để bạn duyệt." />}
            columns={[
              {
                key: 'displayName',
                header: 'Học viên',
                hideOnMobile: true,
                render: (r) => <span className="font-medium">{r.displayName}</span>,
              },
              { key: 'className', header: 'Xin vào lớp' },
              { key: 'requestedAt', header: 'Gửi lúc', render: (r) => dateTime(r.requestedAt) },
              {
                key: 'actions',
                header: '',
                className: 'text-right',
                render: (r) => (
                  <div className="flex justify-end gap-2">
                    <Button variant="danger-ghost" size="xs" onClick={() => act(r, false)}>
                      <X className="size-3.5" strokeWidth={1.5} /> Từ chối
                    </Button>
                    <Button variant="solid" size="xs" onClick={() => act(r, true)}>
                      <Check className="size-3.5" strokeWidth={1.5} /> Duyệt
                    </Button>
                  </div>
                ),
              },
            ]}
          />
        )}
      </QueryState>
    </Card>
  )
}

function StudentStats() {
  const summary = useStudentSummary()
  const d = summary.data
  const value = (v) => (d ? v : '…')
  return (
    <div className="mb-6 grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
      <StatCard edge label="Học viên đang học" value={value(d?.activeStudents)} icon={Users} hint={d ? `+${d.newThisMonth} trong tháng này` : undefined} />
      <StatCard edge tone="success" label="Điểm TB ≥ 8" value={value(d?.goodStudents)} icon={UserCheck} hint="Trên các đầu điểm bạn đã nhập" />
      <StatCard edge tone="danger" label="Cần hỗ trợ" value={value(d?.needsSupport)} icon={TriangleAlert} hint="Vắng > 2 buổi / 30 ngày hoặc TB < 6,5" />
      <StatCard
        edge
        tone="accent"
        label="Học phí chưa đóng"
        value={value(d?.unpaidStudents)}
        icon={Wallet}
        hint={d ? `${d.overdueStudents} quá hạn · tổng nợ ${money(d.totalUnpaid)}` : undefined}
      />
    </div>
  )
}

const NO_FILTERS = { q: '', classId: '', academic: '', tuition: '' }

export default function StudentsPage() {
  const [tab, setTab] = useState('students')
  const [filters, setFilters] = useState(NO_FILTERS)
  const [creating, setCreating] = useState(false)
  const requests = useJoinRequests()
  const exportExcel = () =>
    downloadFile('/teacher/students/export', { params: compactParams(filters), fallbackName: 'hoc-vien.xlsx' }).catch((e) =>
      toast.error(e.message),
    )
  return (
    <>
      <PageHeader
        title="Quản lý học viên & hồ sơ"
        description="Học viên có tài khoản tự đặt tên hiển thị. Học viên không tài khoản do bạn quản lý và không nhận thông báo."
        actions={
          <>
            <Button variant="secondary" onClick={exportExcel}>
              <Download className="size-4" strokeWidth={2} /> Xuất Excel
            </Button>
            <Button onClick={() => setCreating(true)}>
              <Plus className="size-4" strokeWidth={2} /> Thêm học viên mới
            </Button>
          </>
        }
      />
      <StudentStats />
      <Tabs
        className="mb-5"
        value={tab}
        onChange={setTab}
        tabs={[
          { value: 'students', label: 'Danh sách học viên' },
          { value: 'requests', label: 'Yêu cầu vào lớp', count: requests.data?.length || undefined },
        ]}
      />
      <Reveal variant="app">
        {tab === 'students' ? (
          <StudentList filters={filters} onFiltersChange={setFilters} onCreate={() => setCreating(true)} />
        ) : (
          <JoinRequests />
        )}
      </Reveal>
      {tab === 'requests' && requests.data?.length > 0 && (
        <p className="mt-3 text-xs text-ink-muted">
          <Badge tone="info">Lưu ý</Badge> Duyệt yêu cầu sẽ tính vào giới hạn số học viên của gói.
        </p>
      )}
      <StudentFormModal open={creating} onClose={() => setCreating(false)} />
    </>
  )
}
