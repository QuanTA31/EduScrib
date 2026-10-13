import { useSearchParams } from 'react-router'
import { AlertTriangle, CircleCheck, CircleX, Clock, Loader2, SearchX } from 'lucide-react'
import Logo from '../../components/ui/Logo.jsx'
import Button from '../../components/ui/Button.jsx'
import { EmptyState, ErrorState, Skeleton } from '../../components/ui/Feedback.jsx'
import { Reveal } from '../../components/ui/Reveal.jsx'
import { useCheckoutStatus } from '../../features/common/paymentApi.js'
import { dateTime, money } from '../../lib/format.js'

// Polling stops after this many refreshes (see useCheckoutStatus)
const MAX_POLLS = 20

// Icon, colours and texts per checkout state; PayOS's own query parameters are ignored except "cancel" for wording
function view(data, cancelled, pollingDone) {
  switch (data.status) {
    case 'PAID':
      return {
        icon: CircleCheck,
        tone: 'bg-success/10 text-success',
        title: 'Thanh toán thành công',
        text: data.paidAt ? `Đã ghi nhận lúc ${dateTime(data.paidAt)}.` : 'Đã ghi nhận thanh toán.',
      }
    case 'NEEDS_REVIEW':
      return {
        icon: AlertTriangle,
        tone: 'bg-accent-soft text-accent-strong',
        title: 'Đã nhận tiền, cần kiểm tra lại',
        text:
          data.purpose === 'SUBSCRIPTION'
            ? 'EduScrib đã nhận khoản thanh toán nhưng cần kiểm tra lại trước khi kích hoạt gói. Bạn sẽ nhận thông báo khi xử lý xong.'
            : 'Giáo viên đã nhận khoản thanh toán nhưng cần kiểm tra lại phiếu. Bạn sẽ nhận thông báo khi xử lý xong.',
      }
    case 'CANCELLED':
    case 'EXPIRED':
      return {
        icon: CircleX,
        tone: 'bg-[#f1f5f9] text-ink-muted',
        title: data.status === 'EXPIRED' ? 'Link thanh toán đã hết hạn' : 'Link thanh toán đã huỷ',
        text: 'Bạn có thể tạo link thanh toán mới từ trang trước.',
      }
    default:
      if (cancelled) {
        return {
          icon: CircleX,
          tone: 'bg-[#f1f5f9] text-ink-muted',
          title: 'Bạn đã huỷ thanh toán',
          text: 'Chưa có khoản tiền nào bị trừ.',
        }
      }
      return pollingDone
        ? {
            icon: Clock,
            tone: 'bg-primary-soft text-primary',
            title: 'Đang chờ ngân hàng xác nhận',
            text: 'Hệ thống sẽ tự cập nhật khi nhận được xác nhận, bạn có thể đóng trang này.',
          }
        : {
            icon: Loader2,
            spin: true,
            tone: 'bg-primary-soft text-primary',
            title: 'Đang chờ ngân hàng xác nhận…',
            text: 'Vui lòng giữ trang này trong giây lát.',
          }
  }
}

/** Return page of PayOS (/payment/result?ref=…): the server reconciles with PayOS, the query string is not trusted. */
export default function PaymentResultPage() {
  const [params] = useSearchParams()
  const ref = params.get('ref')
  const cancelled = params.get('cancel') === 'true'
  const status = useCheckoutStatus(ref)
  const notFound = !ref || status.error?.response?.status === 404
  const data = status.data
  const v = data && view(data, cancelled, status.dataUpdateCount >= MAX_POLLS)
  return (
    <div className="min-h-dvh bg-app">
      <header className="border-b border-line bg-paper">
        <div className="mx-auto flex h-16 max-w-xl items-center px-4">
          <Logo subtitle="Kết quả thanh toán" />
        </div>
      </header>
      <main className="mx-auto max-w-xl px-4 py-8 md:py-14">
        {notFound ? (
          <Reveal className="surface rounded-3xl">
            <EmptyState
              icon={SearchX}
              title="Không tìm thấy giao dịch thanh toán"
              description="Link kết quả không hợp lệ. Kiểm tra lại trạng thái phiếu hoặc gói trong ứng dụng."
              action={<Button to="/">Về trang chủ EduScrib</Button>}
            />
          </Reveal>
        ) : status.isPending ? (
          <div className="surface flex flex-col items-center gap-4 rounded-3xl p-8" aria-busy="true">
            <Skeleton className="size-16 rounded-full" />
            <Skeleton className="h-7 w-2/3" />
            <Skeleton className="h-5 w-1/2" />
          </div>
        ) : status.isError ? (
          <div className="surface rounded-3xl">
            <ErrorState error={status.error} onRetry={() => status.refetch()} />
          </div>
        ) : (
          <Reveal className="surface flex flex-col items-center gap-4 rounded-3xl p-6 text-center md:p-10" aria-live="polite">
            <span className={`inline-flex size-16 items-center justify-center rounded-full ${v.tone}`}>
              <v.icon className={`size-8 ${v.spin ? 'animate-spin' : ''}`} strokeWidth={1.75} aria-hidden="true" />
            </span>
            <div>
              <h1 className="text-2xl font-extrabold tracking-tight text-ink md:text-[1.75rem]">{v.title}</h1>
              <p className="mt-2 text-sm text-ink-muted">{v.text}</p>
            </div>
            <div className="w-full rounded-2xl bg-[#f1f5f9] p-4">
              <p className="text-[11px] font-bold tracking-[0.06em] text-ink-muted uppercase">{data.title}</p>
              <p className="mt-1 text-3xl font-extrabold tracking-tight text-ink">{money(data.amount)}</p>
              {data.amountReceived > 0 && data.amountReceived !== data.amount && (
                <p className="text-xs text-ink-muted">Đã nhận {money(data.amountReceived)}</p>
              )}
            </div>
            <Button to={data.returnPath} size="lg" className="w-full sm:w-auto">
              {data.purpose === 'SUBSCRIPTION' ? 'Về Gói & thanh toán' : 'Về trang học phí'}
            </Button>
          </Reveal>
        )}
      </main>
    </div>
  )
}
