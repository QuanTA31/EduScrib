import { useId } from 'react'

// SVG completion ring: soft iris track, indigo gradient stroke, bold value in the centre.
// `inverted` draws a white ring and text for use on indigo/midnight backgrounds.
export default function RadialProgress({ value = 0, size = 160, stroke = 12, label, caption, inverted = false, className = '' }) {
  const id = `ring-${useId().replace(/[^a-zA-Z0-9]/g, '')}`
  const radius = (size - stroke) / 2
  const circumference = 2 * Math.PI * radius
  const pct = Math.min(100, Math.max(0, Number(value) || 0))
  return (
    <div className={`relative inline-flex items-center justify-center ${className}`} style={{ width: size, height: size }}>
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} className="-rotate-90" role="img" aria-label={`${label ?? pct + '%'}`}>
        <defs>
          <linearGradient id={id} x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stopColor="var(--color-primary)" />
            <stop offset="100%" stopColor="var(--color-primary-light)" />
          </linearGradient>
        </defs>
        <circle cx={size / 2} cy={size / 2} r={radius} fill="none" stroke={inverted ? 'rgb(255 255 255 / 0.2)' : 'var(--color-primary-soft)'} strokeWidth={stroke} />
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke={inverted ? '#fff' : `url(#${id})`}
          strokeWidth={stroke}
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={circumference * (1 - pct / 100)}
        />
      </svg>
      <span className="absolute flex flex-col items-center leading-tight">
        <span className={`font-extrabold tracking-tight ${size < 110 ? 'text-lg' : 'text-[1.75rem]'} ${inverted ? 'text-white' : 'text-ink'}`}>{label ?? `${pct}%`}</span>
        {caption && <span className={`text-xs font-semibold ${inverted ? 'text-white/75' : 'text-primary'}`}>{caption}</span>}
      </span>
    </div>
  )
}
