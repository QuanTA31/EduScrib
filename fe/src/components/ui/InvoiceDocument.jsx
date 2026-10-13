import { Copy, Download, Share2 } from 'lucide-react'
import { toast } from 'sonner'
import { date, money } from '../../lib/format.js'
import Button from './Button.jsx'

/** Copies text to the clipboard with a toast; falls back to a hint when the clipboard is unavailable. */
function copyText(value) {
  const fail = () => toast.error('Không chép được, hãy nhấn giữ để chọn')
  if (!navigator.clipboard) return fail()
  try {
    return navigator.clipboard.writeText(value).then(() => toast.success('Đã chép'), fail)
  } catch {
    return fail()
  }
}

/** One label/value row of the payee block, with an optional copy button. */
function PayRow({ label, value, copyValue, mono = false }) {
  return (
    <div className="flex items-center justify-between gap-2 border-t border-line/70 py-1.5 first:border-t-0">
      <div className="min-w-0">
        <p className="text-[11px] font-bold uppercase tracking-[0.06em] text-ink-muted">{label}</p>
        <p className={`break-all text-sm font-semibold ${mono ? 'font-mono' : ''}`}>{value}</p>
      </div>
      {copyValue && (
        <Button variant="soft" size="sm" className="min-h-11 shrink-0" aria-label={`Chép ${label.toLowerCase()}`} onClick={() => copyText(copyValue)}>
          <Copy className="size-4" strokeWidth={1.75} /> Chép
        </Button>
      )}
    </div>
  )
}

/** QR code, transfer details (with copy buttons), save-image and share actions for a payable invoice. */
function PayBlock({ invoice, qrAmount, early }) {
  const { payee } = invoice
  const saveQr = async () => {
    try {
      const res = await fetch(invoice.vietQrUrl)
      if (!res.ok) throw new Error('bad status')
      const url = URL.createObjectURL(await res.blob())
      const a = document.createElement('a')
      a.href = url
      a.download = `VietQR-${invoice.invoiceNumber}.png`
      // Attached to the document so older iOS Safari honours the click
      document.body.appendChild(a)
      a.click()
      a.remove()
      URL.revokeObjectURL(url)
    } catch {
      window.open(invoice.vietQrUrl, '_blank')
      toast.info('Nhấn giữ ảnh để lưu')
    }
  }
  const share = () =>
    navigator
      .share({
        title: `Học phí ${invoice.invoiceNumber}`,
        text: `Chuyển khoản ${money(qrAmount)}${payee ? ` tới ${payee.bankShortName} ${payee.accountNumber}` : ''}, nội dung: ${invoice.invoiceNumber}`,
        url: invoice.vietQrUrl,
      })
      .catch((e) => {
        if (e?.name !== 'AbortError') toast.error('Không chia sẻ được')
      })
  return (
    <figure className="order-first flex flex-col items-center gap-2 rounded-md border border-line p-3 md:order-none md:w-64">
      <img
        src={invoice.vietQrUrl}
        alt={`Mã VietQR chuyển khoản ${money(qrAmount)}`}
        className="h-auto w-full max-w-52"
        loading="lazy"
      />
      <div className="w-full">
        {payee && <PayRow label="Ngân hàng" value={payee.bankShortName} />}
        {payee && <PayRow label="Số tài khoản" value={payee.accountNumber} copyValue={payee.accountNumber} mono />}
        {payee && <PayRow label="Chủ tài khoản" value={payee.accountHolderName} />}
        <PayRow label="Số tiền" value={money(qrAmount)} copyValue={String(qrAmount)} />
        <PayRow label="Nội dung CK" value={invoice.invoiceNumber} copyValue={invoice.invoiceNumber} mono />
      </div>
      {early && <p className="text-center text-xs text-success">Giá ưu đãi đến {date(invoice.earlyDiscountUntil)}</p>}
      <div className="flex w-full flex-col gap-2">
        <Button variant="secondary" size="sm" className="min-h-11 w-full" onClick={saveQr}>
          <Download className="size-4" strokeWidth={1.75} /> Lưu ảnh QR
        </Button>
        {typeof navigator !== 'undefined' && navigator.share && (
          <Button variant="secondary" size="sm" className="min-h-11 w-full" onClick={share}>
            <Share2 className="size-4" strokeWidth={1.75} /> Gửi cho bố mẹ
          </Button>
        )}
      </div>
    </figure>
  )
}

// Printable invoice body with line items, totals and the VietQR code (shared by teacher and student views)
export default function InvoiceDocument({ invoice, payable = false }) {
  // Early-payment discount still available: VietQR already carries the discounted amount
  const early = invoice.earlyPayableAmount != null
  const qrAmount = early ? invoice.earlyPayableAmount : invoice.remainingAmount
  return (
    <div className="print-area grid grid-cols-1 gap-5 md:grid-cols-[1fr_auto]">
      <div className="overflow-hidden rounded-md border border-line">
        <table className="w-full text-sm">
          <thead className="bg-app/70">
            <tr>
              <th scope="col" className="px-3 py-2 text-left text-xs font-semibold uppercase tracking-wide text-ink-muted">
                Nội dung
              </th>
              <th scope="col" className="px-3 py-2 text-right text-xs font-semibold uppercase tracking-wide text-ink-muted">
                Thành tiền
              </th>
            </tr>
          </thead>
          <tbody>
            {invoice.lines.map((line) => (
              <tr key={line.id} className="border-t border-line/70">
                <td className="px-3 py-2">
                  <p>{line.description}</p>
                  <p className="text-xs text-ink-muted">
                    {line.quantity} × {money(Math.abs(line.unitAmount))}
                  </p>
                </td>
                <td className={`px-3 py-2 text-right whitespace-nowrap ${line.lineAmount < 0 ? 'text-success' : ''}`}>
                  {money(line.lineAmount)}
                </td>
              </tr>
            ))}
          </tbody>
          <tfoot className="border-t border-line text-sm">
            <tr>
              <td className="px-3 pt-2 text-ink-muted">Tổng cộng</td>
              <td className="px-3 pt-2 text-right whitespace-nowrap">{money(invoice.subtotalAmount)}</td>
            </tr>
            {invoice.discountAmount > 0 && (
              <tr>
                <td className="px-3 text-ink-muted">Giảm trừ</td>
                <td className="px-3 text-right text-success whitespace-nowrap">−{money(invoice.discountAmount)}</td>
              </tr>
            )}
            <tr>
              <td className="px-3 pt-1 font-semibold">Phải đóng</td>
              <td className="px-3 pt-1 text-right font-semibold whitespace-nowrap">{money(invoice.totalAmount)}</td>
            </tr>
            <tr>
              <td className="px-3 text-ink-muted">Đã đóng</td>
              <td className="px-3 text-right whitespace-nowrap">{money(invoice.paidAmount)}</td>
            </tr>
            <tr>
              <td className={`px-3 font-semibold text-danger ${early ? '' : 'pb-3'}`}>Còn lại</td>
              <td className={`px-3 text-right font-semibold whitespace-nowrap text-danger ${early ? '' : 'pb-3'}`}>{money(invoice.remainingAmount)}</td>
            </tr>
            {early && (
              <tr>
                <td className="px-3 pt-1 pb-3 font-semibold text-success">Đóng đủ trước {date(invoice.earlyDiscountUntil)}</td>
                <td className="px-3 pt-1 pb-3 text-right font-semibold whitespace-nowrap text-success">
                  {money(invoice.earlyPayableAmount)}
                  <span className="block text-xs font-medium">ưu đãi −{money(invoice.earlyDiscountAmount)}</span>
                </td>
              </tr>
            )}
          </tfoot>
        </table>
        {invoice.note && <p className="border-t border-line px-3 py-2 text-xs text-ink-muted">Ghi chú: {invoice.note}</p>}
      </div>
      {!invoice.vietQrUrl && invoice.remainingAmount > 0 && invoice.status !== 'DRAFT' && (
        <p className="rounded-md border border-dashed border-line p-3 text-center text-xs text-ink-muted md:w-56">
          Giáo viên chưa thiết lập tài khoản nhận học phí nên chưa có mã VietQR. Vui lòng liên hệ giáo viên để được hướng dẫn chuyển khoản.
        </p>
      )}
      {invoice.vietQrUrl && payable && <PayBlock invoice={invoice} qrAmount={qrAmount} early={early} />}
      {invoice.vietQrUrl && !payable && (
        <figure className="flex flex-col items-center gap-2 rounded-md border border-line p-3 md:w-56">
          <img
            src={invoice.vietQrUrl}
            alt={`Mã VietQR chuyển khoản ${money(qrAmount)}`}
            className="h-auto w-full max-w-52"
            loading="lazy"
          />
          <figcaption className="text-center text-xs text-ink-muted">
            Quét mã để chuyển khoản {money(qrAmount)}
            {early ? ` (giá ưu đãi đến ${date(invoice.earlyDiscountUntil)})` : ''}, nội dung:{' '}
            <span className="font-mono">{invoice.invoiceNumber}</span>
          </figcaption>
        </figure>
      )}
    </div>
  )
}
