import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { BarChart3, Bug, Inbox, Lightbulb, MapPin, MessageCircleQuestion } from 'lucide-react'
import StatCard from '../../../components/ui/StatCard.jsx'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { QueryState, Skeleton } from '../../../components/ui/Feedback.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../../components/ui/Reveal.jsx'
import { useFeedbackStats } from '../api.js'

// Fixed order and colours per feedback type (validated categorical palette, legend + tooltip carry the labels)
const SERIES = [
  { key: 'bug_report', type: 'BUG_REPORT', label: 'Báo lỗi', color: '#4f46e5' },
  { key: 'feature_request', type: 'FEATURE_REQUEST', label: 'Góp ý tính năng', color: '#ea580c' },
  { key: 'question', type: 'QUESTION', label: 'Câu hỏi', color: '#0891b2' },
]

/** Module Z feedback statistics: totals, per type per month, most reported pages. */
export default function FeedbackStatsCards() {
  const stats = useFeedbackStats()
  return (
    <QueryState query={stats} skeleton={<Skeleton className="mb-5 h-40" />}>
      {(s) => {
        const count = (type) => s.byType.find((t) => t.key === type)?.count ?? 0
        const months = s.byMonth.map((m) => ({ ...m, label: `T${Number(m.month.slice(5))}/${m.month.slice(2, 4)}` }))
        return (
          <div className="mb-5 flex flex-col gap-5">
            <RevealGroup className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
              <RevealItem variant="app">
                <StatCard edge label="Tổng góp ý" value={s.total} icon={Inbox} hint="Không tính góp ý đã gộp" />
              </RevealItem>
              <RevealItem variant="app">
                <StatCard
                  edge
                  label="Đang mở"
                  value={s.open}
                  icon={BarChart3}
                  tone={s.open ? 'warning' : 'success'}
                  hint="Mới + đang xem xét"
                />
              </RevealItem>
              <RevealItem variant="app">
                <StatCard edge label="Báo lỗi" value={count('BUG_REPORT')} icon={Bug} tone="danger" />
              </RevealItem>
              <RevealItem variant="app">
                <StatCard
                  edge
                  label="Tính năng / câu hỏi"
                  value={`${count('FEATURE_REQUEST')} / ${count('QUESTION')}`}
                  icon={Lightbulb}
                  tone="info"
                />
              </RevealItem>
            </RevealGroup>
            <div className="grid grid-cols-1 gap-5 xl:grid-cols-3">
              <Reveal variant="app" className="xl:col-span-2">
                <Card className="h-full">
                  <CardHeader icon={MessageCircleQuestion} title="Góp ý theo tháng" subtitle="6 tháng gần nhất, theo loại" />
                  <CardBody>
                    <ul className="mb-3 flex flex-wrap gap-4 text-xs text-ink-muted" aria-label="Chú thích">
                      {SERIES.map((x) => (
                        <li key={x.key} className="flex items-center gap-1.5">
                          <span className="size-2.5 rounded-full" style={{ background: x.color }} /> {x.label}
                        </li>
                      ))}
                    </ul>
                    <div className="h-52" role="img" aria-label="Biểu đồ số góp ý mỗi tháng theo loại">
                      <ResponsiveContainer width="100%" height="100%">
                        <BarChart data={months} margin={{ top: 4, right: 4, left: -8, bottom: 0 }}>
                          <CartesianGrid stroke="var(--color-line)" vertical={false} />
                          <XAxis
                            dataKey="label"
                            tick={{ fontSize: 12, fill: 'var(--color-ink-muted)' }}
                            axisLine={false}
                            tickLine={false}
                          />
                          <YAxis
                            allowDecimals={false}
                            tick={{ fontSize: 12, fill: 'var(--color-ink-muted)' }}
                            axisLine={false}
                            tickLine={false}
                            width={32}
                          />
                          <Tooltip
                            cursor={{ fill: 'var(--color-primary-soft)', opacity: 0.6 }}
                            content={({ active, payload }) => {
                              if (!active || !payload?.length) return null
                              const m = payload[0].payload
                              return (
                                <div className="surface rounded-xl px-3 py-2 text-xs text-ink">
                                  <p className="font-bold">
                                    Tháng {m.month.slice(5)}/{m.month.slice(0, 4)}
                                  </p>
                                  {SERIES.map((x) => (
                                    <p key={x.key}>
                                      {x.label}: {m[x.key]}
                                    </p>
                                  ))}
                                </div>
                              )
                            }}
                          />
                          {SERIES.map((x, i) => (
                            <Bar
                              key={x.key}
                              dataKey={x.key}
                              stackId="types"
                              fill={x.color}
                              stroke="var(--color-paper)"
                              strokeWidth={1}
                              maxBarSize={28}
                              radius={i === SERIES.length - 1 ? [4, 4, 0, 0] : 0}
                            />
                          ))}
                        </BarChart>
                      </ResponsiveContainer>
                    </div>
                    <table className="sr-only">
                      <caption>Số góp ý theo tháng và loại</caption>
                      <tbody>
                        {months.map((m) => (
                          <tr key={m.month}>
                            <th scope="row">{m.month}</th>
                            {SERIES.map((x) => (
                              <td key={x.key}>
                                {x.label}: {m[x.key]}
                              </td>
                            ))}
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </CardBody>
                </Card>
              </Reveal>
              <Reveal variant="app">
                <Card className="h-full">
                  <CardHeader icon={MapPin} title="Trang được báo nhiều nhất" subtitle="Theo đường dẫn người gửi đang xem" />
                  <CardBody>
                    {s.topPages.length === 0 ? (
                      <p className="rounded-2xl bg-[#f1f5f9] px-4 py-6 text-center text-sm text-ink-muted">Chưa có dữ liệu trang.</p>
                    ) : (
                      <ol className="flex flex-col gap-2">
                        {s.topPages.map((p) => (
                          <li key={p.key} className="flex items-center justify-between gap-3 rounded-2xl bg-[#f1f5f9] px-4 py-2.5 text-sm">
                            <span className="truncate font-mono text-xs text-ink">{p.key}</span>
                            <span className="font-bold text-ink tabular-nums">{p.count}</span>
                          </li>
                        ))}
                      </ol>
                    )}
                  </CardBody>
                </Card>
              </Reveal>
            </div>
          </div>
        )
      }}
    </QueryState>
  )
}
