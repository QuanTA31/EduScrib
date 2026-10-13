// Pastel pill chips: low-saturation fill + high-contrast text (DESIGN.md "Tags, Badges & Chips")
const TONES = {
  neutral: 'bg-[#f1f5f9] text-ink-muted',
  success: 'bg-[#ecfdf5] text-success',
  warning: 'bg-accent-soft text-accent-strong',
  danger: 'bg-[#fef2f2] text-danger',
  info: 'bg-[#e0f2fe] text-info',
  primary: 'bg-primary-soft text-primary-hover',
  accent: 'bg-accent-soft text-accent-strong',
}

export default function Badge({ tone = 'neutral', className = '', children }) {
  return (
    <span
      className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-xs font-bold whitespace-nowrap ${TONES[tone] ?? TONES.neutral} ${className}`}
    >
      {children}
    </span>
  )
}

export function StatusBadge({ status }) {
  if (!status) return null
  return <Badge tone={status.tone}>{status.label}</Badge>
}
