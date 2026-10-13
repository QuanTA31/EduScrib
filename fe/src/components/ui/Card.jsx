// Dashboard card: white rounded-2xl surface with hairline border and soft ambient shadow.
// CardHeader shows an icon tile, a sentence-case title and optional actions on the right.
export function Card({ className = '', children, ...rest }) {
  return (
    <section className={`surface rounded-2xl ${className}`} {...rest}>
      {children}
    </section>
  )
}

export function CardHeader({ title, subtitle, icon: Icon, actions, className = '' }) {
  return (
    <header className={`flex flex-wrap items-center justify-between gap-3 px-5 pt-5 pb-3 md:px-6 ${className}`}>
      <div className="flex min-w-0 items-center gap-3">
        {Icon && (
          <span className="inline-flex size-10 shrink-0 items-center justify-center rounded-xl bg-primary-soft text-primary">
            <Icon className="size-5" strokeWidth={1.75} aria-hidden="true" />
          </span>
        )}
        <div className="min-w-0">
          <h2 className="truncate text-base font-bold text-ink md:text-lg">{title}</h2>
          {subtitle && <p className="line-clamp-2 text-xs text-ink-muted md:line-clamp-1 md:text-sm">{subtitle}</p>}
        </div>
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </header>
  )
}

export function CardBody({ className = '', children }) {
  return <div className={`px-5 pt-2 pb-5 md:px-6 md:pb-6 ${className}`}>{children}</div>
}

export function CardFooter({ className = '', children }) {
  return (
    <footer className={`flex flex-wrap items-center justify-end gap-2 border-t border-line px-5 py-3.5 md:px-6 ${className}`}>
      {children}
    </footer>
  )
}
