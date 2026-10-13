import Badge from './Badge.jsx'

// Usage state from the used/limit ratio: ≥ 80% near the limit, ≥ 100% full, > 100% over the limit
const usageLevel = (ratio) => {
  if (ratio == null) return null
  if (ratio > 1) return { label: 'Vượt giới hạn', tone: 'danger', bar: 'bg-danger' }
  if (ratio >= 1) return { label: 'Đã đầy', tone: 'danger', bar: 'bg-danger' }
  if (ratio >= 0.8) return { label: 'Sắp đầy', tone: 'warning', bar: 'bg-warning' }
  return { label: null, tone: null, bar: 'bg-primary' }
}

/**
 * "Used / limit" meter: label + values, a progress bar coloured by level and a status chip.
 * `limitText` null = unlimited (no bar); `ratio` = used / limit (may exceed 1).
 */
export default function UsageMeter({ label, usedText, limitText, ratio, hint, className = '' }) {
  const unlimited = limitText == null
  const level = unlimited ? null : usageLevel(ratio ?? 0)
  const percent = unlimited ? 0 : Math.round(Math.min(1, Math.max(0, ratio ?? 0)) * 100)
  return (
    <div className={`flex flex-col gap-1.5 ${className}`}>
      <div className="flex flex-wrap items-center justify-between gap-x-2 gap-y-1">
        <span className="text-sm text-ink-muted">{label}</span>
        {level?.label && <Badge tone={level.tone}>{level.label}</Badge>}
      </div>
      <p className="text-lg font-bold text-ink tabular-nums">
        {usedText}
        <span className="text-sm font-medium text-ink-muted"> / {unlimited ? 'Không giới hạn' : limitText}</span>
      </p>
      {!unlimited && (
        <div
          className="h-2 overflow-hidden rounded-full bg-app"
          role="progressbar"
          aria-label={label}
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={percent}
        >
          <div className={`h-full rounded-full ${level.bar}`} style={{ width: `${percent}%` }} />
        </div>
      )}
      {hint && <p className="text-xs text-ink-muted">{hint}</p>}
    </div>
  )
}
