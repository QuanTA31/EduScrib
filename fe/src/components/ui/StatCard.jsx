const TONES = {
  primary: { text: 'text-primary', tile: 'bg-primary-soft text-primary', bar: 'bg-primary', edge: 'bg-primary' },
  success: { text: 'text-success', tile: 'bg-success/10 text-success', bar: 'bg-success', edge: 'bg-success' },
  warning: { text: 'text-warning', tile: 'bg-accent-soft text-accent-strong', bar: 'bg-warning', edge: 'bg-warning' },
  danger: { text: 'text-danger', tile: 'bg-danger/10 text-danger', bar: 'bg-danger', edge: 'bg-danger' },
  info: { text: 'text-info', tile: 'bg-info/10 text-info', bar: 'bg-info', edge: 'bg-info' },
  accent: { text: 'text-accent-strong', tile: 'bg-accent-soft text-accent-strong', bar: 'bg-accent', edge: 'bg-accent' },
}

// KPI tile: uppercase label + round icon tile, heavy stat counter, optional progress bar and hint.
// `edge` adds the coloured left accent tab used on list pages.
export default function StatCard({ label, value, hint, icon: Icon, tone = 'primary', progress, edge = false, className = '' }) {
  const t = TONES[tone] ?? TONES.primary
  return (
    <div className={`surface relative overflow-hidden rounded-2xl p-5 ${className}`}>
      {edge && <span className={`absolute inset-y-0 left-0 w-1 ${t.edge}`} aria-hidden="true" />}
      <div className="flex items-start justify-between gap-3">
        <p className={`pt-1 text-[11px] font-bold uppercase tracking-[0.06em] ${tone === 'danger' ? 'text-danger' : 'text-ink-muted'}`}>
          {label}
        </p>
        {Icon && (
          <span className={`inline-flex size-10 shrink-0 items-center justify-center rounded-full ${t.tile}`}>
            <Icon className="size-5" strokeWidth={1.75} aria-hidden="true" />
          </span>
        )}
      </div>
      <p className={`mt-2 text-2xl font-extrabold tracking-tight md:text-[1.75rem] md:leading-8 ${tone === 'danger' ? t.text : 'text-ink'}`}>
        {value}
      </p>
      {progress != null && (
        <div className="mt-4 h-1.5 overflow-hidden rounded-full bg-primary-soft" aria-hidden="true">
          <div className={`h-full rounded-full ${t.bar}`} style={{ width: `${Math.min(100, Math.max(0, progress))}%` }} />
        </div>
      )}
      {hint && <p className="mt-2 text-xs text-ink-muted">{hint}</p>}
    </div>
  )
}
