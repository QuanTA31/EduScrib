import { useRef } from 'react'
import { motion, useInView } from 'motion/react'

const EASE = [0.22, 1, 0.36, 1]

// "page" for marketing pages, "app" is a lighter preset for dashboards
const PRESETS = {
  page: { y: 24, duration: 0.5 },
  app: { y: 12, duration: 0.3 },
}

const VIEWPORT = { once: true, amount: 0.2 }
// Dashboard blocks can be taller than 5 screens on mobile (long lists): a 20% threshold would never be reached,
// so they reveal as soon as any part enters the viewport.
const APP_VIEWPORT = { once: true, amount: 'some' }

export function Reveal({ as = 'div', variant = 'page', delay = 0, className, children, ...rest }) {
  const Component = motion[as]
  const preset = PRESETS[variant]

  return (
    <Component
      initial={{ opacity: 0, y: preset.y }}
      whileInView={{ opacity: 1, y: 0 }}
      viewport={variant === 'app' ? APP_VIEWPORT : VIEWPORT}
      transition={{ duration: preset.duration, delay, ease: EASE }}
      className={className}
      {...rest}
    >
      {children}
    </Component>
  )
}

// Staggers its RevealItem children as the group scrolls into view. Uses `animate` (not `whileInView`) so items
// mounted later — e.g. after a filter tab or search changes the list — inherit "visible" instead of staying hidden.
export function RevealGroup({ as = 'div', stagger = 0.08, className, children, ...rest }) {
  const Component = motion[as]
  const ref = useRef(null)
  const inView = useInView(ref, VIEWPORT)

  return (
    <Component
      ref={ref}
      initial="hidden"
      animate={inView ? 'visible' : 'hidden'}
      variants={{ visible: { transition: { staggerChildren: stagger } } }}
      className={className}
      {...rest}
    >
      {children}
    </Component>
  )
}

export function RevealItem({ as = 'div', variant = 'page', className, children, ...rest }) {
  const Component = motion[as]
  const preset = PRESETS[variant]

  return (
    <Component
      variants={{
        hidden: { opacity: 0, y: preset.y },
        visible: { opacity: 1, y: 0, transition: { duration: preset.duration, ease: EASE } },
      }}
      className={className}
      {...rest}
    >
      {children}
    </Component>
  )
}
