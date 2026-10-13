import { Phone, TriangleAlert } from 'lucide-react'
import Badge from '../../../components/ui/Badge.jsx'
import Button from '../../../components/ui/Button.jsx'
import { Card, CardHeader } from '../../../components/ui/Card.jsx'
import { EmptyState, QueryState } from '../../../components/ui/Feedback.jsx'
import { useAttendanceAlerts } from '../api.js'

/**
 * List of students who missed more than `threshold` sessions this month.
 * @param {number} threshold - Minimum number of absences to show (default 2).
 * @param {number} limit - Maximum number of students to show; if exceeded, shows "View all" button.
 * @param {number} columns - Number of columns for layout (1 or 2; default 1).
 * @param {string} className - CSS class for the ul element (default: px-4 pb-4 md:px-5).
 */
export function AttendanceAlertsList({ threshold = 2, limit, columns = 1, className = 'px-4 pb-4 md:px-5' }) {
  const alerts = useAttendanceAlerts(undefined, threshold)
  return (
    <QueryState query={alerts}>
      {(list) => {
        const rows = limit ? list.slice(0, limit) : list
        if (!rows.length) {
          return <EmptyState icon={TriangleAlert} title="Không có học viên vắng nhiều" description="Tháng này chưa ai vắng quá ngưỡng." />
        }
        return (
          <>
            <ul className={`${columns === 2 ? 'grid grid-cols-1 sm:grid-cols-2 gap-2' : 'flex flex-col gap-2'} ${className}`}>
              {rows.map((a) => (
                <li key={a.enrollmentId} className="flex items-center justify-between gap-3 rounded-2xl bg-[#f1f5f9] p-3.5">
                  <div className="min-w-0 text-sm">
                    <p className="font-bold">
                      {a.studentName}
                      {a.studentCode && <span className="ml-1.5 text-xs font-semibold text-ink-muted">{a.studentCode}</span>}
                    </p>
                    <p className="text-xs text-ink-muted">
                      {a.className} · {a.excusedAbsences} có phép{a.lateCount ? ` · đi muộn ${a.lateCount}` : ''}
                    </p>
                    {(a.guardianName || a.guardianPhone) && (
                      <p className="mt-0.5 text-xs text-ink-muted">
                        PH: {[a.guardianName, a.guardianPhone].filter(Boolean).join(' · ')}
                      </p>
                    )}
                  </div>
                  <div className="flex shrink-0 items-center gap-1">
                    <Badge tone="danger">Vắng {a.absences}</Badge>
                    {a.guardianPhone && (
                      <a
                        href={`tel:${a.guardianPhone.replace(/[^0-9+]/g, '')}`}
                        aria-label={`Gọi phụ huynh của ${a.studentName}`}
                        className="inline-flex size-11 items-center justify-center rounded-full text-primary transition-colors hover:bg-primary-soft md:size-9"
                      >
                        <Phone className="size-4" strokeWidth={1.75} />
                      </a>
                    )}
                  </div>
                </li>
              ))}
            </ul>
            {limit > 0 && list.length > limit && (
              <div className="flex justify-center px-4 pb-4 md:px-5">
                <Button to="/app/schedule" variant="ghost" size="sm">
                  Xem tất cả {list.length} học viên
                </Button>
              </div>
            )}
          </>
        )
      }}
    </QueryState>
  )
}

/** Card showing students with high absenteeism this month. */
export default function AttendanceAlertsCard({ threshold = 2, limit }) {
  return (
    <Card>
      <CardHeader title="Cảnh báo chuyên cần" subtitle={`Vắng hơn ${threshold} buổi trong tháng này`} icon={TriangleAlert} />
      <AttendanceAlertsList threshold={threshold} limit={limit} />
    </Card>
  )
}
