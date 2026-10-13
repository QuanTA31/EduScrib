import { useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { ArrowRight, CalendarClock, Clock, Copy, MapPin, Plus, School, Search, UserRoundCheck, Users, Gauge } from 'lucide-react'
import { toast } from 'sonner'
import PageHeader from '../../../components/ui/PageHeader.jsx'
import Button from '../../../components/ui/Button.jsx'
import StatCard from '../../../components/ui/StatCard.jsx'
import Tabs from '../../../components/ui/Tabs.jsx'
import { Input } from '../../../components/ui/Field.jsx'
import { EmptyState, QueryState, Skeleton } from '../../../components/ui/Feedback.jsx'
import { RevealGroup, RevealItem } from '../../../components/ui/Reveal.jsx'
import ClassFormModal from '../../../features/teacher/components/ClassFormModal.jsx'
import { useClasses } from '../../../features/teacher/api.js'
import { CLASS_STATUS } from '../../../lib/labels.js'
import { dateTime, feeLabel, slotsLabel } from '../../../lib/format.js'

const OPEN = ['ACTIVE', 'PAUSED']
const CLOSED = ['ENDED', 'CANCELLED']

// Top stripe + status chip colours per class status
const STATUS_STYLE = {
  ACTIVE: { stripe: 'bg-primary', chip: 'bg-[#ecfdf5] text-success', dot: 'bg-success' },
  PAUSED: { stripe: 'bg-accent', chip: 'bg-accent-soft text-accent-strong', dot: 'bg-accent' },
  ENDED: { stripe: 'bg-[#cbd5e1]', chip: 'bg-[#f1f5f9] text-ink-muted', dot: 'bg-ink-muted' },
  CANCELLED: { stripe: 'bg-danger/60', chip: 'bg-[#fef2f2] text-danger', dot: 'bg-danger' },
}

function ClassCard({ c }) {
  const fill = c.capacity ? Math.round((c.studentCount / c.capacity) * 100) : null
  const style = STATUS_STYLE[c.classStatus] ?? STATUS_STYLE.ACTIVE
  const copyCode = () =>
    navigator.clipboard?.writeText(c.joinCode).then(
      () => toast.success(`Đã sao chép mã lớp ${c.joinCode}`),
      () => toast.error('Không sao chép được'),
    )

  return (
    <article className="surface flex h-full flex-col overflow-hidden rounded-3xl">
      <div className={`h-1.5 ${style.stripe}`} aria-hidden="true" />
      <div className="flex flex-1 flex-col p-5 md:p-6">
        <div className="flex flex-wrap items-center gap-2">
          <span className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-bold ${style.chip}`}>
            <span className={`size-1.5 rounded-full ${style.dot}`} aria-hidden="true" /> {CLASS_STATUS[c.classStatus]?.label}
          </span>
          {c.joinCode && (
            <button
              type="button"
              onClick={copyCode}
              className="inline-flex min-h-11 items-center gap-1 rounded-full md:min-h-7 bg-[#f1f5f9] px-2.5 text-xs font-bold tracking-wide text-ink hover:bg-primary-soft"
              aria-label={`Sao chép mã lớp ${c.joinCode}`}
            >
              {c.joinCode} <Copy className="size-3" strokeWidth={2} />
            </button>
          )}
        </div>
        <Link to={`/app/classes/${c.id}`} className="mt-2 flex min-h-11 items-center text-xl leading-snug font-bold tracking-tight text-ink hover:text-primary md:mt-3 md:min-h-0">
          {c.className}
        </Link>
        <p className="mt-0.5 text-sm text-ink-muted">{[c.subjectName, c.gradeLevel].filter(Boolean).join(' · ') || 'Chưa gán môn'}</p>

        <div className="mt-4 flex flex-col gap-1.5 rounded-2xl bg-[#f1f5f9] p-3.5 text-sm text-ink">
          <p className="flex items-start gap-2">
            <Clock className="mt-0.5 size-4 shrink-0 text-primary" strokeWidth={1.75} aria-hidden="true" />
            {slotsLabel(c.weeklySlots) || 'Chưa có lịch tuần'}
          </p>
          <p className="flex items-start gap-2 text-ink-muted">
            <CalendarClock className="mt-0.5 size-4 shrink-0" strokeWidth={1.75} aria-hidden="true" />
            {c.nextSessionAt ? `Buổi tiếp theo ${dateTime(c.nextSessionAt)}` : 'Chưa có buổi sắp tới'}
          </p>
          {c.location && (
            <p className="flex items-start gap-2 text-ink-muted">
              <MapPin className="mt-0.5 size-4 shrink-0" strokeWidth={1.75} aria-hidden="true" />
              {c.location}
            </p>
          )}
        </div>

        <div className="mt-4 grid grid-cols-2 gap-2.5 text-xs">
          <div className="rounded-2xl border border-line p-3">
            <p className="font-semibold text-ink-muted">Tiến độ buổi học</p>
            <p className="mt-0.5 text-base font-extrabold tabular-nums text-ink">
              {c.completedSessionCount}/{c.scheduledSessionCount}
            </p>
            <p className="text-ink-muted">đã dạy / đã xếp lịch</p>
          </div>
          <div className="rounded-2xl border border-line p-3">
            <p className="font-semibold text-ink-muted">Học phí tháng này</p>
            <p
              className={`mt-0.5 text-base font-extrabold tabular-nums ${
                c.billedStudentsThisMonth && c.paidStudentsThisMonth < c.billedStudentsThisMonth ? 'text-accent-strong' : 'text-ink'
              }`}
            >
              {c.billedStudentsThisMonth ? `${c.paidStudentsThisMonth}/${c.billedStudentsThisMonth}` : '—'}
            </p>
            <p className="text-ink-muted">{c.billedStudentsThisMonth ? 'học viên đã nộp đủ' : 'chưa lập phiếu'}</p>
          </div>
        </div>

        <div className="mt-4">
          <div className="flex items-center justify-between text-xs font-semibold">
            <span className="text-ink">
              Sĩ số: {c.studentCount}
              {c.capacity ? `/${c.capacity}` : ''} học viên
            </span>
            {fill != null && <span className="text-primary">{fill}% sức chứa</span>}
          </div>
          <div className="mt-2 h-1.5 overflow-hidden rounded-full bg-primary-soft" aria-hidden="true">
            <div className="h-full rounded-full bg-primary" style={{ width: `${Math.min(100, fill ?? (c.studentCount ? 100 : 0))}%` }} />
          </div>
        </div>

        <div className="mt-4 flex items-end justify-between gap-3">
          <div>
            <p className="text-xs text-ink-muted">Học phí</p>
            <p className="font-bold text-ink">{feeLabel(c.feeModel, c.feeAmount)}</p>
          </div>
        </div>

        <div className="mt-auto pt-5">
          <Button to={`/app/classes/${c.id}`} variant={c.classStatus === 'ACTIVE' ? 'primary' : 'soft'} className="w-full">
            Chi tiết lớp <ArrowRight className="size-4" strokeWidth={2} />
          </Button>
        </div>
      </div>
    </article>
  )
}

export default function ClassesPage() {
  const classes = useClasses()
  const [filter, setFilter] = useState('open')
  const [search, setSearch] = useState('')
  const [creating, setCreating] = useState(false)
  const navigate = useNavigate()
  const list = useMemo(() => classes.data ?? [], [classes.data])

  const counts = {
    open: list.filter((c) => OPEN.includes(c.classStatus)).length,
    closed: list.filter((c) => CLOSED.includes(c.classStatus)).length,
    all: list.length,
  }
  const openList = list.filter((c) => OPEN.includes(c.classStatus))
  const students = openList.reduce((sum, c) => sum + c.studentCount, 0)
  const nearlyFull = openList.filter((c) => c.capacity && c.studentCount / c.capacity >= 0.9).length

  const keyword = search.trim().toLowerCase()
  const visible = list.filter(
    (c) =>
      (filter === 'all' || (filter === 'open' ? OPEN : CLOSED).includes(c.classStatus)) &&
      (!keyword || c.className.toLowerCase().includes(keyword) || c.joinCode?.toLowerCase().includes(keyword)),
  )

  return (
    <>
      <PageHeader
        title="Quản lý lớp học"
        description="Tạo lớp là tạo luôn lịch học hằng tuần. Lớp chạy đến khi bạn kết thúc hoặc huỷ."
        actions={
          <Button onClick={() => setCreating(true)}>
            <Plus className="size-4" strokeWidth={2} /> Tạo lớp học mới
          </Button>
        }
      />

      <div className="mb-6 grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard edge label="Lớp đang giảng dạy" value={`${counts.open} lớp`} icon={School} hint={`${counts.closed} lớp đã kết thúc / huỷ`} />
        <StatCard edge tone="info" label="Học viên theo học" value={`${students} bạn`} icon={Users} hint="Tổng sĩ số các lớp đang mở" />
        <StatCard
          edge
          tone="success"
          label="Sĩ số trung bình"
          value={`${counts.open ? Math.round(students / counts.open) : 0} / lớp`}
          icon={UserRoundCheck}
          hint="Trên các lớp đang mở"
        />
        <StatCard edge tone="accent" label="Lớp gần đầy" value={`${nearlyFull} lớp`} icon={Gauge} hint="Đạt từ 90% sức chứa trở lên" />
      </div>

      <div className="mb-6 flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        <Tabs
          tabs={[
            { value: 'open', label: 'Đang mở', count: counts.open },
            { value: 'closed', label: 'Đã kết thúc / huỷ', count: counts.closed },
            { value: 'all', label: 'Tất cả', count: counts.all },
          ]}
          value={filter}
          onChange={setFilter}
        />
        <div className="w-full lg:w-80">
          <Input
            icon={Search}
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Tìm theo tên hoặc mã lớp…"
            aria-label="Tìm lớp"
            className="rounded-full"
          />
        </div>
      </div>

      <QueryState
        query={classes}
        skeleton={
          <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3">
            {Array.from({ length: 3 }, (_, i) => (
              <Skeleton key={i} className="h-96 rounded-3xl" />
            ))}
          </div>
        }
      >
        {() =>
          visible.length === 0 ? (
            <div className="surface rounded-3xl">
              <EmptyState
                icon={School}
                title={keyword ? 'Không tìm thấy lớp phù hợp' : 'Chưa có lớp nào'}
                description={keyword ? 'Thử tìm bằng tên khác hoặc mã lớp.' : 'Tạo lớp đầu tiên, nhập lịch học trong tuần và cách tính học phí.'}
                action={
                  !keyword && (
                    <Button size="sm" onClick={() => setCreating(true)}>
                      Tạo lớp học
                    </Button>
                  )
                }
              />
            </div>
          ) : (
            <RevealGroup className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-3">
              {visible.map((c) => (
                <RevealItem key={c.id} variant="app">
                  <ClassCard c={c} />
                </RevealItem>
              ))}
            </RevealGroup>
          )
        }
      </QueryState>
      <ClassFormModal open={creating} onClose={() => setCreating(false)} onSaved={(c) => navigate(`/app/classes/${c.id}`)} />
    </>
  )
}
