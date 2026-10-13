import { date, money } from '../../lib/format.js'

// Printable invoice body with line items, totals and the VietQR code (shared by teacher and student views)
export default function InvoiceDocument({ invoice }) {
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
              <td className="px-3 pt-2 text-right">{money(invoice.subtotalAmount)}</td>
            </tr>
            {invoice.discountAmount > 0 && (
              <tr>
                <td className="px-3 text-ink-muted">Giảm trừ</td>
                <td className="px-3 text-right text-success">−{money(invoice.discountAmount)}</td>
              </tr>
            )}
            <tr>
              <td className="px-3 pt-1 font-semibold">Phải đóng</td>
              <td className="px-3 pt-1 text-right font-semibold">{money(invoice.totalAmount)}</td>
            </tr>
            <tr>
              <td className="px-3 text-ink-muted">Đã đóng</td>
              <td className="px-3 text-right">{money(invoice.paidAmount)}</td>
            </tr>
            <tr>
              <td className={`px-3 font-semibold text-danger ${early ? '' : 'pb-3'}`}>Còn lại</td>
              <td className={`px-3 text-right font-semibold text-danger ${early ? '' : 'pb-3'}`}>{money(invoice.remainingAmount)}</td>
            </tr>
            {early && (
              <tr>
                <td className="px-3 pt-1 pb-3 font-semibold text-success">Đóng đủ trước {date(invoice.earlyDiscountUntil)}</td>
                <td className="px-3 pt-1 pb-3 text-right font-semibold text-success">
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
      {invoice.vietQrUrl && (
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
