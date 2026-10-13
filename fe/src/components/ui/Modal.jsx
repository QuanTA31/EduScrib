import { useEffect, useRef } from 'react'
import { createPortal } from 'react-dom'
import { AnimatePresence, motion } from 'motion/react'
import { X } from 'lucide-react'

const WIDTHS = { sm: 'md:max-w-md', md: 'md:max-w-xl', lg: 'md:max-w-3xl', xl: 'md:max-w-5xl' }

// Open modals, innermost last: Escape only closes the topmost one (e.g. a ConfirmDialog over a detail modal)
const openStack = []

// Centered dialog on desktop, full-width bottom sheet on mobile
export default function Modal({ open, onClose, title, subtitle, size = 'md', footer, children }) {
  // Latest onClose in a ref so the effect below runs only on open/close and keeps the stack order stable
  const closeRef = useRef(onClose)
  useEffect(() => {
    closeRef.current = onClose
  })

  useEffect(() => {
    if (!open) return undefined
    const token = {}
    openStack.push(token)
    const onKey = (event) => event.key === 'Escape' && openStack[openStack.length - 1] === token && closeRef.current?.()
    document.addEventListener('keydown', onKey)
    document.body.style.overflow = 'hidden'
    return () => {
      document.removeEventListener('keydown', onKey)
      openStack.splice(openStack.indexOf(token), 1)
      if (openStack.length === 0) document.body.style.overflow = ''
    }
  }, [open])

  return createPortal(
    <AnimatePresence>
      {open && (
        <div className="fixed inset-0 z-[70] flex items-end justify-center md:items-center md:p-6">
          <motion.div
            className="absolute inset-0 bg-night/45 backdrop-blur-[2px]"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            onClick={onClose}
          />
          <motion.div
            role="dialog"
            aria-modal="true"
            aria-label={title}
            initial={{ opacity: 0, y: 24 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: 24 }}
            transition={{ duration: 0.2 }}
            className={`relative flex max-h-[92dvh] w-full flex-col rounded-t-3xl bg-paper shadow-float md:rounded-3xl ${WIDTHS[size]}`}
          >
            <header className="flex items-start justify-between gap-4 border-b border-line px-5 py-4 md:px-6">
              <div className="min-w-0">
                <h2 className="text-lg font-bold text-ink">{title}</h2>
                {subtitle && <p className="mt-0.5 text-sm text-ink-muted">{subtitle}</p>}
              </div>
              <button
                type="button"
                onClick={onClose}
                className="-m-2 inline-flex size-11 shrink-0 items-center justify-center rounded-full text-ink-muted hover:bg-primary-soft hover:text-ink md:size-9"
                aria-label="Đóng"
              >
                <X className="size-5" strokeWidth={1.5} />
              </button>
            </header>
            <div className="overflow-y-auto px-5 py-4 md:px-6">{children}</div>
            {footer && (
              <footer className="flex flex-col-reverse gap-2 border-t border-line px-5 py-3.5 md:flex-row md:px-6 md:justify-end">{footer}</footer>
            )}
          </motion.div>
        </div>
      )}
    </AnimatePresence>,
    document.body,
  )
}
