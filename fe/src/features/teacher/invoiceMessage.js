import { date, money } from '../../lib/format.js'

/**
 * Ready-to-send tuition message for an issued invoice, which the teacher pastes into any outside channel
 * (chat app, SMS…) for parents of students without an account. Optional lines (early price, due date, bank account,
 * QR link) are left out when the invoice has no such data.
 */
export function invoiceMessage(invoice) {
  const { payee } = invoice
  return [
    `Thông báo học phí – ${invoice.className}`,
    `Học viên: ${invoice.studentName}`,
    `Kỳ: ${date(invoice.periodStart)} – ${date(invoice.periodEnd)}`,
    `Số tiền cần đóng: ${money(invoice.remainingAmount)}`,
    invoice.earlyPayableAmount != null && `Đóng trước ${date(invoice.earlyDiscountUntil)}: ${money(invoice.earlyPayableAmount)}`,
    invoice.dueDate && `Hạn đóng: ${date(invoice.dueDate)}`,
    payee && `Chuyển khoản: ${payee.bankShortName} – STK ${payee.accountNumber} – ${payee.accountHolderName}`,
    `Nội dung chuyển khoản: ${invoice.invoiceNumber}`,
    invoice.vietQrUrl && `Mã QR: ${invoice.vietQrUrl}`,
    invoice.teacherName,
  ]
    .filter(Boolean)
    .join('\n')
}
