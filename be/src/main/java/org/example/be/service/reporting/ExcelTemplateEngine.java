package org.example.be.service.reporting;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellCopyPolicy;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills teacher-made .xlsx templates (decided 2026-09-30): {@code {{key}}} is replaced by a value; the row that
 * contains {@code {{row.*}}} placeholders is repeated once per record (formulas in it follow the copied rows).
 * A cell holding only one placeholder keeps the value's type (number, date) so Excel formulas keep working.
 */
public final class ExcelTemplateEngine {

    public static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_.]+)\\s*}}");
    private static final int MAX_ROWS_SCANNED = 2000;

    public record Placeholder(String sheet, String cell, String key, int rowIndex) {

        /** Whether this is a repeating-row placeholder ({{row.*}}). */
        public boolean isRow() {
            return key.startsWith("row.");
        }
    }

    public record Problem(String sheet, String cell, String placeholder, String message) {
    }

    /** Displayed values of the top-left block of one sheet; {@code totalRows} counts every row of the sheet. */
    public record SheetGrid(String name, List<List<String>> rows, int totalRows, int totalColumns) {
    }

    /** Static helper; not instantiable. */
    private ExcelTemplateEngine() {
    }

    /** Opens .xlsx bytes; rejects files that are not valid workbooks. */
    public static XSSFWorkbook open(byte[] content) {
        try {
            return new XSSFWorkbook(new ByteArrayInputStream(content));
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException("Tệp không phải Excel .xlsx hợp lệ");
        }
    }

    /** Finds every {{...}} placeholder in text cells of all sheets (bounded number of rows). */
    public static List<Placeholder> scan(XSSFWorkbook workbook) {
        List<Placeholder> found = new ArrayList<>();
        for (Sheet sheet : workbook) {
            for (Row row : sheet) {
                if (row.getRowNum() > MAX_ROWS_SCANNED) {
                    break;
                }
                for (Cell cell : row) {
                    if (cell.getCellType() != CellType.STRING) {
                        continue;
                    }
                    Matcher m = PLACEHOLDER.matcher(cell.getStringCellValue());
                    while (m.find()) {
                        found.add(new Placeholder(sheet.getSheetName(), new CellReference(cell).formatAsString(false),
                                m.group(1), row.getRowNum()));
                    }
                }
            }
        }
        return found;
    }

    /** Unknown keys and more than one repeating row per sheet are errors; no placeholder at all is one too. */
    public static List<Problem> validate(XSSFWorkbook workbook, Set<String> allowedKeys) {
        List<Placeholder> placeholders = scan(workbook);
        List<Problem> problems = new ArrayList<>();
        if (placeholders.isEmpty()) {
            problems.add(new Problem(null, null, null, "Mẫu chưa có ô dữ liệu nào dạng {{...}}"));
        }
        Map<String, Integer> rowBySheet = new HashMap<>();
        for (Placeholder p : placeholders) {
            if (!allowedKeys.contains(p.key())) {
                problems.add(new Problem(p.sheet(), p.cell(), p.key(), "Không có dữ liệu \"" + p.key() + "\" cho loại báo cáo này"));
            }
            if (p.isRow()) {
                Integer existing = rowBySheet.putIfAbsent(p.sheet(), p.rowIndex());
                if (existing != null && existing != p.rowIndex()) {
                    problems.add(new Problem(p.sheet(), p.cell(), p.key(),
                            "Mỗi trang tính chỉ có một dòng lặp {{row.…}} (đã có ở dòng " + (existing + 1) + ")"));
                }
            }
        }
        return problems;
    }

    /**
     * Fills a template: the first {{row.*}} row of each sheet is repeated per data row, then single placeholders are
     * replaced; formulas are recalculated on open.
     */
    public static byte[] fill(byte[] template, Map<String, Object> singles, List<Map<String, Object>> rows) {
        try (XSSFWorkbook workbook = open(template); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles styles = new Styles(workbook);
            for (Sheet sheet : workbook) {
                Integer templateRow = scan(workbook).stream()
                        .filter(p -> p.sheet().equals(sheet.getSheetName()) && p.isRow())
                        .map(Placeholder::rowIndex).findFirst().orElse(null);
                if (templateRow != null) {
                    expandRows((XSSFSheet) sheet, templateRow, rows, singles, styles);
                }
                for (Row row : sheet) {
                    if (templateRow != null && row.getRowNum() >= templateRow && row.getRowNum() < templateRow + Math.max(rows.size(), 1)) {
                        continue;
                    }
                    for (Cell cell : row) {
                        fillCell(cell, singles, styles);
                    }
                }
            }
            workbook.setForceFormulaRecalculation(true);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Reads a filled workbook as text the way Excel shows it (number/date formats applied, formulas evaluated), at most
     * {@code maxRows} × {@code maxColumns} cells per sheet, for an on-screen preview. Hidden sheets are skipped.
     */
    public static List<SheetGrid> grid(byte[] workbookBytes, int maxRows, int maxColumns) {
        try (XSSFWorkbook workbook = open(workbookBytes)) {
            DataFormatter formatter = new DataFormatter(java.util.Locale.forLanguageTag("vi-VN"));
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            List<SheetGrid> sheets = new ArrayList<>();
            for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
                if (workbook.isSheetHidden(s) || workbook.isSheetVeryHidden(s)) {
                    continue;
                }
                Sheet sheet = workbook.getSheetAt(s);
                int lastRow = sheet.getLastRowNum();
                int lastColumn = 0;
                for (Row row : sheet) {
                    lastColumn = Math.max(lastColumn, row.getLastCellNum());
                }
                List<List<String>> rows = new ArrayList<>();
                for (int r = 0; r <= Math.min(lastRow, maxRows - 1); r++) {
                    Row row = sheet.getRow(r);
                    List<String> values = new ArrayList<>();
                    for (int c = 0; c < Math.min(lastColumn, maxColumns); c++) {
                        Cell cell = row == null ? null : row.getCell(c);
                        values.add(cell == null ? "" : cellText(formatter, evaluator, cell));
                    }
                    rows.add(values);
                }
                sheets.add(new SheetGrid(sheet.getSheetName(), rows, lastRow + 1, Math.max(lastColumn, 0)));
            }
            return sheets;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Displayed text of a cell; a formula Excel would compute but POI cannot shows as "(công thức)". */
    private static String cellText(DataFormatter formatter, FormulaEvaluator evaluator, Cell cell) {
        try {
            return formatter.formatCellValue(cell, evaluator);
        } catch (RuntimeException e) {
            return "(công thức)";
        }
    }

    /**
     * Copies the template row (styles, formulas, merges) for every data row, shifting rows below; clears it when there
     * is no data.
     */
    private static void expandRows(XSSFSheet sheet, int templateRow, List<Map<String, Object>> rows,
                                   Map<String, Object> singles, Styles styles) {
        int extra = rows.size() - 1;
        if (extra > 0) {
            if (templateRow < sheet.getLastRowNum()) {
                sheet.shiftRows(templateRow + 1, sheet.getLastRowNum(), extra, true, false);
            }
            CellCopyPolicy policy = new CellCopyPolicy.Builder().cellStyle(true).cellValue(true).cellFormula(true)
                    .rowHeight(true).mergedRegions(true).build();
            for (int i = 1; i <= extra; i++) {
                sheet.copyRows(templateRow, templateRow, templateRow + i, policy);
            }
        }
        if (rows.isEmpty()) {
            Row row = sheet.getRow(templateRow);
            for (Cell cell : row) {
                if (cell.getCellType() == CellType.STRING && PLACEHOLDER.matcher(cell.getStringCellValue()).find()) {
                    cell.setBlank();
                }
            }
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> values = new HashMap<>(singles);
            values.putAll(rows.get(i));
            Row row = sheet.getRow(templateRow + i);
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                fillCell(cell, values, styles);
            }
        }
    }

    /**
     * Replaces placeholders in one cell; a cell that is exactly one placeholder gets a typed value, mixed text gets
     * formatted strings.
     */
    private static void fillCell(Cell cell, Map<String, Object> values, Styles styles) {
        if (cell.getCellType() != CellType.STRING) {
            return;
        }
        String text = cell.getStringCellValue();
        Matcher whole = PLACEHOLDER.matcher(text.trim());
        if (whole.matches()) {
            setTyped(cell, values.get(whole.group(1)), styles);
            return;
        }
        Matcher m = PLACEHOLDER.matcher(text);
        if (!m.find()) {
            return;
        }
        StringBuilder result = new StringBuilder();
        m.reset();
        while (m.find()) {
            m.appendReplacement(result, Matcher.quoteReplacement(display(values.get(m.group(1)))));
        }
        m.appendTail(result);
        cell.setCellValue(result.toString());
    }

    /** Writes a typed value (number, date, date-time or text) and applies a date format when the cell has none. */
    private static void setTyped(Cell cell, Object value, Styles styles) {
        switch (value) {
            case null -> cell.setBlank();
            case Number n -> cell.setCellValue(n instanceof BigDecimal bd ? bd.doubleValue() : n.doubleValue());
            case LocalDate d -> {
                cell.setCellValue(d);
                cell.setCellStyle(styles.dated(cell.getCellStyle(), "dd/mm/yyyy"));
            }
            case LocalDateTime dt -> {
                cell.setCellValue(dt);
                cell.setCellStyle(styles.dated(cell.getCellStyle(), "dd/mm/yyyy hh:mm"));
            }
            default -> cell.setCellValue(value.toString());
        }
    }

    /** Formats a value as Vietnamese text (dd/MM/yyyy dates, comma decimals, dot thousands). */
    private static String display(Object value) {
        return switch (value) {
            case null -> "";
            case LocalDate d -> "%02d/%02d/%d".formatted(d.getDayOfMonth(), d.getMonthValue(), d.getYear());
            case LocalDateTime dt -> "%02d/%02d/%d %02d:%02d".formatted(dt.getDayOfMonth(), dt.getMonthValue(), dt.getYear(),
                    dt.getHour(), dt.getMinute());
            case BigDecimal bd -> bd.stripTrailingZeros().toPlainString().replace('.', ',');
            case Long l -> String.format(java.util.Locale.forLanguageTag("vi-VN"), "%,d", l);
            default -> value.toString();
        };
    }

    /** Date cells keep the template cell's look (font, border, fill) with a date format added once per style. */
    private static final class Styles {
        private final XSSFWorkbook workbook;
        private final DataFormat format;
        private final Map<String, CellStyle> cache = new HashMap<>();

        /** Style helper bound to one workbook. */
        Styles(XSSFWorkbook workbook) {
            this.workbook = workbook;
            this.format = workbook.createDataFormat();
        }

        /** Clone of the base style with a date format, cached; keeps the teacher's own format when set. */
        CellStyle dated(CellStyle base, String pattern) {
            if (base.getDataFormatString() != null && !"General".equals(base.getDataFormatString())) {
                return base; // the teacher chose a format: keep it
            }
            return cache.computeIfAbsent(base.getIndex() + "|" + pattern, key -> {
                CellStyle style = workbook.createCellStyle();
                style.cloneStyleFrom(base);
                style.setDataFormat(format.getFormat(pattern));
                return style;
            });
        }
    }
}
