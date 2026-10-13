import { Link } from 'react-router'

const BASE =
  'inline-flex min-h-11 items-center justify-center gap-2 rounded-full font-semibold whitespace-nowrap transition-colors disabled:cursor-not-allowed disabled:opacity-50'

const VARIANTS = {
  // Primary action: indigo pill with ambient glow
  primary: 'bg-primary text-white shadow-glow hover:bg-primary-hover',
  solid: 'bg-primary text-white shadow-glow hover:bg-primary-hover',
  // Soft lavender pill with indigo label
  soft: 'bg-primary-soft text-primary hover:bg-[#e0e7ff]',
  secondary: 'border border-line bg-paper text-ink hover:border-primary/30 hover:bg-primary-soft/50',
  ghost: 'text-ink-muted hover:bg-primary-soft/60 hover:text-ink',
  // On midnight backgrounds
  light: 'bg-white text-night hover:bg-primary-soft',
  'outline-dark': 'border border-white/25 text-white hover:bg-white/10',
  accent: 'bg-accent text-white hover:bg-accent-strong',
  danger: 'bg-danger text-white hover:bg-danger/90',
  'danger-ghost': 'text-danger hover:bg-danger/10',
}

const SIZES = {
  xs: 'min-h-9 px-3 py-1 text-xs md:min-h-8',
  sm: 'px-4 py-2 text-sm md:min-h-9',
  md: 'px-5 py-2.5 text-sm',
  lg: 'px-7 py-3 text-base',
  icon: 'size-11 md:size-10 p-0',
}

export default function Button({ variant = 'primary', size = 'md', href, to, className = '', children, ...rest }) {
  const classes = `${BASE} ${VARIANTS[variant]} ${SIZES[size]} ${className}`

  if (to) {
    return (
      <Link to={to} className={classes} {...rest}>
        {children}
      </Link>
    )
  }
  if (href) {
    return (
      <a href={href} className={classes} {...rest}>
        {children}
      </a>
    )
  }
  return (
    <button type="button" className={classes} {...rest}>
      {children}
    </button>
  )
}
