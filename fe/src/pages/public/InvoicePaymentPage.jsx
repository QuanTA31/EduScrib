import { useParams } from 'react-router'
import { toast } from 'sonner'
import { CalendarClock, CircleCheck, FileX, GraduationCap, UserRound, Zap } from 'lucide-react'
import Logo from '../../components/ui/Logo.jsx'
import Button from '../../components/ui/Button.jsx'
import { StatusBadge } from '../../components/ui/Badge.jsx'
import InvoiceDocument from '../../components/ui/InvoiceDocument.jsx'
import { EmptyState, ErrorState, Skeleton, SkeletonRows } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { usePublicInvoice, usePublicInvoiceCheckout } from '../../features/common/paymentApi.js'
import { errorMessage } from '../../lib/api.js'
import { invoiceBadge } from '../../lib/labels.js'
import { date, money } from '../../lib/format.js'

// Invoice header facts: student, period, due date
function Facts({ invoice }) {
  const facts = [
    { icon: UserRound, label: 'Học viên', value: invoice.studentName },
    { icon: GraduationCap, label: 'Kỳ học phí', value: `${date(invoice.periodStart)} – ${date(invoice.periodEnd)}` },
    { icon: CalendarClock, label: 'Hạn đóng', value: date(invoice.dueDate), danger: invoice.overdue },
  ]
  return (
    <dl className="grid grid-cols-1 gap-3 sm:grid-cols-3">
      {facts.map((f) => (
        <div key={f.label} className="rounded-2xl bg-[#f1f5f9] p-4">
          <dt className="flex items-center gap-2 text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">
            <f.icon className="size-4 text-primary" strokeWidth={1.75} /> {f.label}
          </dt>
          <dd className={`mt-1 font-bold ${f.danger ? 'text-danger' : 'text-ink'}`}>{f.value}</dd>
        </div>
      ))}
    </dl>
  )
}

// Pay block: PayOS button when the teacher accepts online payments; "paid" banner once settled
function PayBlock({ token, invoice }) {
  const checkout = usePublicInvoiceCheckout(token)
  if (invoice.status === 'PAID' || invoice.remainingAmount <= 0) {
    return (
      <div className="flex items-center gap-4 rounded-3xl bg-success/10 p-5">
        <CircleCheck className="size-8 shrink-0 text-success" strokeWidth={1.75} />
        <div>
          <p className="font-bold text-ink">Phiếu đã được thanh toán đủ</p>
          <p className="text-sm text-ink-muted">Cảm ơn bạn! Không cần thanh toán thêm.</p>
        </div>
      </div>
    )
  }
  const amount = invoice.earlyPayableAmount ?? invoice.remainingAmount
  return (
    <div className="flex flex-col gap-3 rounded-3xl bg-primary-soft p-5 sm:flex-row sm:items-center sm:justify-between">
      <div>
        <p className="text-xs font-bold tracking-[0.06em] text-primary uppercase">Số tiền cần đóng</p>
        <p className="text-3xl font-extrabold tracking-tight text-ink">{money(amount)}</p>
        {invoice.earlyPayableAmount != null && (
          <p className="text-xs text-ink-muted">Giá ưu đãi đóng sớm đến {date(invoice.earlyDiscountUntil)}</p>
        )}
      </div>
      {invoice.payosEnabled ? (
        <div className="flex flex-col gap-1.5 sm:items-end">
          <Button
            size="lg"
            className="w-full sm:w-auto"
            disabled={checkout.isPending}
            onClick={() =>
              checkout.mutate(undefined, {
                onSuccess: (r) => window.location.assign(r.checkoutUrl),
                onError: (e) => toast.error(errorMessage(e)),
              })
            }
          >
            <Zap className="size-5" strokeWidth={2} /> {checkout.isPending ? 'Đang mở PayOS…' : 'Thanh toán qua PayOS'}
          </Button>
          <p className="text-xs text-ink-muted">Ghi nhận tự động, có phiếu thu ngay sau khi thanh toán.</p>
        </div>
      ) : (
        <p className="text-sm text-ink-muted">Quét mã VietQR bên dưới để chuyển khoản đúng số tiền và nội dung.</p>
      )}
    </div>
  )
}

/** Public payment page /pay/:token: an invoice the teacher shared, paid through the teacher's PayOS (no login). */
export default function InvoicePaymentPage() {
  const { token } = useParams()
  const invoice = usePublicInvoice(token)
  const notFound = invoice.error?.response?.status === 404
  return (
    <div className="min-h-dvh bg-app">
      <header className="border-b border-line bg-paper">
        <div className="mx-auto flex h-16 max-w-3xl items-center px-4">
          <Logo subtitle="Thanh toán học phí" />
        </div>
      </header>
      <main className="mx-auto max-w-3xl px-4 py-6 md:py-10">
        {invoice.isPending ? (
          <div className="surface flex flex-col gap-4 rounded-3xl p-5 md:p-8" aria-busy="true">
            <Skeleton className="h-8 w-2/3" />
            <Skeleton className="h-5 w-1/2" />
            <SkeletonRows rows={4} />
          </div>
        ) : notFound ? (
          <Reveal className="surface rounded-3xl">
            <EmptyState
              icon={FileX}
              title="Link thanh toán không hợp lệ hoặc phiếu đã huỷ"
              description="Hãy liên hệ giáo viên để nhận link mới."
              action={
                <Button to="/" variant="secondary">
                  Về trang chủ EduScrib
                </Button>
              }
            />
          </Reveal>
        ) : invoice.isError ? (
          <div className="surface rounded-3xl">
            <ErrorState error={invoice.error} onRetry={() => invoice.refetch()} />
          </div>
        ) : (
          <Reveal className="surface flex flex-col gap-5 rounded-3xl p-5 md:p-8">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div className="min-w-0">
                <h1 className="text-2xl font-extrabold tracking-tight text-ink md:text-[2rem]">
                  Phiếu học phí {invoice.data.invoiceNumber}
                </h1>
                <p className="mt-1 text-sm text-ink-muted">
                  {invoice.data.className} · {invoice.data.teacherName}
                </p>
              </div>
              <StatusBadge status={invoiceBadge(invoice.data)} />
            </div>
            <Facts invoice={invoice.data} />
            <PayBlock token={token} invoice={invoice.data} />
            <InvoiceDocument invoice={invoice.data} payable />
          </Reveal>
        )}
      </main>
    </div>
  )
}
