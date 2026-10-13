import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { HardDrive, Mail } from 'lucide-react'
import { Card, CardBody, CardHeader } from '../../../components/ui/Card.jsx'
import { QueryState, Skeleton } from '../../../components/ui/Feedback.jsx'
import { Reveal } from '../../../components/ui/Reveal.jsx'
import { useSystemStats } from '../api.js'
import { fileSize } from '../../../lib/format.js'

const PURPOSE = {
  TEACHER_AVATAR: 'Ảnh hồ sơ giáo viên',
  MATERIAL: 'Tài liệu',
  RECEIPT_PDF: 'Phiếu thu PDF',
  REPORT_TEMPLATE: 'Mẫu báo cáo Excel',
  REPORT_OUTPUT: 'Báo cáo đã xuất',
  MONTHLY_REPORT_PDF: 'Báo cáo tháng PDF',
  FEEDBACK_SCREENSHOT: 'Ảnh chụp góp ý',
}
const SERIES = [
  { key: 'sent', label: 'Đã gửi', color: 'var(--color-primary)' },
  { key: 'failed', label: 'Lỗi', color: 'var(--color-danger)' },
]

/** Emails per day for 30 days, sent vs failed stacked (failed is a status, labelled in the legend and tooltip). */
function EmailCard({ s }) {
  const rows = s.emailsLast30Days.map((d) => ({ ...d, label: `${d.date.slice(8, 10)}/${d.date.slice(5, 7)}` }))
  return (
    <Card className="h-full">
      <CardHeader
        icon={Mail}
        title="Email hệ thống"
        subtitle={`30 ngày: ${s.emailsSent30Days} đã gửi · ${s.emailsFailed30Days} lỗi · ${s.emailsQueued} đang chờ gửi`}
      />
      <CardBody>
        <ul className="mb-3 flex flex-wrap gap-4 text-xs text-ink-muted" aria-label="Chú thích">
          {SERIES.map((x) => (
            <li key={x.key} className="flex items-center gap-1.5">
              <span className="size-2.5 rounded-full" style={{ background: x.color }} /> {x.label}
            </li>
          ))}
        </ul>
        <div className="h-56" role="img" aria-label="Biểu đồ số email gửi mỗi ngày trong 30 ngày">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={rows} margin={{ top: 4, right: 4, left: -8, bottom: 0 }}>
              <CartesianGrid stroke="var(--color-line)" vertical={false} />
              <XAxis dataKey="label" tick={{ fontSize: 11, fill: 'var(--color-ink-muted)' }} axisLine={false} tickLine={false} interval={4} />
              <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: 'var(--color-ink-muted)' }} axisLine={false} tickLine={false} width={32} />
              <Tooltip
                cursor={{ fill: 'var(--color-primary-soft)', opacity: 0.6 }}
                content={({ active, payload }) => {
                  if (!active || !payload?.length) return null
                  const d = payload[0].payload
                  return (
                    <div className="surface rounded-xl px-3 py-2 text-xs text-ink">
                      <p className="font-bold">{d.date.split('-').reverse().join('/')}</p>
                      <p>Đã gửi: {d.sent}</p>
                      <p>Lỗi: {d.failed}</p>
                      {d.queued > 0 && <p className="text-ink-muted">Đang chờ: {d.queued}</p>}
                    </div>
                  )
                }}
              />
              {SERIES.map((x, i) => (
                <Bar
                  key={x.key}
                  dataKey={x.key}
                  stackId="emails"
                  fill={x.color}
                  stroke="var(--color-paper)"
                  strokeWidth={1}
                  maxBarSize={16}
                  radius={i === SERIES.length - 1 ? [4, 4, 0, 0] : 0}
                />
              ))}
            </BarChart>
          </ResponsiveContainer>
        </div>
        <table className="sr-only">
          <caption>Email gửi theo ngày</caption>
          <tbody>
            {rows.map((d) => (
              <tr key={d.date}>
                <th scope="row">{d.date}</th>
                <td>{d.sent} đã gửi</td>
                <td>{d.failed} lỗi</td>
              </tr>
            ))}
          </tbody>
        </table>
      </CardBody>
    </Card>
  )
}

/** Stored bytes per file type as proportion bars, plus active accounts. */
function StorageCard({ s }) {
  const max = Math.max(1, ...s.storageByPurpose.map((p) => p.bytes))
  return (
    <Card className="h-full">
      <CardHeader icon={HardDrive} title="Lưu trữ & hoạt động" subtitle={`${fileSize(s.storageBytes)} · ${s.fileCount} tệp`} />
      <CardBody className="flex flex-col gap-4">
        <div className="grid grid-cols-2 gap-2.5">
          <div className="rounded-2xl bg-[#f1f5f9] px-4 py-3">
            <p className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">Hoạt động 7 ngày</p>
            <p className="mt-1 text-2xl font-extrabold text-ink tabular-nums">{s.activeUsers7Days}</p>
          </div>
          <div className="rounded-2xl bg-[#f1f5f9] px-4 py-3">
            <p className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">Hoạt động 30 ngày</p>
            <p className="mt-1 text-2xl font-extrabold text-ink tabular-nums">{s.activeUsers30Days}</p>
          </div>
        </div>
        {s.storageByPurpose.length === 0 ? (
          <p className="rounded-2xl bg-[#f1f5f9] px-4 py-6 text-center text-sm text-ink-muted">Chưa có tệp nào được lưu.</p>
        ) : (
          <ul className="flex flex-col gap-3">
            {s.storageByPurpose.map((p) => (
              <li key={p.purpose}>
                <div className="flex items-baseline justify-between gap-3 text-sm">
                  <span className="font-semibold text-ink">{PURPOSE[p.purpose] ?? p.purpose}</span>
                  <span className="text-ink-muted tabular-nums">
                    {fileSize(p.bytes)} · {p.files} tệp
                  </span>
                </div>
                <div className="mt-1.5 h-2 rounded-full bg-[#eef0f6]">
                  <div className="h-2 rounded-full bg-primary" style={{ width: `${Math.max(2, (p.bytes / max) * 100)}%` }} />
                </div>
              </li>
            ))}
          </ul>
        )}
      </CardBody>
    </Card>
  )
}

/** Module Z system statistics: emails sent, storage used and active accounts. */
export default function SystemUsageCards() {
  const stats = useSystemStats()
  return (
    <QueryState query={stats} skeleton={<Skeleton className="h-72" />}>
      {(s) => (
        <div className="grid grid-cols-1 gap-5 xl:grid-cols-3">
          <Reveal variant="app" className="xl:col-span-2">
            <EmailCard s={s} />
          </Reveal>
          <Reveal variant="app">
            <StorageCard s={s} />
          </Reveal>
        </div>
      )}
    </QueryState>
  )
}
