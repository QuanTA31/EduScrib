// Toggle pill for multi-select choices (classes, students, filters)
export default function Chip({ active, onClick, children, className = '' }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={`min-h-11 rounded-full border px-3 text-sm transition-colors md:min-h-9 ${
        active ? 'border-primary bg-primary-soft text-primary' : 'border-line text-ink-muted hover:bg-app'
      } ${className}`}
    >
      {children}
    </button>
  )
}
