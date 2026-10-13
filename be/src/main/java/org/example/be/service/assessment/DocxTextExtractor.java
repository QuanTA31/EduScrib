package org.example.be.service.assessment;

import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFSDT;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the plain text of a .docx so it can be pasted into the question importer. Besides paragraph text it rebuilds
 * Word's automatic list numbers ("Câu 1.", "A.") and flattens tables, because {@code XWPFParagraph.getText()} omits both.
 */
public final class DocxTextExtractor {

    private static final int LEVELS = 9;
    private static final Pattern LEVEL_PLACEHOLDER = Pattern.compile("%(\\d)");
    private static final Pattern BLANK_RUN = Pattern.compile("\n{4,}");

    private DocxTextExtractor() {
    }

    /**
     * Extracts the text of a .docx in document order (paragraphs, tables, content controls) and normalises it.
     *
     * @param content raw bytes of a .docx file
     * @return the cleaned text; empty when the document has no text
     * @throws IOException when the bytes are not a readable OOXML document
     */
    public static String extract(byte[] content) throws IOException {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(content))) {
            List<String> lines = new ArrayList<>();
            Map<BigInteger, int[]> counters = new HashMap<>();
            collect(doc.getBodyElements(), lines, counters);
            return normalize(String.join("\n", lines));
        }
    }

    /**
     * Formats a list counter the way Word does for the given number format. Letters are always upper case so the
     * question parser (which only recognises A-F) can pick them up as choices.
     *
     * @param n      1-based counter value
     * @param numFmt Word number format ("decimal", "upperLetter", "lowerRoman", "bullet"...); null means decimal
     * @return the formatted counter; empty for bullets and "none"
     */
    public static String formatCounter(int n, String numFmt) {
        if (numFmt == null) {
            return String.valueOf(n);
        }
        return switch (numFmt) {
            case "upperLetter", "lowerLetter" -> letters(n);
            case "upperRoman", "lowerRoman" -> roman(n);
            case "bullet", "none" -> "";
            default -> String.valueOf(n);
        };
    }

    /** Walks body elements in order, appending one string per output line (tables are followed by a blank line). */
    private static void collect(List<IBodyElement> elements, List<String> lines, Map<BigInteger, int[]> counters) {
        for (IBodyElement element : elements) {
            if (element instanceof XWPFParagraph paragraph) {
                lines.add(numberPrefix(paragraph, counters) + paragraph.getText());
            } else if (element instanceof XWPFTable table) {
                collectTable(table, lines, counters);
                lines.add("");
            } else if (element instanceof XWPFSDT sdt) {
                lines.add(sdt.getContent().getText());
            }
        }
    }

    /**
     * Appends the rows of a table: a row whose cells are all single-line becomes one tab-separated line, otherwise each
     * non-empty cell line is printed on its own. Nested tables are handled recursively.
     */
    private static void collectTable(XWPFTable table, List<String> lines, Map<BigInteger, int[]> counters) {
        for (XWPFTableRow row : table.getRows()) {
            List<List<String>> cells = new ArrayList<>();
            boolean allSingleLine = true;
            for (XWPFTableCell cell : row.getTableCells()) {
                List<String> cellLines = new ArrayList<>();
                collect(cell.getBodyElements(), cellLines, counters);
                while (!cellLines.isEmpty() && cellLines.get(cellLines.size() - 1).isBlank()) {
                    cellLines.remove(cellLines.size() - 1);
                }
                if (cellLines.size() > 1) {
                    allSingleLine = false;
                }
                cells.add(cellLines);
            }
            if (allSingleLine) {
                List<String> parts = new ArrayList<>();
                for (List<String> cell : cells) {
                    parts.add(cell.isEmpty() ? "" : cell.get(0));
                }
                while (!parts.isEmpty() && parts.get(parts.size() - 1).isBlank()) {
                    parts.remove(parts.size() - 1);
                }
                lines.add(String.join("\t", parts));
            } else {
                for (List<String> cell : cells) {
                    for (String line : cell) {
                        if (!line.isBlank()) {
                            lines.add(line);
                        }
                    }
                }
            }
        }
    }

    /**
     * Builds the automatic list prefix of a paragraph (e.g. "Câu 3. " or "B. ") and advances the counters of its list.
     * Deeper levels restart when a shallower level advances. Bullets and unnumbered paragraphs have no prefix.
     */
    private static String numberPrefix(XWPFParagraph paragraph, Map<BigInteger, int[]> counters) {
        BigInteger numId = paragraph.getNumID();
        String numFmt = paragraph.getNumFmt();
        if (numId == null || "bullet".equals(numFmt) || "none".equals(numFmt)) {
            return "";
        }
        BigInteger lvl = paragraph.getNumIlvl();
        int level = lvl == null ? 0 : Math.max(0, Math.min(LEVELS - 1, lvl.intValue()));
        int[] levelCounters = counters.computeIfAbsent(numId, k -> new int[LEVELS]);
        levelCounters[level]++;
        Arrays.fill(levelCounters, level + 1, LEVELS, 0);
        String levelText = paragraph.getNumLevelText();
        if (levelText == null || levelText.isBlank()) {
            return formatCounter(levelCounters[level], numFmt) + ". ";
        }
        Matcher m = LEVEL_PLACEHOLDER.matcher(levelText);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            int k = Integer.parseInt(m.group(1)) - 1;
            String value;
            if (k == level) {
                value = formatCounter(levelCounters[level], numFmt);
            } else if (k >= 0 && k < LEVELS) {
                value = String.valueOf(levelCounters[k]);
            } else {
                value = "";
            }
            m.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        m.appendTail(out);
        return out + " ";
    }

    /** Converts 1,2,3... to A,B,C...Z,AA,AB... */
    private static String letters(int n) {
        StringBuilder sb = new StringBuilder();
        int v = Math.max(n, 1);
        while (v > 0) {
            v--;
            sb.insert(0, (char) ('A' + v % 26));
            v /= 26;
        }
        return sb.toString();
    }

    /** Converts a positive integer to an upper-case Roman numeral; values above 3999 fall back to digits. */
    private static String roman(int n) {
        if (n <= 0 || n >= 4000) {
            return String.valueOf(n);
        }
        int[] values = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] symbols = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        StringBuilder sb = new StringBuilder();
        int rest = n;
        for (int i = 0; i < values.length; i++) {
            while (rest >= values[i]) {
                sb.append(symbols[i]);
                rest -= values[i];
            }
        }
        return sb.toString();
    }

    /**
     * Cleans extracted text: NFC (Vietnamese diacritics), no-break spaces and vertical tabs/form feeds to plain
     * whitespace, unified line endings, trailing spaces trimmed, and runs of blank lines collapsed to one.
     */
    private static String normalize(String raw) {
        String text = Normalizer.normalize(raw, Normalizer.Form.NFC)
                .replace(' ', ' ')
                .replace('\u000B', '\n')
                .replace('\f', '\n')
                .replace("\r\n", "\n")
                .replace('\r', '\n');
        StringBuilder sb = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            sb.append(line.stripTrailing()).append('\n');
        }
        return BLANK_RUN.matcher(sb).replaceAll("\n\n").strip();
    }
}
