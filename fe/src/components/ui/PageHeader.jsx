// Page title block: optional breadcrumb line, large bold title, description, actions on the right
export default function PageHeader({ icon: Icon, eyebrow, title, description, actions }) {
  return (
    <div className="mb-6 flex flex-col gap-4 md:mb-8 md:flex-row md:items-end md:justify-between">
      <div className="min-w-0">
        {eyebrow && (
          <p className="mb-1.5 flex items-center gap-1.5 text-xs font-semibold text-primary">
            {Icon && <Icon className="size-3.5" strokeWidth={2} aria-hidden="true" />}
            {eyebrow}
          </p>
        )}
        <h1 className="text-[1.625rem] leading-[2.125rem] font-bold tracking-tight text-ink md:text-[2rem] md:leading-10">{title}</h1>
        {description && <p className="mt-1 text-sm text-ink-muted md:text-base">{description}</p>}
      </div>
      {actions && <div className="flex flex-wrap gap-2 md:shrink-0 md:flex-nowrap md:justify-end">{actions}</div>}
    </div>
  )
}
