import { useId, useState } from 'react'
import { Eye, EyeOff, Lock } from 'lucide-react'

const CONTROL =
  'w-full rounded-xl border border-line bg-paper px-3.5 py-3 text-base text-ink placeholder:text-[#94a3b8] transition-colors focus:border-primary focus:outline-none focus:ring-4 focus:ring-primary/10 disabled:bg-app md:text-sm'

// Label + control + hint/error. `children` receives the generated id so labels stay linked.
export function Field({ label, hint, error, required, className = '', children }) {
  const id = useId()
  return (
    <div className={`flex flex-col gap-1.5 ${className}`}>
      {label && (
        <label htmlFor={id} className="text-sm font-semibold text-ink">
          {label}
          {required && <span className="text-danger"> *</span>}
        </label>
      )}
      {children(id)}
      {error ? (
        <p className="text-xs text-danger" role="alert">
          {error}
        </p>
      ) : (
        hint && <p className="text-xs text-ink-muted">{hint}</p>
      )}
    </div>
  )
}

// Optional leading icon (lucide component) inside the field
export function Input({ className = '', icon: Icon, ...rest }) {
  if (!Icon) return <input className={`${CONTROL} ${className}`} {...rest} />
  return (
    <div className="relative">
      <Icon className="pointer-events-none absolute top-1/2 left-3.5 size-[18px] -translate-y-1/2 text-[#94a3b8]" strokeWidth={1.75} aria-hidden="true" />
      <input className={`${CONTROL} pl-11 ${className}`} {...rest} />
    </div>
  )
}

// Password field with lock icon and show/hide toggle
export function PasswordInput({ className = '', ...rest }) {
  const [visible, setVisible] = useState(false)
  const Toggle = visible ? EyeOff : Eye
  return (
    <div className="relative">
      <Lock className="pointer-events-none absolute top-1/2 left-3.5 size-[18px] -translate-y-1/2 text-[#94a3b8]" strokeWidth={1.75} aria-hidden="true" />
      <input type={visible ? 'text' : 'password'} className={`${CONTROL} pr-12 pl-11 ${className}`} {...rest} />
      <button
        type="button"
        onClick={() => setVisible((v) => !v)}
        className="absolute top-1/2 right-1 inline-flex size-11 -translate-y-1/2 items-center justify-center rounded-full text-ink-muted hover:text-ink"
        aria-label={visible ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
      >
        <Toggle className="size-[18px]" strokeWidth={1.75} />
      </button>
    </div>
  )
}

const STRENGTH = [
  { label: 'Quá ngắn', bar: 'bg-danger', text: 'text-danger' },
  { label: 'Yếu', bar: 'bg-danger', text: 'text-danger' },
  { label: 'Trung bình', bar: 'bg-warning', text: 'text-warning' },
  { label: 'Khá mạnh', bar: 'bg-success', text: 'text-success' },
  { label: 'Rất an toàn', bar: 'bg-success', text: 'text-success' },
]

// 4-segment strength meter (length, mixed case, digits, symbols)
export function PasswordStrength({ value = '' }) {
  if (!value) return null
  let score = value.length >= 8 ? 1 : 0
  if (score) {
    if (/[a-z]/.test(value) && /[A-Z]/.test(value)) score++
    if (/\d/.test(value)) score++
    if (/[^A-Za-z0-9]/.test(value) || value.length >= 14) score++
  }
  const level = STRENGTH[score]
  return (
    <div className="flex flex-col gap-1.5" aria-live="polite">
      <div className="grid grid-cols-4 gap-1.5" aria-hidden="true">
        {[1, 2, 3, 4].map((i) => (
          <span key={i} className={`h-1.5 rounded-full ${i <= Math.max(score, 1) ? level.bar : 'bg-line'}`} />
        ))}
      </div>
      <p className={`text-xs font-semibold ${level.text}`}>Độ mạnh: {level.label}</p>
    </div>
  )
}

export function Textarea({ className = '', rows = 3, ...rest }) {
  return <textarea rows={rows} className={`${CONTROL} ${className}`} {...rest} />
}

export function Select({ className = '', children, ...rest }) {
  return (
    <select className={`${CONTROL} pr-8 ${className}`} {...rest}>
      {children}
    </select>
  )
}

export function Checkbox({ label, description, className = '', ...rest }) {
  const id = useId()
  return (
    <label htmlFor={id} className={`flex min-h-11 cursor-pointer items-start gap-3 py-1 md:min-h-0 ${className}`}>
      <input id={id} type="checkbox" className="mt-0.5 size-[18px] shrink-0 rounded accent-primary" {...rest} />
      <span className="text-sm">
        <span className="text-ink">{label}</span>
        {description && <span className="block text-xs text-ink-muted">{description}</span>}
      </span>
    </label>
  )
}
