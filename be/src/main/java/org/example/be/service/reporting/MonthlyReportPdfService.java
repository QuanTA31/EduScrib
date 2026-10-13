package org.example.be.service.reporting;

import lombok.RequiredArgsConstructor;
import org.example.be.util.PdfKit;
import org.example.be.dto.reporting.ReportingDtos.MonthlyReportResponse;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** A4 PDF of a monthly report (same content as the web view). */
@Service
@RequiredArgsConstructor
public class MonthlyReportPdfService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Map<String, String> ATTENDANCE = Map.of("PRESENT", "Có mặt", "LATE", "Đi trễ",
            "ABSENT_EXCUSED", "Vắng có phép", "ABSENT_UNEXCUSED", "Vắng không phép");
    private static final Map<String, String> INVOICE = Map.of("ISSUED", "Chưa đóng", "PARTIALLY_PAID", "Đóng một phần",
            "PAID", "Đã đóng", "OVERDUE", "Quá hạn");

    private final JsonMapper jsonMapper;

    /**
     * Renders a monthly report PDF from its JSON snapshot: attendance, grades, tests, topic mastery, tuition and
     * teacher comment.
     */
    @SuppressWarnings("unchecked")
    public byte[] render(MonthlyReportResponse report) {
        Map<String, Object> snap = jsonMapper.readValue(report.snapshot(), new TypeReference<LinkedHashMap<String, Object>>() {
        });
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 40, 40, 36, 36);
        try {
            PdfWriter.getInstance(document, out);
            document.addTitle("Báo cáo tháng " + monthLabel(report.month()) + " – " + report.studentName());
            document.open();
            document.add(PdfKit.paragraph("BÁO CÁO HỌC TẬP THÁNG " + monthLabel(report.month()), PdfKit.bold(15, PdfKit.PRIMARY), 4));
            if (report.teacherSlogan() != null && !report.teacherSlogan().isBlank()) {
                document.add(PdfKit.paragraph("“" + report.teacherSlogan().trim() + "”", PdfKit.regular(9, PdfKit.MUTED), 2));
            }
            if (report.teacherPhone() != null && !report.teacherPhone().isBlank()) {
                document.add(PdfKit.paragraph("Liên hệ giáo viên: " + report.teacherPhone().trim(), PdfKit.regular(9, PdfKit.MUTED), 4));
            }
            document.add(PdfKit.paragraph(report.studentName() + " · " + report.className() + " · GV " + report.teacherName(),
                    PdfKit.regular(10, PdfKit.MUTED), 14));

            Map<String, Object> att = (Map<String, Object>) snap.getOrDefault("attendance", Map.of());
            section(document, "Chuyên cần");
            PdfPTable stats = new PdfPTable(5);
            stats.setWidthPercentage(100);
            stat(stats, "Số buổi", att.get("sessions"));
            stat(stats, "Có mặt", att.get("present"));
            stat(stats, "Đi trễ", att.get("late"));
            stat(stats, "Vắng", sum(att.get("absentExcused"), att.get("absentUnexcused")));
            stat(stats, "Chuyên cần", att.get("rate") == null ? "—" : att.get("rate") + "%");
            stats.setSpacingAfter(8);
            document.add(stats);
            List<Map<String, Object>> sessions = (List<Map<String, Object>>) snap.getOrDefault("sessions", List.of());
            if (!sessions.isEmpty()) {
                PdfPTable table = table(new float[]{1.2f, 1.4f, 4}, "Ngày", "Điểm danh", "Nội dung buổi học");
                for (Map<String, Object> s : sessions) {
                    table.addCell(PdfKit.cell(day((String) s.get("date")), PdfKit.regular(9), Element.ALIGN_LEFT));
                    table.addCell(PdfKit.cell(s.get("status") == null ? "Chưa điểm danh" : ATTENDANCE.getOrDefault((String) s.get("status"), "Chưa điểm danh"), PdfKit.regular(9), Element.ALIGN_LEFT));
                    table.addCell(PdfKit.cell((String) s.get("topic"), PdfKit.regular(9), Element.ALIGN_LEFT));
                }
                document.add(table);
            }

            Map<String, Object> grades = (Map<String, Object>) snap.getOrDefault("grades", Map.of());
            List<Map<String, Object>> components = (List<Map<String, Object>>) grades.getOrDefault("components", List.of());
            section(document, "Điểm đã công bố");
            if (components.isEmpty()) {
                document.add(PdfKit.paragraph("Chưa có đầu điểm.", PdfKit.regular(9, PdfKit.MUTED), 6));
            } else {
                PdfPTable table = table(new float[]{4, 1.2f, 1.2f}, "Đầu điểm", "Trọng số", "Điểm");
                for (Map<String, Object> c : components) {
                    table.addCell(PdfKit.cell((String) c.get("name"), PdfKit.regular(9), Element.ALIGN_LEFT));
                    table.addCell(PdfKit.cell(number(c.get("weight")) + "%", PdfKit.regular(9), Element.ALIGN_RIGHT));
                    table.addCell(PdfKit.cell(c.get("average") == null ? "Chưa công bố" : number(c.get("average")),
                            PdfKit.bold(9), Element.ALIGN_RIGHT));
                }
                document.add(table);
                if (grades.get("finalScore") != null) {
                    document.add(PdfKit.paragraph("Điểm tổng: " + number(grades.get("finalScore")), PdfKit.bold(11), 6));
                }
            }

            List<Map<String, Object>> tests = (List<Map<String, Object>>) snap.getOrDefault("tests", List.of());
            if (!tests.isEmpty()) {
                section(document, "Bài kiểm tra trong tháng");
                PdfPTable table = table(new float[]{4, 1.4f, 1.2f}, "Bài", "Ngày", "Điểm /10");
                for (Map<String, Object> t : tests) {
                    table.addCell(PdfKit.cell((String) t.get("title"), PdfKit.regular(9), Element.ALIGN_LEFT));
                    table.addCell(PdfKit.cell(day((String) t.get("date")), PdfKit.regular(9), Element.ALIGN_LEFT));
                    table.addCell(PdfKit.cell(t.get("score10") == null ? "—" : number(t.get("score10")), PdfKit.bold(9), Element.ALIGN_RIGHT));
                }
                document.add(table);
            }

            List<Map<String, Object>> topics = (List<Map<String, Object>>) snap.getOrDefault("topics", List.of());
            if (!topics.isEmpty()) {
                section(document, "Mức độ nắm vững theo phần kiến thức");
                PdfPTable table = table(new float[]{4, 1.2f, 1.4f}, "Phần kiến thức", "Tỉ lệ", "Đánh giá");
                for (Map<String, Object> t : topics) {
                    table.addCell(PdfKit.cell((String) t.get("name"), PdfKit.regular(9), Element.ALIGN_LEFT));
                    table.addCell(PdfKit.cell(t.get("percent") + "%", PdfKit.regular(9), Element.ALIGN_RIGHT));
                    table.addCell(PdfKit.cell((String) t.get("level"), PdfKit.bold(9), Element.ALIGN_LEFT));
                }
                document.add(table);
            }

            List<Map<String, Object>> tuition = (List<Map<String, Object>>) snap.getOrDefault("tuition", List.of());
            if (!tuition.isEmpty()) {
                section(document, "Học phí");
                PdfPTable table = table(new float[]{1.6f, 2.4f, 1.6f, 1.6f, 1.6f}, "Số phiếu", "Kỳ", "Phải đóng", "Còn lại", "Trạng thái");
                for (Map<String, Object> t : tuition) {
                    table.addCell(PdfKit.cell((String) t.get("invoiceNumber"), PdfKit.regular(9), Element.ALIGN_LEFT));
                    table.addCell(PdfKit.cell(day((String) t.get("periodFrom")) + " – " + day((String) t.get("periodTo")), PdfKit.regular(9), Element.ALIGN_LEFT));
                    table.addCell(PdfKit.cell(money(t.get("total")), PdfKit.regular(9), Element.ALIGN_RIGHT));
                    table.addCell(PdfKit.cell(money(t.get("remaining")), PdfKit.regular(9), Element.ALIGN_RIGHT));
                    table.addCell(PdfKit.cell(t.get("status") == null ? "" : INVOICE.getOrDefault((String) t.get("status"), ""), PdfKit.regular(9), Element.ALIGN_LEFT));
                }
                document.add(table);
            }

            section(document, "Nhận xét của giáo viên");
            PdfPTable box = new PdfPTable(1);
            box.setWidthPercentage(100);
            PdfPCell cell = new PdfPCell(new Paragraph(report.teacherComment() == null ? "—" : report.teacherComment(), PdfKit.regular(10)));
            cell.setBorder(Rectangle.NO_BORDER);
            cell.setBackgroundColor(PdfKit.SOFT);
            cell.setPadding(10);
            box.addCell(cell);
            document.add(box);
            document.add(PdfKit.paragraph(" ", PdfKit.regular(6), 0));
            document.add(PdfKit.paragraph("Báo cáo tạo trên EduScrib.", PdfKit.regular(7, PdfKit.MUTED), 0));
        } catch (DocumentException e) {
            throw new IllegalStateException(e);
        } finally {
            document.close();
        }
        return out.toByteArray();
    }

    /**
     * Renders every report as its own PDF and packs them into one zip. Entries are named after the student; drafts get
     * a " (nhap)" suffix and duplicate names get " (2)", " (3)"…
     */
    public byte[] renderZip(List<MonthlyReportResponse> reports) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Set<String> used = new HashSet<>();
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            for (MonthlyReportResponse report : reports) {
                String base = safeName(report.studentName()) + (report.publishedAt() == null ? " (nhap)" : "");
                String name = base + ".pdf";
                for (int n = 2; !used.add(name); n++) {
                    name = base + " (" + n + ").pdf";
                }
                zip.putNextEntry(new ZipEntry(name));
                zip.write(render(report));
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /** File-name-safe version of a student name: forbidden characters become underscores, capped at 100 characters. */
    private static String safeName(String raw) {
        String cleaned = (raw == null ? "" : raw).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (cleaned.isEmpty()) {
            cleaned = "bao-cao";
        }
        return cleaned.length() > 100 ? cleaned.substring(0, 100) : cleaned;
    }

    /** Upper-cased section heading. */
    private static void section(Document document, String title) throws DocumentException {
        Paragraph p = new Paragraph(title.toUpperCase(), PdfKit.bold(9, PdfKit.MUTED));
        p.setSpacingBefore(10);
        p.setSpacingAfter(6);
        document.add(p);
    }

    /** Full-width table with a repeated header row. */
    private static PdfPTable table(float[] widths, String... headers) {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String h : headers) {
            table.addCell(PdfKit.headerCell(h, Element.ALIGN_LEFT));
        }
        table.setSpacingAfter(6);
        return table;
    }

    /** Stat tile with a label and a big value. */
    private static void stat(PdfPTable table, String label, Object value) {
        PdfPCell cell = new PdfPCell();
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setBackgroundColor(PdfKit.SOFT);
        cell.setPadding(8);
        cell.addElement(new Paragraph(label, PdfKit.regular(8, PdfKit.MUTED)));
        cell.addElement(new Paragraph(value == null ? "0" : value.toString(), PdfKit.bold(14)));
        table.addCell(cell);
    }

    /** Sum of two nullable numbers. */
    private static long sum(Object a, Object b) {
        return (a == null ? 0 : ((Number) a).longValue()) + (b == null ? 0 : ((Number) b).longValue());
    }

    /** ISO date string to dd/MM/yyyy. */
    private static String day(String iso) {
        return iso == null ? "" : DAY.format(LocalDate.parse(iso));
    }

    /** Month as MM/yyyy. */
    private static String monthLabel(LocalDate month) {
        return "%02d/%d".formatted(month.getMonthValue(), month.getYear());
    }

    /** Number with comma decimals, or a dash when missing. */
    private static String number(Object value) {
        return value == null ? "—" : new java.math.BigDecimal(value.toString()).stripTrailingZeros().toPlainString().replace('.', ',');
    }

    /** Formats VND as "1.800.000 đ". */
    private static String money(Object value) {
        return value == null ? "" : NumberFormat.getInstance(Locale.forLanguageTag("vi-VN")).format(((Number) value).longValue()) + " đ";
    }
}
