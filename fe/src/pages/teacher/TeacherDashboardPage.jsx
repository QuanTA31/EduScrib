import { Link, useNavigate } from 'react-router'
import { Bar, BarChart, CartesianGrid, Cell, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import {
  AlertTriangle,
  ArrowRight,
  Banknote,
  CalendarCheck2,
  CalendarDays,
  CircleCheck,
  LogIn,
  MessageSquareText,
  Plus,
  ReceiptText,
  School,
  UserCheck,
  UserPlus,
  Users,
} from 'lucide-react'
import PageHeader from '../../components/ui/PageHeader.jsx'
import StatCard from '../../components/ui/StatCard.jsx'
import RadialProgress from '../../components/ui/RadialProgress.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import { StatusBadge } from '../../components/ui/Badge.jsx'
import Button from '../../components/ui/Button.jsx'
import { EmptyState, QueryState, Skeleton } from '../../components/ui/Feedback.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import { useDashboard } from '../../features/teacher/api.js'
import { AttendanceAlertsList } from '../../features/teacher/components/AttendanceAlertsCard.jsx'
import { compactMoney, date, day, DAY_LABELS, money, time } from '../../lib/format.js'
import { SESSION_STATUS, SESSION_TYPE } from '../../lib/labels.js'
import { useAuthStore } from '../../stores/authStore.js'

function greeting() {
  const hour = day(new Date()).hour()
  if (hour < 11) return 'Chào buổi sáng'
  if (hour < 14) return 'Chào buổi trưa'
  if (hour < 18) return 'Chào buổi chiều'
  return 'Chào buổi tối'
}

function todayLabel() {
  const now = day(new Date())
  return `${DAY_LABELS[now.day() === 0 ? 7 : now.day()]}, ${now.format('DD/MM/YYYY')}`
}

function RevenueChart({ data }) {
  const rows = data.map((d) => ({ ...d, label: `T${Number(d.month.slice(5))}` }))
  return (
    <div className="h-64 w-full" role="img" aria-label="Biểu đồ học phí đã thu 6 tháng gần nhất">
      <ResponsiveContainer width="100%" height="100%">
        <BarChart data={rows} margin={{ top: 10, right: 4, left: -8, bottom: 0 }} barCategoryGap="28%">
          <CartesianGrid stroke="var(--color-line)" vertical={false} />
          <XAxis dataKey="label" tick={{ fontSize: 12, fill: 'var(--color-ink-muted)', fontWeight: 600 }} axisLine={false} tickLine={false} />
          <YAxis tickFormatter={compactMoney} tick={{ fontSize: 12, fill: 'var(--color-ink-muted)' }} axisLine={false} tickLine={false} width={56} />
          <Tooltip
            cursor={{ fill: 'var(--color-primary-soft)', opacity: 0.5 }}
            formatter={(value, name) => [money(value), name === 'received' ? 'Đã thu' : 'Đã lập phiếu']}
          />
          <Bar dataKey="received" radius={[10, 10, 4, 4]}>
            {rows.map((row, index) => (
              <Cell key={row.month} fill={index === rows.length - 1 ? 'var(--color-primary)' : '#ddd6fe'} />
            ))}
          </Bar>
        </BarChart>
      </ResponsiveContainer>
    </div>
  )
}

function TodaySchedule({ sessions }) {
  if (sessions.length === 0) {
    return <EmptyState icon={CalendarDays} title="Hôm nay không có buổi dạy" description="Hãy nghỉ ngơi hoặc chuẩn bị bài cho buổi tới." />
  }
  return (
    <ul className="flex flex-col gap-3">
      {sessions.map((s, index) => {
        const live = index === 0 && s.sessionStatus === 'SCHEDULED'
        return (
          <li
            key={s.id}
            className={`flex flex-col gap-4 rounded-2xl border-l-4 p-4 sm:flex-row sm:items-center ${
              live ? 'border-l-primary bg-[#f1f5f9]' : 'border-l-[#c7c4d8] bg-paper'
            }`}
          >
            <div className="flex items-center gap-4 sm:contents">
              <div className="w-16 shrink-0 text-center">
                <p className={`font-bold ${live ? 'text-primary' : 'text-ink'}`}>{time(s.startsAt)}</p>
                <p className="text-xs text-ink-muted">{time(s.endsAt)}</p>
              </div>
              <div className="min-w-0 flex-1">
                <p className="truncate text-base font-bold text-ink">{s.className}</p>
                <p className="mt-0.5 truncate text-sm text-ink-muted">
                  {[SESSION_TYPE[s.sessionType], s.lessonTopic, s.location].filter(Boolean).join(' · ')}
                </p>
                <div className="mt-1.5">
                  <StatusBadge status={SESSION_STATUS[s.sessionStatus]} />
                </div>
              </div>
            </div>
            {s.sessionStatus !== 'CANCELLED' && (
              <div className="flex gap-2 sm:shrink-0">
                <Button to="/app/schedule" size="sm" variant={live ? 'primary' : 'soft'} className="flex-1 sm:flex-none">
                  <CircleCheck className="size-4" strokeWidth={2} /> Điểm danh
                </Button>
                {s.meetingUrl && (
                  <Button href={s.meetingUrl} target="_blank" rel="noreferrer" size="sm" variant="secondary" className="flex-1 sm:flex-none">
                    <LogIn className="size-4" strokeWidth={2} /> Vào lớp
                  </Button>
                )}
              </div>
            )}
          </li>
        )
      })}
    </ul>
  )
}

function UrgentCard({ d, className }) {
  const navigate = useNavigate()
  const count =
    d.overdueInvoices.length + (d.pendingJoinRequests > 0 ? 1 : 0) + (d.newLeads > 0 ? 1 : 0) + (d.pendingAbsenceRequests > 0 ? 1 : 0)
  return (
    <Card className={className}>
      <CardHeader
        title="Cần xử lý gấp"
        icon={AlertTriangle}
        actions={count > 0 && <span className="rounded-full bg-[#fef2f2] px-2.5 py-0.5 text-xs font-bold text-danger">{count} việc</span>}
      />
      <CardBody className="flex flex-col gap-2.5">
        {count === 0 && <p className="py-6 text-center text-sm text-ink-muted">Không có việc nào cần xử lý. Tuyệt vời!</p>}
        {d.pendingJoinRequests > 0 && (
          <button
            type="button"
            onClick={() => navigate('/app/students')}
            className="flex min-h-12 items-center gap-3 rounded-2xl bg-primary-soft/70 px-4 py-3 text-left text-sm font-semibold text-primary hover:bg-primary-soft"
          >
            <Users className="size-4 shrink-0" strokeWidth={2} /> {d.pendingJoinRequests} yêu cầu vào lớp chờ duyệt
            <ArrowRight className="ml-auto size-4" strokeWidth={2} />
          </button>
        )}
        {d.pendingAbsenceRequests > 0 && (
          <button
            type="button"
            onClick={() => navigate('/app/schedule')}
            className="flex min-h-12 items-center gap-3 rounded-2xl bg-primary-soft/70 px-4 py-3 text-left text-sm font-semibold text-primary hover:bg-primary-soft"
          >
            <MessageSquareText className="size-4 shrink-0" strokeWidth={2} /> {d.pendingAbsenceRequests} đơn xin nghỉ chờ duyệt
            <ArrowRight className="ml-auto size-4" strokeWidth={2} />
          </button>
        )}
        {d.newLeads > 0 && (
          <button
            type="button"
            onClick={() => navigate('/app/leads')}
            className="flex min-h-12 items-center gap-3 rounded-2xl bg-accent-soft px-4 py-3 text-left text-sm font-semibold text-accent-strong hover:bg-[#ffedd5]"
          >
            <UserPlus className="size-4 shrink-0" strokeWidth={2} /> {d.newLeads} đăng ký học mới
            <ArrowRight className="ml-auto size-4" strokeWidth={2} />
          </button>
        )}
        {d.overdueInvoices.slice(0, 4).map((i) => (
          <Link key={i.id} to="/app/tuition?filter=overdue" className="rounded-2xl bg-[#f1f5f9] p-4 hover:bg-[#e9edf3]">
            <div className="flex items-start justify-between gap-3">
              <div className="min-w-0">
                <p className="truncate font-bold text-ink">{i.studentName}</p>
                <p className="truncate text-xs text-ink-muted">{i.className}</p>
              </div>
              <p className="shrink-0 font-bold text-danger">{money(i.remainingAmount)}</p>
            </div>
            <p className="mt-2 text-xs font-bold text-danger">Quá hạn từ {date(i.dueDate)}</p>
          </Link>
        ))}
        {d.overdueInvoices.length > 4 && (
          <Button to="/app/tuition?filter=overdue" variant="ghost" size="sm">
            Xem tất cả {d.overdueInvoices.length} phiếu quá hạn
          </Button>
        )}
      </CardBody>
    </Card>
  )
}

// Students absent more than this many sessions this month are listed in the attendance card
const ABSENCE_THRESHOLD = 2

function AttendanceCard({ d }) {
  return (
    <Card>
      <CardHeader icon={UserCheck} title="Chuyên cần 30 ngày" subtitle={`Toàn bộ ${d.openClasses} lớp`} />
      <CardBody className="grid grid-cols-1 gap-0 lg:grid-cols-3">
        <div className="flex flex-col items-center justify-center gap-4 py-2 lg:col-span-1">
          <RadialProgress
            value={d.attendanceRateLast30Days}
            label={`${d.attendanceRateLast30Days}%`}
            caption={d.attendanceRateLast30Days >= 90 ? 'Tốt' : d.attendanceRateLast30Days >= 75 ? 'Khá' : 'Cần chú ý'}
            size={152}
          />
          <Button to="/app/classes" variant="ghost" size="sm">
            <School className="size-4" strokeWidth={2} /> Xem chi tiết theo lớp
          </Button>
        </div>

        <div className="border-t border-line pt-5 mt-5 lg:border-t-0 lg:mt-0 lg:pt-0 lg:border-l lg:pl-6 lg:col-span-2">
          <p className="text-sm font-bold text-ink">Học viên vắng nhiều</p>
          <p className="mt-0.5 text-xs text-ink-muted">Vắng hơn {ABSENCE_THRESHOLD} buổi trong tháng này</p>
          <AttendanceAlertsList threshold={ABSENCE_THRESHOLD} limit={6} columns={2} className="mt-3" />
        </div>
      </CardBody>
    </Card>
  )
}

function DashboardSkeleton() {
  return (
    <div className="flex flex-col gap-6">
      <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-4">
        {Array.from({ length: 4 }, (_, i) => (
          <Skeleton key={i} className="h-36 rounded-2xl" />
        ))}
      </div>
      <div className="grid grid-cols-1 gap-6 xl:grid-cols-3">
        <div className="flex flex-col gap-6 xl:col-span-2">
          <Skeleton className="h-96 rounded-2xl" />
          <Skeleton className="h-96 rounded-2xl" />
        </div>
        <Skeleton className="h-96 rounded-2xl" />
      </div>
      <Skeleton className="h-72 rounded-2xl" />
    </div>
  )
}

export default function TeacherDashboardPage() {
  const user = useAuthStore((s) => s.user)
  const dashboard = useDashboard()
  const firstName = user.displayName.split(' ').at(-1)

  return (
    <>
      <QueryState query={dashboard} skeleton={<DashboardSkeleton />}>
        {(d) => (
          <>
            <PageHeader
              title={`${greeting()}, ${firstName}!`}
              description={
                <>
                  Hôm nay là {todayLabel()}. Bạn có <strong className="text-primary">{d.todaySessions.length} buổi dạy</strong> và{' '}
                  <strong className="text-danger">{d.overdueInvoiceCount} phiếu học phí quá hạn</strong>.
                </>
              }
              actions={
                <>
                  <Button variant="soft" to="/app/tuition">
                    <ReceiptText className="size-4" strokeWidth={2} /> Lập phiếu học phí
                  </Button>
                  <Button to="/app/schedule">
                    <Plus className="size-4" strokeWidth={2} /> Lịch dạy & điểm danh
                  </Button>
                </>
              }
            />
            <div className="flex flex-col gap-6">
              <RevealGroup className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-4">
                <RevealItem variant="app">
                  <StatCard label="Học viên đang học" value={d.activeStudents} icon={Users} hint={`${d.openClasses} lớp đang mở`} />
                </RevealItem>
                <RevealItem variant="app">
                  <StatCard
                    label="Buổi dạy tuần này"
                    value={`${d.sessionsThisWeek} buổi`}
                    icon={CalendarCheck2}
                    tone="info"
                    hint={`${d.todaySessions.length} buổi hôm nay`}
                  />
                </RevealItem>
                <RevealItem variant="app">
                  <StatCard label="Đã thu tháng này" value={money(d.receivedThisMonth)} icon={Banknote} tone="success" hint="Tính theo ngày ghi nhận thanh toán" />
                </RevealItem>
                <RevealItem variant="app">
                  <StatCard
                    label="Còn phải thu"
                    value={money(d.outstandingAmount)}
                    icon={AlertTriangle}
                    tone={d.overdueInvoiceCount ? 'danger' : 'warning'}
                    hint={`${d.overdueInvoiceCount} phiếu quá hạn`}
                  />
                </RevealItem>
              </RevealGroup>

              <div className="grid grid-cols-1 gap-6 xl:grid-cols-3">
                <div className="flex flex-col gap-6 xl:col-span-2">
                  <Reveal variant="app">
                    <Card>
                      <CardHeader
                        icon={CalendarCheck2}
                        title="Lịch dạy & điểm danh hôm nay"
                        subtitle={todayLabel()}
                        actions={
                          <Button variant="soft" size="sm" to="/app/schedule">
                            Xem cả tuần <ArrowRight className="size-4" strokeWidth={2} />
                          </Button>
                        }
                      />
                      <CardBody>
                        <TodaySchedule sessions={d.todaySessions} />
                      </CardBody>
                    </Card>
                  </Reveal>
                  <Reveal variant="app">
                    <Card>
                      <CardHeader
                        title="Học phí đã thu 6 tháng qua"
                        subtitle="Cột đậm là tháng hiện tại"
                        actions={
                          <span className="rounded-full bg-[#f1f5f9] px-3 py-1 text-xs font-semibold text-ink-muted">
                            Còn phải thu <span className="font-bold text-danger">{money(d.outstandingAmount)}</span>
                          </span>
                        }
                      />
                      <CardBody>
                        <RevenueChart data={d.revenueLast6Months} />
                      </CardBody>
                    </Card>
                  </Reveal>
                </div>

                <Reveal variant="app" className="h-full">
                  <UrgentCard d={d} className="h-full" />
                </Reveal>
              </div>

              <Reveal variant="app">
                <AttendanceCard d={d} />
              </Reveal>
            </div>
          </>
        )}
      </QueryState>
    </>
  )
}
