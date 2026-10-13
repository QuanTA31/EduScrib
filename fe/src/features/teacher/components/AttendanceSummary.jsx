import { Skeleton } from '../../../components/ui/Feedback.jsx'
import { useAttendanceSummary } from '../api.js'

const ITEMS = [
  { key: 'present', label: 'Có mặt', dot: 'bg-success' },
  { key: 'late', label: 'Đi muộn', dot: 'bg-warning' },
  { key: 'absentExcused', label: 'Có phép', dot: 'bg-info' },
  { key: 'absentUnexcused', label: 'Không phép', dot: 'bg-danger' },
]

/**
 * Attendance marks between `from` and `to` (yyyy-MM-dd), optionally for one class.
 * `inverted` renders on the dark hero banner.
 */
export default function AttendanceSummary({ from, to, classId, inverted = false }) {
  const summary = useAttendanceSummary({ from, to, ...(classId ? { classId } : {}) })
  if (summary.isPending) return <Skeleton className="h-20 rounded-2xl" />
  if (summary.isError) return null
  const s = summary.data
  const tile = inverted ? 'bg-white/10' : 'bg-[#f1f5f9]'
  const muted = inverted ? 'text-white/70' : 'text-ink-muted'
  return (
    <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-5">
      <div className={`col-span-2 rounded-2xl p-3 sm:col-span-1 ${tile}`}>
        <p className={`text-xs font-semibold ${muted}`}>Tỉ lệ chuyên cần</p>
        <p className="mt-0.5 text-xl font-extrabold tabular-nums">{s.markedCount ? `${Math.round(s.attendanceRate)}%` : '—'}</p>
        <p className={`text-[11px] ${muted}`}>
          {s.markedCount} lượt / {s.sessionCount} buổi
        </p>
      </div>
      {ITEMS.map((item) => (
        <div key={item.key} className={`rounded-2xl p-3 ${tile}`}>
          <p className={`flex items-center gap-1.5 text-xs font-semibold ${muted}`}>
            <span className={`size-2 rounded-full ${item.dot}`} aria-hidden="true" /> {item.label}
          </p>
          <p className="mt-0.5 text-xl font-extrabold tabular-nums">{s[item.key]}</p>
        </div>
      ))}
    </div>
  )
}
