import { useId } from 'react'
import { motion } from 'motion/react'

// Two-to-four option toggle inside forms (e.g. Tăng / Giảm). Radio semantics, 44px touch targets on mobile.
// The white active pill slides between options (shared layoutId, unique per instance).
export default function Segmented({ options, value, onChange, label, block = false, className = '' }) {
  const pillId = useId()
  return (
    <div role="radiogroup" aria-label={label} className={`inline-flex w-full gap-1 rounded-full bg-[#eef0f6] p-1 ${block ? '' : 'sm:w-auto'} ${className}`}>
      {options.map((option) => {
        const active = option.value === value
        return (
          <button
            key={option.value}
            type="button"
            role="radio"
            aria-checked={active}
            onClick={() => onChange(option.value)}
            className={`relative inline-flex min-h-11 flex-1 items-center justify-center rounded-full px-3.5 text-sm font-semibold whitespace-nowrap transition-colors ${block ? 'md:min-h-11' : 'sm:flex-none md:min-h-8'} ${
              active ? 'text-primary' : 'text-ink-muted hover:text-ink'
            }`}
          >
            {active && (
              <motion.span
                layoutId={pillId}
                className="absolute inset-0 rounded-full bg-paper shadow-card"
                transition={{ type: 'spring', stiffness: 500, damping: 40 }}
                aria-hidden="true"
              />
            )}
            {/* z-10: the sliding pill lives inside the active button, so without it the pill paints over the
                label of the button it is travelling across and that label blinks out mid-animation. */}
            <span className="relative z-10 inline-flex items-center gap-1.5">
              {option.icon && <option.icon className="size-4" strokeWidth={1.75} aria-hidden="true" />}
              {option.label}
            </span>
          </button>
        )
      })}
    </div>
  )
}
