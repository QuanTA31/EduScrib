import { AlertTriangle, Inbox, Loader2 } from 'lucide-react'
import Button from './Button.jsx'
import { errorMessage } from '../../lib/api.js'

export function Spinner({ className = '' }) {
  return <Loader2 className={`size-5 animate-spin text-ink-muted ${className}`} aria-label="Đang tải" />
}

export function Skeleton({ className = '' }) {
  return <div className={`animate-pulse rounded-xl bg-[#eef0f6] ${className}`} />
}

export function SkeletonRows({ rows = 4 }) {
  return (
    <div className="space-y-3 p-5" aria-busy="true" aria-label="Đang tải">
      {Array.from({ length: rows }, (_, i) => (
        <Skeleton key={i} className="h-10" />
      ))}
    </div>
  )
}

export function EmptyState({ icon: Icon = Inbox, title, description, action }) {
  return (
    <div className="flex flex-col items-center gap-3 px-6 py-12 text-center">
      <span className="inline-flex size-12 items-center justify-center rounded-2xl bg-primary-soft text-primary">
        <Icon className="size-6" strokeWidth={1.5} aria-hidden="true" />
      </span>
      <div>
        <p className="font-medium text-ink">{title}</p>
        {description && <p className="mx-auto mt-1 max-w-sm text-sm text-ink-muted">{description}</p>}
      </div>
      {action}
    </div>
  )
}

export function ErrorState({ error, onRetry }) {
  return (
    <div className="flex flex-col items-center gap-3 px-6 py-10 text-center" role="alert">
      <AlertTriangle className="size-6 text-danger" strokeWidth={1.5} aria-hidden="true" />
      <p className="text-sm text-ink">{errorMessage(error, 'Không tải được dữ liệu')}</p>
      {onRetry && (
        <Button variant="secondary" size="sm" onClick={onRetry}>
          Thử lại
        </Button>
      )}
    </div>
  )
}

/** Renders loading skeleton / error / children(data) for a React Query result. */
export function QueryState({ query, skeleton, children }) {
  if (query.isPending) return skeleton ?? <SkeletonRows />
  if (query.isError) {
    return (
      <div className="content-in">
        <ErrorState error={query.error} onRetry={() => query.refetch()} />
      </div>
    )
  }
  // Fades the data in when it replaces the skeleton; display:contents keeps the parent layout intact
  return <div className="content-in">{children(query.data)}</div>
}
