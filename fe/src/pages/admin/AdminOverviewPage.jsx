import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import {
  Banknote,
  CircleCheck,
  ClipboardList,
  LayoutDashboard,
  ListChecks,
  MessageSquare,
  PieChart,
  School,
  ShieldAlert,
  TrendingUp,
  UserRound,
  Users,
} from 'lucide-react'
import RadialProgress from '../../components/ui/RadialProgress.jsx'
import PageHeader from '../../components/ui/PageHeader.jsx'
import StatCard from '../../components/ui/StatCard.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import { QueryState, Skeleton } from '../../components/ui/Feedback.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import Button from '../../components/ui/Button.jsx'
import Badge from '../../components/ui/Badge.jsx'
import { useAdminOverview, useAdminPlans } from '../../features/admin/api.js'
import SystemUsageCards from '../../features/admin/components/SystemUsageCards.jsx'
import { compactMoney, date, money } from '../../lib/format.js'

/** Confirmed plan revenue per month (one series, indigo); confirmed payments and new teachers show in the tooltip. */
function RevenueCard({ o }) {
  const rows = o.revenueLast6Months.map((m) => ({ ...m, label: `T${Number(m.month.slice(5))}/${m.month.slice(2, 4)}` }))
  const total = rows.reduce((sum, m) => sum + m.revenue, 0)
  return (
    <Card>
      <CardHeader
        icon={Banknote}
        title="Doanh thu gói 6 tháng"
        subtitle={`Thanh toán gói đã xác nhận · tổng ${money(total)}`}
        actions={
          o.pendingPaymentCount > 0 && (
            <Button variant="soft" size="sm" to="/admin/payments">
              {o.pendingPaymentCount} chờ xác nhận · {money(o.pendingPaymentAmount)}
            </Button>
          )
        }
      />
      <CardBody>
        {total === 0 ? (
          <p className="rounded-2xl bg-[#f1f5f9] px-4 py-8 text-center text-sm text-ink-muted">
            Chưa có thanh toán gói nào được xác nhận trong 6 tháng qua.
          </p>
        ) : (
          <>
            <div className="h-64" role="img" aria-label="Biểu đồ doanh thu gói 6 tháng gần nhất">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={rows} margin={{ top: 10, right: 4, left: -8, bottom: 0 }}>
                  <CartesianGrid stroke="var(--color-line)" vertical={false} />
                  <XAxis dataKey="label" tick={{ fontSize: 12, fill: 'var(--color-ink-muted)' }} axisLine={false} tickLine={false} />
                  <YAxis
                    tickFormatter={compactMoney}
                    tick={{ fontSize: 12, fill: 'var(--color-ink-muted)' }}
                    axisLine={false}
                    tickLine={false}
                    width={56}
                  />
                  <Tooltip
                    cursor={{ fill: 'var(--color-primary-soft)', opacity: 0.6 }}
                    content={({ active, payload }) => {
                      if (!active || !payload?.length) return null
                      const m = payload[0].payload
                      return (
                        <div className="surface rounded-xl px-3 py-2 text-xs">
                          <p className="font-bold text-ink">
                            Tháng {m.month.slice(5)}/{m.month.slice(0, 4)}
                          </p>
                          <p className="text-ink">Doanh thu: {money(m.revenue)}</p>
                          <p className="text-ink-muted">
                            {m.confirmedPayments} thanh toán · {m.newTeachers} giáo viên mới
                          </p>
                        </div>
                      )
                    }}
                  />
                  <Bar dataKey="revenue" fill="var(--color-primary)" radius={[4, 4, 0, 0]} maxBarSize={24} />
                </BarChart>
              </ResponsiveContainer>
            </div>
            <table className="sr-only">
              <caption>Doanh thu gói theo tháng</caption>
              <tbody>
                {rows.map((m) => (
                  <tr key={m.month}>
                    <th scope="row">{m.month}</th>
                    <td>{money(m.revenue)}</td>
                    <td>{m.confirmedPayments} thanh toán</td>
                    <td>{m.newTeachers} giáo viên mới</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </>
        )}
      </CardBody>
    </Card>
  )
}

/** One row of the work queue: icon, label, count + detail on the left, a "Xem" link on the right. */
function QueueRow({ icon: Icon, label, count, detail, badge, to }) {
  return (
    <li className="flex items-center justify-between gap-3 py-3.5">
      <div className="flex min-w-0 items-center gap-3">
        <span className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-primary-soft text-primary">
          <Icon className="size-4" strokeWidth={1.75} />
        </span>
        <div className="min-w-0">
          <p className="text-sm font-semibold text-ink">
            {label} <span className="tabular-nums">· {count}</span>
          </p>
          {detail && <p className="flex flex-wrap items-center gap-2 text-xs text-ink-muted">{detail}{badge}</p>}
        </div>
      </div>
      <Button variant="ghost" size="sm" to={to} className="shrink-0">
        Xem
      </Button>
    </li>
  )
}

/** Admin work queue: pending plan payments, open deletion requests and new feedback, each linking to its screen. */
function WorkQueueCard({ o }) {
  const empty = o.pendingPaymentCount + o.openDeletionRequestCount + o.newFeedbackCount === 0
  return (
    <Card>
      <CardHeader icon={ListChecks} title="Việc cần xử lý" subtitle="Các hàng đợi đang chờ quản trị viên" />
      <CardBody>
        {empty ? (
          <p className="flex items-center gap-2 text-sm text-success">
            <CircleCheck className="size-5" strokeWidth={1.75} /> Không có việc tồn đọng
          </p>
        ) : (
          <ul className="divide-y divide-line">
            <QueueRow
              icon={Banknote}
              label="Thanh toán gói chờ xác nhận"
              count={o.pendingPaymentCount}
              detail={o.pendingPaymentCount > 0 ? money(o.pendingPaymentAmount) : null}
              to="/admin/payments"
            />
            <QueueRow
              icon={ShieldAlert}
              label="Yêu cầu xoá dữ liệu"
              count={o.openDeletionRequestCount}
              detail={o.openDeletionRequestCount > 0 ? `Hạn gần nhất ${date(o.nextDeletionDueAt)}` : null}
              badge={o.urgentDeletionRequestCount > 0 && <Badge tone="danger">Sắp/quá hạn</Badge>}
              to="/admin/cleanup?tab=requests"
            />
            <QueueRow icon={MessageSquare} label="Góp ý mới" count={o.newFeedbackCount} to="/admin/feedback" />
          </ul>
        )}
      </CardBody>
    </Card>
  )
}

export default function AdminOverviewPage() {
  const overview = useAdminOverview()
  // Plan display names are configured by the admin in /admin/plans; fall back to the code while loading
  const planNames = Object.fromEntries((useAdminPlans().data ?? []).map((p) => [p.planCode, p.planName]))
  return (
    <>
      <PageHeader
        icon={LayoutDashboard}
        eyebrow="Quản trị hệ thống"
        title="Tổng quan hệ thống"
        description="Chỉ số tổng hợp; quản trị viên không xem dữ liệu điểm danh, học phí hay điểm của giáo viên."
      />
      <QueryState query={overview} skeleton={<Skeleton className="h-96" />}>
        {(o) => {
          const queueTotal = o.pendingPaymentCount + o.openDeletionRequestCount + o.newFeedbackCount
          const totalSubscribers = Object.values(o.subscribersByPlan).reduce((a, b) => a + b, 0) || 1
          const paid = Object.entries(o.subscribersByPlan)
            .filter(([plan]) => plan !== 'FREE')
            .reduce((a, [, n]) => a + n, 0)
          return (
            <div className="flex flex-col gap-5">
              <RevealGroup className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
                <RevealItem variant="app">
                  <StatCard edge label="Giáo viên" value={o.teacherCount} icon={UserRound} hint="Tài khoản giáo viên đang hoạt động" />
                </RevealItem>
                <RevealItem variant="app">
                  <StatCard
                    edge
                    label="Học viên có tài khoản"
                    value={o.studentCount}
                    icon={Users}
                    tone="info"
                    hint="Không gồm học viên do giáo viên tự quản lý"
                  />
                </RevealItem>
                <RevealItem variant="app">
                  <StatCard edge label="Lớp học" value={o.classCount} icon={School} tone="success" hint="Trên toàn hệ thống" />
                </RevealItem>
                <RevealItem variant="app">
                  <StatCard
                    edge
                    label="Việc cần xử lý"
                    value={queueTotal}
                    hint="Thanh toán · yêu cầu xoá · góp ý"
                    icon={ClipboardList}
                    tone={o.urgentDeletionRequestCount > 0 ? 'danger' : queueTotal > 0 ? 'warning' : 'success'}
                  />
                </RevealItem>
              </RevealGroup>
              <Reveal variant="app">
                <WorkQueueCard o={o} />
              </Reveal>
              <div className="grid grid-cols-1 gap-5 xl:grid-cols-3">
                <Reveal variant="app" className="flex flex-col gap-5 xl:col-span-2">
                  <RevenueCard o={o} />
                  <Card>
                    <CardHeader icon={TrendingUp} title="Tài khoản đăng ký mới" subtitle="30 ngày gần nhất" />
                    <CardBody>
                      <div className="h-64" role="img" aria-label="Biểu đồ số tài khoản đăng ký mới mỗi ngày">
                        <ResponsiveContainer width="100%" height="100%">
                          <BarChart
                            data={o.signupsLast30Days.map((d) => ({ ...d, label: d.date.slice(8, 10) + '/' + d.date.slice(5, 7) }))}
                          >
                            <CartesianGrid stroke="var(--color-line)" vertical={false} />
                            <XAxis
                              dataKey="label"
                              tick={{ fontSize: 11, fill: 'var(--color-ink-muted)' }}
                              axisLine={false}
                              tickLine={false}
                              interval={4}
                            />
                            <YAxis
                              allowDecimals={false}
                              tick={{ fontSize: 11, fill: 'var(--color-ink-muted)' }}
                              axisLine={false}
                              tickLine={false}
                              width={32}
                            />
                            <Tooltip formatter={(v) => [v, 'Tài khoản mới']} />
                            <Bar dataKey="count" fill="var(--color-primary)" radius={[8, 8, 2, 2]} />
                          </BarChart>
                        </ResponsiveContainer>
                      </div>
                    </CardBody>
                  </Card>
                </Reveal>
                <Reveal variant="app">
                  <Card className="h-full">
                    <CardHeader icon={PieChart} title="Cơ cấu gói" subtitle="Giáo viên theo gói đang dùng" />
                    <CardBody className="flex flex-col items-center gap-4">
                      <RadialProgress
                        value={(paid / totalSubscribers) * 100}
                        label={String(Object.values(o.subscribersByPlan).reduce((a, b) => a + b, 0))}
                        caption="giáo viên"
                        size={150}
                      />
                      <p className="text-xs text-ink-muted">Vòng tô đậm: tỉ lệ giáo viên dùng gói trả phí</p>
                      <ul className="flex w-full flex-col gap-2">
                        {Object.entries(o.subscribersByPlan).map(([plan, count]) => (
                          <li key={plan} className="flex items-center justify-between rounded-2xl bg-[#f1f5f9] px-4 py-2.5 text-sm">
                            <span className="flex items-center gap-2 font-semibold text-ink">
                              <span className={`size-2.5 rounded-full ${plan === 'FREE' ? 'bg-[#c7c4d8]' : 'bg-primary'}`} /> {planNames[plan] ?? plan}
                            </span>
                            <span className="flex items-center gap-2">
                              <span className="font-bold text-ink">{count}</span>
                              <span className="rounded-full bg-primary-soft px-2 py-0.5 text-xs font-bold text-primary">
                                {Math.round((count / totalSubscribers) * 100)}%
                              </span>
                            </span>
                          </li>
                        ))}
                      </ul>
                    </CardBody>
                  </Card>
                </Reveal>
              </div>
              <SystemUsageCards />
            </div>
          )
        }}
      </QueryState>
    </>
  )
}
