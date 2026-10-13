import { initials } from '../../lib/format.js'

const TONES = {
  soft: 'bg-primary-soft text-primary',
  solid: 'bg-primary text-white',
  dark: 'bg-white/12 text-white',
}

// Initials avatar (no stock photos)
export default function Avatar({ name, size = 'md', tone = 'soft', className = '' }) {
  const sizes = { sm: 'size-8 text-xs', md: 'size-10 text-sm', lg: 'size-12 text-base', xl: 'size-16 text-lg' }
  return (
    <span
      aria-hidden="true"
      className={`inline-flex shrink-0 items-center justify-center rounded-full font-bold ${TONES[tone]} ${sizes[size]} ${className}`}
    >
      {initials(name)}
    </span>
  )
}
