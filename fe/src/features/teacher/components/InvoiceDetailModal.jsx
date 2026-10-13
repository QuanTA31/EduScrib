import { useState } from 'react'
import { toast } from 'sonner'
import { FileDown, Link, MessageSquareText, Plus, Printer, QrCode, Trash2 } from 'lucide-react'
import Modal from '../../../components/ui/Modal.jsx'
import ConfirmDialog from '../../../components/ui/ConfirmDialog.jsx'
import Button from '../../../components/ui/Button.jsx'
import { StatusBadge } from '../../../components/ui/Badge.jsx'
import { Field, Input, Select, Textarea } from '../../../components/ui/Field.jsx'
import { SkeletonRows } from '../../../components/ui/Feedback.jsx'
import {
  useDeleteDraft,
  useInvoice,
  useInvoicePaymentLink,
  useIssueInvoice,
  useRecordPayment,
  useUpdateDraft,
  useVoidInvoice,
  useVoidPayment,
} from '../api.js'
import { errorMessage } from '../../../lib/api.js'
import { invoiceBadge, MANUAL_PAYMENT_METHODS, PAYMENT_METHOD } from '../../../lib/labels.js'
import { date, dateTime, FEE_MODEL_LABELS, money } from '../../../lib/format.js'
import InvoiceDocument from '../../../components/ui/InvoiceDocument.jsx'
import { downloadFile } from '../../../lib/download.js'
import { invoiceMessage } from '../invoiceMessage.js'

const pdf = (url) => downloadFile(url, { open: true }).catch((e) => toast.error(e.message))

function DraftEditor({ invoice, onDone }) {
  const [lines, setLines] = useState(
    // Keep each line's id so the server keeps its links (session adjustment, discounts) when the draft is saved
    invoice.lines.map(({ id, lineType, description, quantity, unitAmount }) => ({
      id,
      lineType,
      description,
      quantity,
      unitAmount: Math.abs(unitAmount),
    })),
  )
  const [note, setNote] = useState(invoice.note ?? '')
  const update = useUpdateDraft()
  const total = lines.reduce(
    (sum, l) => sum + (l.lineType === 'DISCOUNT' ? -1 : 1) * Number(l.quantity || 0) * Number(l.unitAmount || 0),
    0,
  )
  const set = (i, key, value) => setLines((prev) => prev.map((l, j) => (j === i ? { ...l, [key]: value } : l)))

  return (
    <div className="flex flex-col gap-3">
      {lines.map((line, i) => (
        <div key={i} className="grid grid-cols-2 gap-2 rounded-md bg-app/70 p-3 md:grid-cols-[1.2fr_2fr_0.7fr_1fr_auto]">
          <Select aria-label="Loại dòng" value={line.lineType} onChange={(e) => set(i, 'lineType', e.target.value)}>
            <option value="SESSION_FEE">Học phí buổi</option>
            <option value="MONTHLY_FEE">Học phí tháng</option>
            <option value="PACKAGE_FEE">Gói buổi</option>
            <option value="SESSION_ADJUSTMENT">Thêm / bớt buổi</option>
            <option value="SURCHARGE">Tăng học phí</option>
            <option value="DISCOUNT">Giảm trừ</option>
            <option value="OTHER">Khác</option>
          </Select>
          <Input aria-label="Nội dung" value={line.description} onChange={(e) => set(i, 'description', e.target.value)} />
          <Input aria-label="Số lượng" type="number" value={line.quantity} onChange={(e) => set(i, 'quantity', e.target.value)} />
          <Input
            aria-label="Đơn giá"
            type="number"
            step="1000"
            value={line.unitAmount}
            onChange={(e) => set(i, 'unitAmount', e.target.value)}
          />
          <Button
            variant="danger-ghost"
            size="icon"
            aria-label="Xoá dòng"
            onClick={() => setLines((prev) => prev.filter((_, j) => j !== i))}
          >
            <Trash2 className="size-4" strokeWidth={1.5} />
          </Button>
        </div>
      ))}
      <Button
        variant="secondary"
        size="sm"
        className="self-start"
        onClick={() =>
          setLines((prev) => [...prev, { id: null, lineType: 'OTHER', description: 'Khoản khác', quantity: 1, unitAmount: 0 }])
        }
      >
        <Plus className="size-4" strokeWidth={1.5} /> Thêm dòng
      </Button>
      <Field label="Ghi chú trên phiếu">
        {(id) => <Textarea id={id} rows={2} value={note} onChange={(e) => setNote(e.target.value)} />}
      </Field>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm">
          Tổng mới: <span className="font-semibold">{money(Math.max(0, total))}</span>
        </p>
        <div className="flex gap-2">
          <Button variant="secondary" size="sm" onClick={onDone}>
            Huỷ sửa
          </Button>
          <Button
            variant="solid"
            size="sm"
            disabled={update.isPending || !lines.length}
            onClick={() =>
              update.mutate(
                {
                  id: invoice.id,
                  note,
                  lines: lines.map((l) => ({ ...l, quantity: Number(l.quantity), unitAmount: Number(l.unitAmount) })),
                },
                { onSuccess: () => (toast.success('Đã lưu phiếu nháp'), onDone()), onError: (e) => toast.error(errorMessage(e)) },
              )
            }
          >
            Lưu phiếu nháp
          </Button>
        </div>
      </div>
    </div>
  )
}

function PaymentForm({ invoice }) {
  // Early-payment price when still available; paying it in full closes the invoice with the discount line
  const [amount, setAmount] = useState(invoice.earlyPayableAmount ?? invoice.remainingAmount)
  const [method, setMethod] = useState('BANK_TRANSFER')
  const [reference, setReference] = useState('')
  // "Today" in Vietnam time, matching the +07:00 offset sent to the server
  const [today] = useState(() => new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' }).format(new Date()))
  const [paidOn, setPaidOn] = useState(today)
  const record = useRecordPayment()
  // Today = let the server stamp the current time; an earlier day = start of that day in Vietnam time
  const paidAt = !paidOn || paidOn === today ? null : `${paidOn}T00:00:00+07:00`
  return (
    <div className="grid grid-cols-1 gap-3 rounded-md border border-line p-3 sm:grid-cols-2 sm:items-start">
      <Field
        label="Số tiền thu"
        hint={invoice.earlyPayableAmount != null ? `Giá ưu đãi đóng sớm đến ${date(invoice.earlyDiscountUntil)}` : undefined}
      >
        {(id) => <Input id={id} type="number" step="1000" value={amount} onChange={(e) => setAmount(e.target.value)} />}
      </Field>
      <Field label="Ngày thu" hint="Ngày nhận tiền thực tế">
        {(id) => <Input id={id} type="date" max={today} value={paidOn} onChange={(e) => setPaidOn(e.target.value)} />}
      </Field>
      <Field label="Hình thức">
        {(id) => (
          <Select id={id} value={method} onChange={(e) => setMethod(e.target.value)}>
            {Object.entries(MANUAL_PAYMENT_METHODS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </Select>
        )}
      </Field>
      <Field label="Mã giao dịch / ghi chú">
        {(id) => <Input id={id} value={reference} onChange={(e) => setReference(e.target.value)} />}
      </Field>
      <Button
        variant="solid"
        className="sm:col-span-2 sm:justify-self-end"
        disabled={record.isPending || !Number(amount) || paidOn > today}
        onClick={() =>
          record.mutate(
            { id: invoice.id, amount: Number(amount), paidAt, paymentMethod: method, transactionReference: reference || null },
            { onSuccess: () => toast.success('Đã ghi nhận thanh toán và tạo phiếu thu'), onError: (e) => toast.error(errorMessage(e)) },
          )
        }
      >
        Ghi nhận
      </Button>
    </div>
  )
}

// Public PayOS payment page link (/pay/:token) to send to whoever pays the invoice (works without an account)
function PaymentLinkRow({ invoice }) {
  const link = useInvoicePaymentLink()
  const [url, setUrl] = useState(null)
  const copy = () =>
    link.mutate(invoice.id, {
      onSuccess: (r) =>
        navigator.clipboard
          ? navigator.clipboard.writeText(r.url).then(
              () => toast.success('Đã sao chép link thanh toán'),
              () => setUrl(r.url),
            )
          : setUrl(r.url),
      onError: (e) => toast.error(errorMessage(e)),
    })
  return (
    <div className="flex flex-col gap-2 rounded-2xl bg-[#f1f5f9] p-3 sm:flex-row sm:items-center sm:justify-between">
      <p className="text-sm text-ink-muted">Gửi link để phụ huynh/học viên thanh toán qua PayOS — phiếu tự ghi nhận khi nhận tiền.</p>
      {url ? (
        <Input aria-label="Link thanh toán" readOnly value={url} onFocus={(e) => e.target.select()} className="sm:max-w-xs" />
      ) : (
        <Button variant="secondary" size="sm" onClick={copy} disabled={link.isPending}>
          <Link className="size-4" strokeWidth={1.5} /> Sao chép link thanh toán
        </Button>
      )}
    </div>
  )
}

export default function InvoiceDetailModal({ invoiceId, onClose }) {
  // Remount per invoice so the "editing" state never leaks between invoices
  return <InvoiceDialog key={invoiceId ?? 'none'} invoiceId={invoiceId} onClose={onClose} />
}

// Optional reason (≤ 500 characters) asked in the void dialogs
function ReasonField({ value, onChange }) {
  return (
    <Field label="Lý do huỷ (tuỳ chọn)">
      {(id) => <Textarea id={id} rows={2} maxLength={500} value={value} onChange={(e) => onChange(e.target.value)} />}
    </Field>
  )
}

function InvoiceDialog({ invoiceId, onClose }) {
  const query = useInvoice(invoiceId)
  const invoice = query.data
  const [editing, setEditing] = useState(false)
  // Open confirmation: { kind: 'delete' | 'void' } or { kind: 'payment', payment }
  const [confirm, setConfirm] = useState(null)
  const [reason, setReason] = useState('')
  // Message shown in a read-only box when the clipboard is not available
  const [message, setMessage] = useState(null)
  const issue = useIssueInvoice()
  const remove = useDeleteDraft()
  const voidInvoice = useVoidInvoice()
  const voidPayment = useVoidPayment()

  const act = (mutation, args, successMessage, close) =>
    mutation.mutate(args, {
      onSuccess: () => {
        toast.success(successMessage)
        setConfirm(null)
        if (close) onClose()
      },
      onError: (e) => toast.error(errorMessage(e)),
    })

  const ask = (next) => {
    setReason('')
    setConfirm(next)
  }
  const trimmedReason = reason.trim() || null

  const issueMessage = (inv) =>
    inv.studentHasAccount
      ? 'Đã phát hành phiếu và gửi thông báo cho học viên'
      : 'Đã phát hành phiếu. Học viên không có tài khoản — bấm "Sao chép tin nhắn" để gửi cho phụ huynh'

  // Copies the ready-made tuition message; falls back to a selectable box when the clipboard is unavailable
  const copyMessage = () => {
    const text = invoiceMessage(invoice)
    const warnNoBank = () =>
      !invoice.payee && toast.warning('Chưa có tài khoản ngân hàng — thêm ở Cài đặt để tin nhắn có số tài khoản và mã QR')
    if (!navigator.clipboard) {
      setMessage(text)
      warnNoBank()
      return
    }
    navigator.clipboard.writeText(text).then(
      () => {
        toast.success('Đã sao chép tin nhắn học phí')
        warnNoBank()
      },
      () => {
        setMessage(text)
        warnNoBank()
      },
    )
  }

  const canMessage = invoice && ['ISSUED', 'PARTIALLY_PAID'].includes(invoice.status) && invoice.remainingAmount > 0
  const pendingPayment = confirm?.kind === 'payment' ? confirm.payment : null

  return (
    <>
      <Modal
        open={!!invoiceId}
        onClose={onClose}
        size="lg"
        title={invoice ? `Phiếu ${invoice.invoiceNumber}` : 'Phiếu học phí'}
        subtitle={invoice ? `${invoice.studentName} · ${invoice.className}` : undefined}
        footer={
          invoice && (
            // Own wrapper so the extra actions wrap on desktop instead of overflowing the modal
            <div className="flex w-full flex-col-reverse gap-2 md:flex-row md:flex-wrap md:justify-end">
              {invoice.status === 'DRAFT' && (
                <>
                  <Button variant="danger-ghost" className="md:mr-auto" onClick={() => ask({ kind: 'delete' })}>
                    Xoá nháp
                  </Button>
                  {!editing && (
                    <Button variant="secondary" onClick={() => setEditing(true)}>
                      Sửa phiếu
                    </Button>
                  )}
                  <Button variant="solid" disabled={issue.isPending} onClick={() => act(issue, invoice.id, issueMessage(invoice))}>
                    Phát hành
                  </Button>
                </>
              )}
              {['ISSUED', 'PARTIALLY_PAID'].includes(invoice.status) && invoice.payments.length === 0 && (
                <Button variant="danger-ghost" className="md:mr-auto" onClick={() => ask({ kind: 'void' })}>
                  Huỷ phiếu
                </Button>
              )}
              {canMessage && (
                <Button variant="soft" onClick={copyMessage}>
                  <MessageSquareText className="size-4" strokeWidth={1.5} /> Sao chép tin nhắn
                </Button>
              )}
              {canMessage && invoice.vietQrUrl && (
                <Button variant="secondary" href={invoice.vietQrUrl} target="_blank" rel="noopener noreferrer">
                  <QrCode className="size-4" strokeWidth={1.5} /> Mở ảnh QR
                </Button>
              )}
              {invoice.status !== 'DRAFT' && invoice.status !== 'VOID' && (
                <>
                  <Button variant="secondary" onClick={() => window.print()}>
                    <Printer className="size-4" strokeWidth={1.5} /> In
                  </Button>
                  <Button variant="secondary" onClick={() => pdf(`/teacher/invoices/${invoice.id}/pdf`)}>
                    <FileDown className="size-4" strokeWidth={1.5} /> Tải PDF
                  </Button>
                </>
              )}
            </div>
          )
        }
      >
        {!invoice ? (
          <SkeletonRows rows={5} />
        ) : (
          <div className="flex flex-col gap-5">
            <div className="grid grid-cols-2 gap-3 text-sm md:grid-cols-4">
              <div>
                <p className="text-xs text-ink-muted">Trạng thái</p>
                <StatusBadge status={invoiceBadge(invoice)} />
              </div>
              <div>
                <p className="text-xs text-ink-muted">Kỳ học phí</p>
                <p>
                  {date(invoice.periodStart)} – {date(invoice.periodEnd)}
                </p>
              </div>
              <div>
                <p className="text-xs text-ink-muted">Cách tính</p>
                <p>{FEE_MODEL_LABELS[invoice.feeModel]}</p>
              </div>
              <div>
                <p className="text-xs text-ink-muted">Hạn đóng</p>
                <p className={invoice.overdue ? 'font-medium text-danger' : ''}>{date(invoice.dueDate)}</p>
              </div>
            </div>

            {message && (
              <Field label="Tin nhắn học phí" hint="Chọn toàn bộ, sao chép rồi gửi cho phụ huynh/học viên.">
                {(id) => <Textarea id={id} rows={8} readOnly value={message} onFocus={(e) => e.target.select()} />}
              </Field>
            )}

            {editing ? <DraftEditor invoice={invoice} onDone={() => setEditing(false)} /> : <InvoiceDocument invoice={invoice} />}

            {['ISSUED', 'PARTIALLY_PAID'].includes(invoice.status) && (
              <div>
                <p className="mb-2 text-sm font-semibold uppercase tracking-wide text-ink-muted">Ghi nhận thanh toán</p>
                <div className="flex flex-col gap-3">
                  {invoice.payosEnabled && <PaymentLinkRow invoice={invoice} />}
                  <PaymentForm key={invoice.remainingAmount} invoice={invoice} />
                </div>
              </div>
            )}

            {invoice.payments.length > 0 && (
              <div>
                <p className="mb-2 text-sm font-semibold uppercase tracking-wide text-ink-muted">Đã thanh toán</p>
                <ul className="divide-y divide-line rounded-md border border-line text-sm">
                  {invoice.payments.map((p) => (
                    <li key={p.id} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5">
                      <div>
                        <p className="font-medium">{money(p.amount)}</p>
                        <p className="text-xs text-ink-muted">
                          {dateTime(p.paidAt)} · {PAYMENT_METHOD[p.paymentMethod]}
                          {p.receiptNumber ? ` · Phiếu thu ${p.receiptNumber}` : ''}
                        </p>
                      </div>
                      <div className="flex gap-1">
                        <Button variant="ghost" size="xs" onClick={() => pdf(`/teacher/invoices/${invoice.id}/payments/${p.id}/receipt`)}>
                          <FileDown className="size-3.5" strokeWidth={1.5} /> Phiếu thu PDF
                        </Button>
                        <Button variant="danger-ghost" size="xs" onClick={() => ask({ kind: 'payment', payment: p })}>
                          Huỷ khoản thu
                        </Button>
                      </div>
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </div>
        )}
      </Modal>
      {invoice && (
        <>
          <ConfirmDialog
            open={confirm?.kind === 'delete'}
            onClose={() => setConfirm(null)}
            title="Xoá phiếu nháp?"
            description={`Xoá phiếu nháp ${invoice.invoiceNumber}? Không thể hoàn tác.`}
            confirmLabel="Xoá nháp"
            pending={remove.isPending}
            onConfirm={() => act(remove, invoice.id, 'Đã xoá phiếu nháp', true)}
          />
          <ConfirmDialog
            open={confirm?.kind === 'void'}
            onClose={() => setConfirm(null)}
            title="Huỷ phiếu học phí?"
            description={`Phiếu ${invoice.invoiceNumber} (${money(invoice.totalAmount)}) sẽ chuyển sang "Đã huỷ" và không thể thu tiền nữa.`}
            confirmLabel="Huỷ phiếu"
            pending={voidInvoice.isPending}
            onConfirm={() => act(voidInvoice, { id: invoice.id, reason: trimmedReason }, 'Đã huỷ phiếu')}
          >
            <ReasonField value={reason} onChange={setReason} />
          </ConfirmDialog>
          <ConfirmDialog
            open={!!pendingPayment}
            onClose={() => setConfirm(null)}
            title="Huỷ khoản thu?"
            description={
              pendingPayment &&
              `Huỷ khoản thu ${money(pendingPayment.amount)} ngày ${dateTime(pendingPayment.paidAt)}? Số tiền còn phải đóng của phiếu sẽ tăng lại.`
            }
            confirmLabel="Huỷ khoản thu"
            pending={voidPayment.isPending}
            onConfirm={() =>
              act(voidPayment, { invoiceId: invoice.id, paymentId: pendingPayment.id, reason: trimmedReason }, 'Đã huỷ khoản thanh toán')
            }
          >
            <ReasonField value={reason} onChange={setReason} />
          </ConfirmDialog>
        </>
      )}
    </>
  )
}
