import { ArrowRight } from 'lucide-react'
import { auditChanges } from '../../lib/auditLabels.js'

// Old → new values of one audit-log row, one line per field
export default function AuditChanges({ oldValues, newValues }) {
  const changes = auditChanges(oldValues, newValues)
  if (!changes.length) return <span className="text-ink-muted">—</span>
  return (
    <ul className="flex flex-col gap-0.5 text-xs">
      {changes.map((c) => (
        <li key={c.key} className="flex flex-wrap items-center gap-1">
          <span className="text-ink-muted">{c.label}:</span>
          {c.before != null && <span className="text-ink-muted line-through decoration-ink-muted/60">{c.before}</span>}
          {c.before != null && c.after != null && <ArrowRight className="size-3 text-ink-muted" strokeWidth={2} aria-label="thành" />}
          {c.after != null && <span className="font-semibold text-ink">{c.after}</span>}
        </li>
      ))}
    </ul>
  )
}
