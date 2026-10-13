import { useEffect, useRef } from 'react'

const easeInOutCubic = (t) => (t < 0.5 ? 4 * t * t * t : 1 - (-2 * t + 2) ** 3 / 2)
// Only real scroll gestures cut the glide short (typing in a search box or picking a filter must not)
const INTERRUPT_EVENTS = ['wheel', 'touchstart']

/**
 * Keeps its height when the content gets shorter (e.g. a filter now returns no rows) and glides the window up to the
 * new bottom of the page before releasing it, instead of letting the browser clamp the scroll position in one jump.
 * Growing content is never held back. Honours prefers-reduced-motion (releases at once).
 */
export default function SmoothShrink({ children, className = '' }) {
  const outerRef = useRef(null)
  const innerRef = useRef(null)

  useEffect(() => {
    const outer = outerRef.current
    const inner = innerRef.current
    const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)')
    let held = 0
    let frame = 0
    let finish = null

    // The held min-height is always in place before the content shrinks, so the document never collapses on its own
    const hold = (height) => {
      held = height
      outer.style.minHeight = `${height}px`
    }
    const stopGlide = () => {
      cancelAnimationFrame(frame)
      INTERRUPT_EVENTS.forEach((type) => window.removeEventListener(type, interrupt))
      finish = null
    }
    // The user takes over the scroll: release right away rather than fight them
    function interrupt() {
      const done = finish
      stopGlide()
      done?.()
    }
    const glide = (from, to, done) => {
      const duration = Math.min(700, Math.max(350, (from - to) * 0.5))
      const start = performance.now()
      finish = done
      INTERRUPT_EVENTS.forEach((type) => window.addEventListener(type, interrupt, { passive: true }))
      const step = (now) => {
        const t = Math.min(1, (now - start) / duration)
        // 'instant': html has scroll-behavior smooth, which would turn every frame into its own smooth scroll
        window.scrollTo({ top: from + (to - from) * easeInOutCubic(t), behavior: 'instant' })
        if (t < 1) frame = requestAnimationFrame(step)
        else interrupt()
      }
      frame = requestAnimationFrame(step)
    }

    const observer = new ResizeObserver(() => {
      const height = inner.offsetHeight
      stopGlide()
      if (height >= held) return hold(height)
      // Where the window must end up once the extra height is released
      const target = Math.max(0, document.documentElement.scrollHeight - (held - height) - window.innerHeight)
      const from = window.scrollY
      if (reducedMotion.matches || from <= target) return hold(height)
      glide(from, target, () => hold(height))
    })
    observer.observe(inner)
    return () => {
      observer.disconnect()
      stopGlide()
    }
  }, [])

  return (
    <div ref={outerRef} className={className}>
      <div ref={innerRef}>{children}</div>
    </div>
  )
}
