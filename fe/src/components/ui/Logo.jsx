import { Link } from 'react-router'

// Indigo tile with a mortarboard mark + wordmark. `tone="dark"` for midnight backgrounds.
export function LogoMark({ className = 'size-9' }) {
  return (
    <svg viewBox="0 0 32 32" className={`shrink-0 ${className}`} aria-hidden="true">
      <rect width="32" height="32" rx="9" fill="#4F46E5" />
      <path d="M16 8.5 27 13l-11 4.5L5 13z" fill="#fff" />
      <path d="M10 15.6v4.6c0 1.6 2.7 3.3 6 3.3s6-1.7 6-3.3v-4.6" fill="none" stroke="#fff" strokeWidth="2" strokeLinecap="round" />
      <path d="M26 13.5v5" stroke="#fff" strokeWidth="1.8" strokeLinecap="round" />
    </svg>
  )
}

export default function Logo({ tone = 'light', to = '/', subtitle, className = '' }) {
  const dark = tone === 'dark'
  return (
    <Link to={to} className={`inline-flex min-h-11 items-center gap-2.5 ${className}`} aria-label="EduScrib — trang chủ">
      <LogoMark className={subtitle ? 'size-10' : 'size-8'} />
      <span className="leading-tight">
        <span className={`block text-lg font-bold tracking-tight ${dark ? 'text-white' : 'text-ink'}`}>EduScrib</span>
        {subtitle && (
          <span className={`block text-[11px] font-bold uppercase tracking-[0.08em] ${dark ? 'text-white/55' : 'text-ink-muted'}`}>
            {subtitle}
          </span>
        )}
      </span>
    </Link>
  )
}
