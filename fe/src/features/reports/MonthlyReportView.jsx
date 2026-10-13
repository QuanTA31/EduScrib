import Badge from '../../components/ui/Badge.jsx'
import { ATTENDANCE, MASTERY_TONE } from '../../lib/labels.js'
import { date, money, points } from '../../lib/format.js'

const INVOICE_STATUS = {
  ISSUED: { label: 'Chưa đóng', tone: 'warning' },
  PARTIALLY_PAID: { label: 'Đóng một phần', tone: 'info' },
  PAID: { label: 'Đã đóng', tone: 'success' },
  OVERDUE: { label: 'Quá hạn', tone: 'danger' },
}

function Section({ title, children }) {
  return (
    <section className="flex flex-col gap-2">
      <h3 className="text-xs font-semibold uppercase tracking-wide text-ink-muted">{title}</h3>
      {children}
    </section>
  )
}

/** Renders the frozen JSON snapshot of a monthly report (same for teacher preview and student view). */
export default function MonthlyReportView({ report }) {
  const snap = JSON.parse(report.snapshot)
  const att = snap.attendance ?? {}
  const absent = (att.absentExcused ?? 0) + (att.absentUnexcused ?? 0)
  return (
    <div className="flex flex-col gap-6">
      <Section title="Chuyên cần">
        <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
          {[
            ['Buổi học', att.sessions ?? 0],
            ['Có mặt', (att.present ?? 0) + (att.late ?? 0)],
            ['Vắng', absent],
            ['Chuyên cần', att.rate == null ? '—' : `${att.rate}%`],
          ].map(([label, value]) => (
            <div key={label} className="rounded-md bg-app/70 px-3 py-2">
              <p className="text-xs text-ink-muted">{label}</p>
              <p className="text-xl font-bold">{value}</p>
            </div>
          ))}
        </div>
        {snap.sessions?.length > 0 && (
          <ul className="divide-y divide-line rounded-md border border-line text-sm">
            {snap.sessions.map((s, i) => (
              <li key={i} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2">
                <span>
                  <span className="font-medium">{date(s.date)}</span>
                  {s.topic && <span className="text-ink-muted"> · {s.topic}</span>}
                </span>
                {s.status ? <Badge tone={ATTENDANCE[s.status]?.tone}>{ATTENDANCE[s.status]?.label}</Badge> : <Badge>Chưa điểm danh</Badge>}
              </li>
            ))}
          </ul>
        )}
      </Section>

      <Section title="Điểm đã công bố">
        {snap.grades?.components?.length ? (
          <ul className="divide-y divide-line rounded-md border border-line text-sm">
            {snap.grades.components.map((c) => (
              <li key={c.name} className="flex items-center justify-between px-3 py-2">
                <span>
                  {c.name} <span className="text-xs text-ink-muted">({points(c.weight)}%)</span>
                </span>
                <span className="font-semibold">
                  {c.average == null ? <span className="font-normal text-ink-muted">Chưa công bố</span> : points(c.average)}
                </span>
              </li>
            ))}
            {snap.grades.finalScore != null && (
              <li className="flex items-center justify-between bg-primary-soft/60 px-3 py-2 font-semibold text-primary">
                <span>Điểm tổng</span>
                <span>{points(snap.grades.finalScore)}</span>
              </li>
            )}
          </ul>
        ) : (
          <p className="text-sm text-ink-muted">Chưa có đầu điểm.</p>
        )}
      </Section>

      {snap.tests?.length > 0 && (
        <Section title="Bài kiểm tra trong tháng">
          <ul className="divide-y divide-line rounded-md border border-line text-sm">
            {snap.tests.map((t, i) => (
              <li key={i} className="flex items-center justify-between px-3 py-2">
                <span>
                  {t.title} <span className="text-xs text-ink-muted">· {date(t.date)}</span>
                </span>
                <span className="font-semibold">{points(t.score10)}/10</span>
              </li>
            ))}
          </ul>
        </Section>
      )}

      {snap.topics?.length > 0 && (
        <Section title="Mức độ nắm vững theo phần kiến thức">
          <ul className="flex flex-col gap-2 text-sm">
            {snap.topics.map((t) => (
              <li key={t.name} className="grid grid-cols-[1fr_auto] items-center gap-x-3 gap-y-1">
                <span>{t.name}</span>
                <Badge tone={MASTERY_TONE[t.level]}>
                  {t.level} · {t.percent}%
                </Badge>
                <div className="col-span-2 h-1.5 overflow-hidden rounded-full bg-app">
                  <div
                    className={`h-full ${t.percent < 50 ? 'bg-danger' : t.percent < 80 ? 'bg-warning' : 'bg-success'}`}
                    style={{ width: `${t.percent}%` }}
                  />
                </div>
              </li>
            ))}
          </ul>
        </Section>
      )}

      {snap.tuition?.length > 0 && (
        <Section title="Học phí">
          <ul className="divide-y divide-line rounded-md border border-line text-sm">
            {snap.tuition.map((t) => (
              <li key={t.invoiceNumber} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2">
                <span>
                  <span className="font-mono text-xs">{t.invoiceNumber}</span> · {money(t.total)}
                  {t.remaining > 0 && <span className="text-danger"> · còn {money(t.remaining)}</span>}
                </span>
                <Badge tone={INVOICE_STATUS[t.status]?.tone}>{INVOICE_STATUS[t.status]?.label}</Badge>
              </li>
            ))}
          </ul>
        </Section>
      )}

      {report.teacherComment && (
        <Section title="Nhận xét của giáo viên">
          <p className="rounded-md bg-primary-soft/60 p-3 text-sm whitespace-pre-line">{report.teacherComment}</p>
        </Section>
      )}
    </div>
  )
}
