import { useId } from 'react'
import { motion } from 'motion/react'

// Pill tabs on a soft track (Stitch segmented tabs). Scrolls inside itself on narrow screens.
// The white active pill slides between tabs (shared layoutId, unique per Tabs instance).
export default function Tabs({ tabs, value, onChange, className = '' }) {
  const pillId = useId()
  return (
    <div className={`-mx-4 overflow-x-auto px-4 md:mx-0 md:px-0 ${className}`}>
      <div role="tablist" className="inline-flex gap-1 rounded-full bg-[#eef0f6] p-1">
        {tabs.map((tab) => {
          const active = tab.value === value
          return (
            <button
              key={tab.value}
              type="button"
              role="tab"
              aria-selected={active}
              onClick={() => onChange(tab.value)}
              className={`relative inline-flex min-h-11 items-center gap-2 rounded-full px-4 text-sm font-semibold whitespace-nowrap transition-colors md:min-h-10 ${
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
              <span className="relative inline-flex items-center gap-2">
                {tab.icon && <tab.icon className="size-4" strokeWidth={1.75} aria-hidden="true" />}
                {tab.label}
                {tab.count != null && (
                  <span
                    className={`min-w-5 rounded-full px-1.5 text-center text-xs transition-colors ${active ? 'bg-primary text-white' : 'bg-ink/8 text-ink-muted'}`}
                  >
                    {tab.count}
                  </span>
                )}
              </span>
            </button>
          )
        })}
      </div>
    </div>
  )
}
