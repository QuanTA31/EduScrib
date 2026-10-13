import { useState } from 'react'
import { BellRing, CalendarClock, CircleCheck, CreditCard, FileDown, GraduationCap, QrCode, Receipt, Wallet, Zap } from 'lucide-react'
import { toast } from 'sonner'
import PageHeader from '../../components/ui/PageHeader.jsx'
import { StatusBadge } from '../../components/ui/Badge.jsx'
import { Card, CardBody, CardHeader } from '../../components/ui/Card.jsx'
import Modal from '../../components/ui/Modal.jsx'
import Button from '../../components/ui/Button.jsx'
import StatCard from '../../components/ui/StatCard.jsx'
import InvoiceDocument from '../../components/ui/InvoiceDocument.jsx'
import { EmptyState, QueryState } from '../../components/ui/Feedback.jsx'
import { Reveal, RevealGroup, RevealItem } from '../../components/ui/Reveal.jsx'
import NoClassState from '../../features/student/components/NoClassState.jsx'
import {
  useInvoicePayosCheckout,
  useStudentClasses,
  useStudentInvoices,   useStudentPackages,
  useStudentTuitionSummary,
} from '../../features/student/api.js'
import { errorMessage } from '../../lib/api.js'
import { invoiceBadge } from '../../lib/labels.js'
import { date, dateTime, money, periodLabel } from '../../lib/format.js'
import { downloadFile } from '../../lib/download.js'

const pdf = (url, params) => downloadFile(url, { open: true, params }).catch((e) => toast.error(e.message))

/** Opens PayOS's checkout page for the invoice; the payment is recorded automatically when PayOS confirms it. */
function PayosButton({ invoiceId, variant = 'primary', size = 'md', className = '' }) {
  const checkout = useInvoicePayosCheckout()
  return (
    <Button
      variant={variant}
      size={size}
      className={className}
      disabled={checkout.isPending}
      onClick={() =>
        checkout.mutate(invoiceId, {
          onSuccess: (r) => window.location.assign(r.checkoutUrl),
          onError: (e) => toast.error(errorMessage(e)),
        })
      }
    >
      <Zap className="size-5" strokeWidth={2} /> {checkout.isPending ? 'Đang mở PayOS…' : 'Thanh toán qua PayOS'}
    </Button>
  )
}

/** Remaining sessions of prepaid-package classes (hidden when the student has none). */
function PackageBalances() {
  const packages = useStudentPackages()
  if (!packages.data?.length) return null
  return (
    <RevealGroup className="mb-5 grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-3">
      {packages.data.map((p) => {
        const low = p.remainingSessions <= 2
        return (
          <RevealItem key={p.classId} variant="app">
            <div className="surface rounded-2xl p-5 ">
              <p className="text-xs font-semibold uppercase tracking-wide text-ink-muted">Gói buổi · {p.teacherName}</p>
              <p className="mt-1 font-medium">{p.className}</p>
              <p
                className={`mt-3 text-2xl font-bold ${p.remainingSessions <= 0 ? 'text-danger' : low ? 'text-accent-strong' : 'text-primary'}`}
              >
                {p.remainingSessions < 0 ? `Nợ ${-p.remainingSessions} buổi` : `Còn ${p.remainingSessions} buổi`}
              </p>
              <p className="mt-1 text-xs text-ink-muted">
                Đã mua {p.purchasedSessions} · đã học {p.usedSessions}
                {p.adjustedSessions !== 0 && ` · điều chỉnh ${p.adjustedSessions > 0 ? '+' : ''}${p.adjustedSessions}`}
              </p>
            </div>
          </RevealItem>
        )
      })}
    </RevealGroup>
  )
}

/** Totals across all teachers: billed, paid (with progress) and still owed. */
function TuitionSummary() {
  const summary = useStudentTuitionSummary()
  const d = summary.data
  if (!d || d.invoiceCount === 0) return null
  return (
    <RevealGroup className="mb-5 grid grid-cols-1 gap-4 sm:grid-cols-3">
      <RevealItem variant="app" className="h-full">
        <StatCard
          className="h-full"
          label="Tổng học phí"
          value={money(d.totalBilled)}
          icon={Receipt}
          hint={`${d.invoiceCount} phiếu đã phát hành`}
        />
      </RevealItem>
      <RevealItem variant="app" className="h-full">
        <StatCard
          className="h-full"
          label="Đã đóng"
          value={money(d.totalPaid)}
          icon={Wallet}
          tone="success"
          progress={d.paidPercent}
          hint={`Hoàn thành ${d.paidPercent}% · ${d.paidInvoiceCount} phiếu`}
        />
      </RevealItem>
      <RevealItem variant="app" className="h-full">
        <StatCard
          className="h-full"
          label="Còn phải đóng"
          value={money(d.totalRemaining)}
          icon={BellRing}
          tone={d.overdueInvoiceCount ? 'danger' : 'warning'}
          hint={d.overdueInvoiceCount ? `${d.overdueInvoiceCount} phiếu quá hạn` : 'Không có phiếu quá hạn'}
        />
      </RevealItem>
    </RevealGroup>
  )
}

export default function StudentTuitionPage() {
  const invoices = useStudentInvoices()
  const [selected, setSelected] = useState(null)
  const noClass = useStudentClasses().data?.length === 0
  return (
    <>
      <PageHeader
        icon={CreditCard}
        eyebrow="Cổng học viên"
        title="Học phí & VietQR"
        description="Phiếu học phí của tất cả lớp. Quét mã VietQR để chuyển khoản đúng số tiền và nội dung."
      />
      <TuitionSummary />
      <PackageBalances />
      <QueryState query={invoices}>
        {(list) => {
          const unpaid = list.filter((i) => i.remainingAmount > 0 && i.status !== 'DRAFT')
          const history = list.filter((i) => !unpaid.includes(i))
          return list.length === 0 ? (
            noClass ? (
              <NoClassState framed />
            ) : (
              <Card>
                <EmptyState icon={CreditCard} title="Chưa có phiếu học phí" description="Khi thầy cô phát hành phiếu, phiếu sẽ hiện ở đây." />
              </Card>
            )
          ) : (
            <div className="grid grid-cols-1 gap-6 xl:grid-cols-[minmax(0,1fr)_minmax(0,1.1fr)]">
              <div className="flex flex-col gap-4">
                {unpaid.length === 0 ? (
                  <Reveal variant="app" className="surface flex items-center gap-4 rounded-3xl p-5">
                    <span className="inline-flex size-12 shrink-0 items-center justify-center rounded-2xl bg-success/10 text-success">
                      <CircleCheck className="size-6" strokeWidth={1.75} />
                    </span>
                    <div>
                      <p className="font-bold text-ink">Bạn đã đóng đủ học phí</p>
                      <p className="text-sm text-ink-muted">Không có phiếu nào cần thanh toán.</p>
                    </div>
                  </Reveal>
                ) : (
                  unpaid.map((i) => (
                    <Reveal
                      key={i.id}
                      variant="app"
                      className="relative overflow-hidden rounded-[28px] bg-gradient-to-br from-primary via-[#5b4ef0] to-[#7c3aed] p-5 text-white shadow-glow md:p-6"
                    >
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <p className="text-xs font-bold tracking-[0.08em] text-white/70 uppercase">Phiếu học phí</p>
                          <p className="mt-1 text-lg font-extrabold">Kỳ {periodLabel(i.periodStart, i.periodEnd)}</p>
                        </div>
                        <div className="flex shrink-0 flex-col items-end gap-3">
                          <span
                            className={`rounded-full px-3 py-1 text-xs font-bold ${i.overdue ? 'bg-white text-danger' : 'bg-white/15 text-white'}`}
                          >
                            {i.overdue ? 'Quá hạn' : 'Chưa thanh toán'}
                          </span>
                          {i.vietQrUrl && (
                            <button
                              type="button"
                              onClick={() => setSelected(i)}
                              aria-label="Xem mã VietQR phóng to"
                              className="rounded-2xl bg-white p-1.5 shadow-float transition-transform hover:scale-[1.03] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white"
                            >
                              <img
                                src={i.vietQrUrl}
                                alt={`Mã VietQR chuyển khoản ${money(i.earlyPayableAmount ?? i.remainingAmount)}`}
                                className="size-28 object-contain md:size-32"
                                loading="lazy"
                              />
                            </button>
                          )}
                        </div>
                      </div>
                      <p className="mt-5 text-xs text-white/75">Số tiền cần đóng</p>
                      <p className="text-4xl font-extrabold tracking-tight">{money(i.remainingAmount)}</p>
                      {i.earlyPayableAmount != null && (
                        <p className="mt-1 text-sm text-white/85">
                          Đóng trước {date(i.earlyDiscountUntil)}: <strong className="whitespace-nowrap text-white">{money(i.earlyPayableAmount)}</strong>{' '}
                          (ưu đãi −{money(i.earlyDiscountAmount)})
                        </p>
                      )}
                      <div className="mt-4 flex flex-col gap-1.5 text-sm text-white/80">
                        <p className="flex items-center gap-2">
                          <CalendarClock className="size-4" strokeWidth={2} /> Hạn đóng:{' '}
                          <strong className="text-white">{date(i.dueDate)}</strong>
                        </p>
                        <p className="flex items-center gap-2">
                          <GraduationCap className="size-4" strokeWidth={2} /> {i.className} · {i.teacherName}
                        </p>
                      </div>
                      {i.payosEnabled ? (
                        <>
                          <PayosButton invoiceId={i.id} variant="light" size="lg" className="mt-6 w-full" />
                          <Button variant="outline-dark" className="mt-2 w-full" onClick={() => setSelected(i)}>
                            <QrCode className="size-5" strokeWidth={2} /> Chuyển khoản bằng VietQR
                          </Button>
                          <p className="mt-2 text-center text-xs text-white/75">Thanh toán qua PayOS được ghi nhận tự động.</p>
                        </>
                      ) : (
                        <Button variant="light" size="lg" className="mt-6 w-full" onClick={() => setSelected(i)}>
                          <QrCode className="size-5" strokeWidth={2} /> Mở mã VietQR chuyển khoản
                        </Button>
                      )}
                    </Reveal>
                  ))
                )}
              </div>

              <Reveal variant="app">
                <Card>
                  <CardHeader icon={Receipt} title="Lịch sử phiếu học phí" subtitle={`${history.length} phiếu`} />
                  <CardBody>
                    {history.length === 0 ? (
                      <p className="py-4 text-center text-sm text-ink-muted">Chưa có phiếu nào đã thanh toán.</p>
                    ) : (
                      <ul className="flex flex-col gap-3">
                        {history.map((i) => (
                          <li key={i.id}>
                            <button
                              type="button"
                              onClick={() => setSelected(i)}
                              className="flex w-full items-center gap-3 rounded-2xl bg-[#f1f5f9] p-4 text-left hover:bg-primary-soft/60"
                            >
                              <span className="inline-flex size-11 shrink-0 items-center justify-center rounded-xl bg-paper text-primary">
                                <Receipt className="size-5" strokeWidth={1.75} />
                              </span>
                              <span className="min-w-0 flex-1">
                                <span className="block truncate font-bold text-ink">{i.className}</span>
                                <span className="block text-xs break-words text-ink-muted">
                                  Kỳ {periodLabel(i.periodStart, i.periodEnd)}
                                </span>
                              </span>
                              <span className="flex shrink-0 flex-col items-end gap-1">
                                <span className="font-bold text-ink">{money(i.totalAmount)}</span>
                                <StatusBadge status={invoiceBadge(i)} />
                              </span>
                            </button>
                          </li>
                        ))}
                      </ul>
                    )}
                  </CardBody>
                </Card>
              </Reveal>
            </div>
          )
        }}
      </QueryState>
      <Modal
        open={!!selected}
        onClose={() => setSelected(null)}
        size="lg"
        title={selected ? `Phiếu ${selected.invoiceNumber}` : ''}
        subtitle={selected ? `${selected.className} · ${selected.teacherName}` : ''}
        footer={
          <>
            <Button variant="secondary" onClick={() => window.print()}>
              In phiếu
            </Button>
            {selected && (
              <Button variant="secondary" onClick={() => pdf(`/student/invoices/${selected.id}/pdf`)}>
                <FileDown className="size-4" strokeWidth={1.5} /> Tải PDF
              </Button>
            )}
            {selected?.payosEnabled && <PayosButton invoiceId={selected.id} />}
          </>
        }
      >
        {selected?.payosEnabled && (
          <p className="mb-4 rounded-2xl bg-primary-soft p-3 text-sm text-primary">
            Bấm "Thanh toán qua PayOS" để trả online — phiếu được ghi nhận tự động. Hoặc quét mã VietQR bên dưới để chuyển khoản tay.
          </p>
        )}
        {selected && <InvoiceDocument invoice={selected} payable />}
        {selected?.payments?.length > 0 && (
          <ul className="mt-4 divide-y divide-line rounded-md border border-line text-sm">
            {selected.payments.map((p) => (
              <li key={p.id} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2">
                <span>
                  Đã đóng {money(p.amount)} · {dateTime(p.paidAt)}
                  {p.receiptNumber && <span className="text-xs text-ink-muted"> · phiếu thu {p.receiptNumber}</span>}
                </span>
                <Button variant="ghost" size="xs" onClick={() => pdf(`/student/invoices/${selected.id}/pdf`, { paymentId: p.id })}>
                  <FileDown className="size-3.5" strokeWidth={1.5} /> Phiếu thu
                </Button>
              </li>
            ))}
          </ul>
        )}
      </Modal>
    </>
  )
}
