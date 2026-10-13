package org.example.be.service.finance;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.config.EduscribProperties;
import org.example.be.util.PdfKit;
import org.example.be.exception.ApiException;
import org.example.be.dto.finance.FinanceDtos.InvoiceLineResponse;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.dto.finance.FinanceDtos.PaymentResponse;
import org.example.be.entity.finance.TeacherBankAccount;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.repository.finance.TeacherBankAccountRepository;
import org.example.be.repository.finance.TuitionInvoiceRepository;
import org.example.be.service.subscription.SubscriptionService;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Invoice and receipt PDFs (a "phiếu thu", not a legal e-invoice). The VietQR image is fetched from img.vietqr.io;
 * when that fails the bank details are printed instead.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoicePdfService {

    public static final String NO_BRANDING_FEATURE = "RECEIPT_WITHOUT_BRANDING";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Map<String, String> METHODS = Map.of("BANK_TRANSFER", "Chuyển khoản", "CASH", "Tiền mặt", "OTHER", "Khác");

    private final TeacherBankAccountRepository bankAccountRepository;
    private final TuitionInvoiceRepository invoiceRepository;
    private final SubscriptionService subscriptionService;
    private final EduscribProperties properties;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    /** Invoice PDF, or a receipt for one payment when {@code paymentId} is given. */
    public byte[] render(InvoiceResponse invoice, Long paymentId) {
        Long teacherId = invoiceRepository.findById(invoice.id()).map(TuitionInvoice::getTeacherId).orElseThrow();
        PaymentResponse payment = paymentId == null ? null : invoice.payments().stream()
                .filter(p -> p.id().equals(paymentId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("khoản thanh toán"));
        boolean branding = !subscriptionService.hasFeature(teacherId, NO_BRANDING_FEATURE);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A5, 32, 32, 32, 32);
        try {
            PdfWriter.getInstance(document, out);
            document.addTitle((payment != null ? "Phiếu thu " + payment.receiptNumber() : "Phiếu học phí " + invoice.invoiceNumber()));
            document.addCreator("EduScrib");
            document.open();
            header(document, invoice, payment);
            info(document, invoice, payment);
            if (payment == null) {
                lines(document, invoice);
                totals(document, invoice);
                paymentBox(document, teacherId, invoice);
            } else {
                receiptBody(document, invoice, payment);
            }
            footer(document, branding);
        } catch (DocumentException e) {
            throw new IllegalStateException("Cannot render PDF", e);
        } finally {
            document.close();
        }
        return out.toByteArray();
    }

    /** Header row: teacher name on the left, document title and number on the right. */
    private void header(Document document, InvoiceResponse invoice, PaymentResponse payment) throws DocumentException {
        PdfPTable table = new PdfPTable(new float[]{3, 2});
        table.setWidthPercentage(100);
        PdfPCell left = new PdfPCell();
        left.setBorder(Rectangle.NO_BORDER);
        left.addElement(new Paragraph(invoice.teacherName(), PdfKit.bold(11, PdfKit.PRIMARY)));
        left.addElement(new Paragraph("Giáo viên / gia sư", PdfKit.regular(8, PdfKit.MUTED)));
        table.addCell(left);
        PdfPCell right = new PdfPCell();
        right.setBorder(Rectangle.NO_BORDER);
        Paragraph title = new Paragraph(payment != null ? "PHIẾU THU" : "PHIẾU HỌC PHÍ", PdfKit.bold(14));
        title.setAlignment(Element.ALIGN_RIGHT);
        Paragraph number = new Paragraph("Số " + (payment != null ? payment.receiptNumber() : invoice.invoiceNumber()),
                PdfKit.regular(9, PdfKit.MUTED));
        number.setAlignment(Element.ALIGN_RIGHT);
        right.addElement(title);
        right.addElement(number);
        table.addCell(right);
        table.setSpacingAfter(14);
        document.add(table);
    }

    /** Student, class and period rows; payment date/method for a receipt, due date for an invoice. */
    private void info(Document document, InvoiceResponse invoice, PaymentResponse payment) throws DocumentException {
        PdfPTable table = new PdfPTable(new float[]{1.2f, 3});
        table.setWidthPercentage(100);
        row(table, "Học viên", invoice.studentName());
        row(table, "Lớp", invoice.className());
        row(table, "Kỳ học phí", DAY.format(invoice.periodStart()) + " – " + DAY.format(invoice.periodEnd()));
        if (payment != null) {
            row(table, "Ngày thu", DAY_TIME.format(payment.paidAt().atZone(properties.zoneId())));
            row(table, "Hình thức", METHODS.getOrDefault(payment.paymentMethod().name(), payment.paymentMethod().name())
                    + (payment.transactionReference() != null ? " · " + payment.transactionReference() : ""));
            row(table, "Theo phiếu", invoice.invoiceNumber());
        } else if (invoice.dueDate() != null) {
            row(table, "Hạn đóng", DAY.format(invoice.dueDate()));
        }
        table.setSpacingAfter(12);
        document.add(table);
    }

    /** Two-cell label/value row. */
    private static void row(PdfPTable table, String label, String value) {
        table.addCell(PdfKit.plain(label, PdfKit.regular(9, PdfKit.MUTED), Element.ALIGN_LEFT));
        table.addCell(PdfKit.plain(value, PdfKit.bold(9), Element.ALIGN_LEFT));
    }

    /** Invoice lines table (description, quantity, unit price, amount). */
    private void lines(Document document, InvoiceResponse invoice) throws DocumentException {
        PdfPTable table = new PdfPTable(new float[]{4, 1, 2, 2});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        table.addCell(PdfKit.headerCell("Nội dung", Element.ALIGN_LEFT));
        table.addCell(PdfKit.headerCell("SL", Element.ALIGN_RIGHT));
        table.addCell(PdfKit.headerCell("Đơn giá", Element.ALIGN_RIGHT));
        table.addCell(PdfKit.headerCell("Thành tiền", Element.ALIGN_RIGHT));
        for (InvoiceLineResponse line : invoice.lines()) {
            table.addCell(pad(PdfKit.cell(line.description(), PdfKit.regular(9), Element.ALIGN_LEFT)));
            table.addCell(pad(PdfKit.cell(String.valueOf(line.quantity()), PdfKit.regular(9), Element.ALIGN_RIGHT)));
            table.addCell(pad(PdfKit.cell(money(Math.abs(line.unitAmount())), PdfKit.regular(9), Element.ALIGN_RIGHT)));
            table.addCell(pad(PdfKit.cell(money(line.lineAmount()), PdfKit.regular(9), Element.ALIGN_RIGHT)));
        }
        table.setSpacingAfter(8);
        document.add(table);
    }

    /** Totals block (subtotal, discount, payable, paid, remaining), note and a VOID stamp when cancelled. */
    private void totals(Document document, InvoiceResponse invoice) throws DocumentException {
        PdfPTable table = new PdfPTable(new float[]{3, 2});
        table.setWidthPercentage(60);
        table.setHorizontalAlignment(Element.ALIGN_RIGHT);
        total(table, "Tổng cộng", money(invoice.subtotalAmount()), false);
        if (invoice.discountAmount() > 0) {
            total(table, "Giảm trừ", "−" + money(invoice.discountAmount()), false);
        }
        total(table, "Phải đóng", money(invoice.totalAmount()), true);
        total(table, "Đã đóng", money(invoice.paidAmount()), false);
        if (invoice.status() != TuitionInvoice.Status.VOID) {
            PdfPCell label = PdfKit.plain("Còn lại", PdfKit.bold(10, PdfKit.DANGER), Element.ALIGN_LEFT);
            PdfPCell value = PdfKit.plain(money(invoice.remainingAmount()), PdfKit.bold(10, PdfKit.DANGER), Element.ALIGN_RIGHT);
            table.addCell(label);
            table.addCell(value);
        }
        table.setSpacingAfter(10);
        document.add(table);
        if (invoice.earlyPayableAmount() != null && invoice.earlyDiscountUntil() != null) {
            document.add(PdfKit.paragraph("Ưu đãi đóng sớm: chỉ cần đóng " + money(invoice.earlyPayableAmount())
                    + " nếu thanh toán đủ trước hết ngày " + DAY.format(invoice.earlyDiscountUntil()) + ".",
                    PdfKit.bold(9, PdfKit.PRIMARY), 6));
        }
        if (invoice.note() != null && !invoice.note().isBlank()) {
            document.add(PdfKit.paragraph("Ghi chú: " + invoice.note(), PdfKit.regular(8, PdfKit.MUTED), 8));
        }
        if (invoice.status() == TuitionInvoice.Status.VOID) {
            document.add(PdfKit.paragraph("PHIẾU ĐÃ HUỶ", PdfKit.bold(12, PdfKit.DANGER), 8));
        }
    }

    /** One totals row; {@code strong} renders it bold. */
    private static void total(PdfPTable table, String label, String value, boolean strong) {
        table.addCell(PdfKit.plain(label, strong ? PdfKit.bold(10) : PdfKit.regular(9, PdfKit.MUTED), Element.ALIGN_LEFT));
        table.addCell(PdfKit.plain(value, strong ? PdfKit.bold(10) : PdfKit.regular(9), Element.ALIGN_RIGHT));
    }

    /** VietQR image + transfer details, only while something is left to pay. */
    private void paymentBox(Document document, Long teacherId, InvoiceResponse invoice) throws DocumentException {
        if (invoice.remainingAmount() <= 0 || invoice.status() == TuitionInvoice.Status.DRAFT) {
            return;
        }
        TeacherBankAccount account = bankAccountRepository.findFirstByTeacherIdAndDeletedAtIsNullOrderByDefaultAccountDescCreatedAtAsc(teacherId)
                .orElse(null);
        if (account == null) {
            return;
        }
        PdfPTable box = new PdfPTable(new float[]{1.3f, 2});
        box.setWidthPercentage(100);
        PdfPCell qrCell = new PdfPCell();
        qrCell.setBorder(Rectangle.NO_BORDER);
        byte[] qr = invoice.vietQrUrl() == null ? null : fetch(invoice.vietQrUrl());
        if (qr != null) {
            try {
                Image image = Image.getInstance(qr);
                image.scaleToFit(120, 140);
                qrCell.addElement(image);
            } catch (Exception e) {
                log.debug("QR image unreadable: {}", e.getMessage());
            }
        }
        box.addCell(qrCell);
        PdfPCell details = new PdfPCell();
        details.setBorder(Rectangle.NO_BORDER);
        details.setPaddingLeft(8);
        details.addElement(new Paragraph("Chuyển khoản", PdfKit.bold(10)));
        details.addElement(detail("Ngân hàng", account.getBankShortName()));
        details.addElement(detail("Số tài khoản", account.getAccountNumber()));
        details.addElement(detail("Chủ tài khoản", account.getAccountHolderName()));
        details.addElement(detail("Số tiền", money(invoice.remainingAmount())));
        details.addElement(detail("Nội dung", invoice.invoiceNumber()));
        box.addCell(details);
        box.setSpacingBefore(6);
        document.add(box);
    }

    /** Inline "label: value" paragraph. */
    private static Paragraph detail(String label, String value) {
        Paragraph paragraph = new Paragraph();
        paragraph.add(PdfKit.label(label + ": "));
        paragraph.add(new Phrase(value, PdfKit.bold(9)));
        return paragraph;
    }

    /** Receipt body: amount received, payment note and the invoice balance. */
    private void receiptBody(Document document, InvoiceResponse invoice, PaymentResponse payment) throws DocumentException {
        PdfPTable box = new PdfPTable(1);
        box.setWidthPercentage(100);
        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(PdfKit.SOFT);
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(12);
        cell.addElement(new Paragraph("Đã nhận số tiền", PdfKit.regular(9, PdfKit.MUTED)));
        cell.addElement(new Paragraph(money(payment.amount()), PdfKit.bold(18, PdfKit.PRIMARY)));
        if (payment.note() != null && !payment.note().isBlank()) {
            cell.addElement(new Paragraph(payment.note(), PdfKit.regular(9, PdfKit.MUTED)));
        }
        box.addCell(cell);
        box.setSpacingAfter(12);
        document.add(box);
        PdfPTable summary = new PdfPTable(new float[]{3, 2});
        summary.setWidthPercentage(70);
        summary.setHorizontalAlignment(Element.ALIGN_LEFT);
        total(summary, "Học phí phải đóng", money(invoice.totalAmount()), false);
        total(summary, "Tổng đã đóng", money(invoice.paidAmount()), false);
        total(summary, "Còn lại", money(invoice.remainingAmount()), true);
        document.add(summary);
    }

    /** Footer stating the document is not an e-invoice; adds the EduScrib line when branding applies. */
    private void footer(Document document, boolean branding) throws DocumentException {
        Paragraph note = new Paragraph("Phiếu do giáo viên lập trên EduScrib, không phải hoá đơn điện tử. In lúc "
                + DAY_TIME.format(Instant.now().atZone(properties.zoneId())) + ".", PdfKit.regular(7, PdfKit.MUTED));
        note.setSpacingBefore(18);
        document.add(note);
        if (branding) {
            document.add(new Paragraph("Tạo bởi EduScrib — quản lý lớp, lịch học và học phí cho giáo viên",
                    PdfKit.regular(7, PdfKit.PRIMARY)));
        }
    }

    /** Downloads the VietQR image; null on any failure so the PDF still renders without it. */
    private byte[] fetch(String url) {
        try {
            HttpResponse<byte[]> response = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(4)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            return response.statusCode() == 200 ? response.body() : null;
        } catch (Exception e) {
            log.info("VietQR image not available for PDF: {}", e.getMessage());
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return null;
        }
    }

    /** Adds horizontal padding to a table cell. */
    private static PdfPCell pad(PdfPCell cell) {
        cell.setPaddingLeft(6);
        cell.setPaddingRight(6);
        return cell;
    }

    /** Formats VND as "1.800.000 đ". */
    private static String money(long amount) {
        return NumberFormat.getInstance(Locale.forLanguageTag("vi-VN")).format(amount) + " đ";
    }
}
