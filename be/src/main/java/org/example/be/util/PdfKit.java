package org.example.be.util;

import org.openpdf.text.Chunk;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.springframework.core.io.ClassPathResource;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/** Shared PDF building blocks: embedded Be Vietnam Pro (Vietnamese glyphs) and the app colours. */
public final class PdfKit {

    public static final Color INK = new Color(0x0F, 0x1A, 0x0A);
    public static final Color MUTED = new Color(0x5A, 0x64, 0x54);
    public static final Color LINE = new Color(0xE2, 0xE7, 0xDC);
    public static final Color PRIMARY = new Color(0x35, 0x50, 0x2A);
    public static final Color SOFT = new Color(0xF1, 0xF4, 0xF6);
    public static final Color DANGER = new Color(0xD6, 0x45, 0x3D);

    private static final BaseFont REGULAR = load("fonts/BeVietnamPro-Regular.ttf");
    private static final BaseFont SEMIBOLD = load("fonts/BeVietnamPro-SemiBold.ttf");

    /** Static helper; not instantiable. */
    private PdfKit() {
    }

    /** Regular Be Vietnam Pro font in the ink colour. */
    public static Font regular(float size) {
        return new Font(REGULAR, size, Font.NORMAL, INK);
    }

    /** Regular Be Vietnam Pro font in the given colour. */
    public static Font regular(float size, Color color) {
        return new Font(REGULAR, size, Font.NORMAL, color);
    }

    /** Semibold Be Vietnam Pro font in the ink colour. */
    public static Font bold(float size) {
        return new Font(SEMIBOLD, size, Font.NORMAL, INK);
    }

    /** Semibold Be Vietnam Pro font in the given colour. */
    public static Font bold(float size, Color color) {
        return new Font(SEMIBOLD, size, Font.NORMAL, color);
    }

    /** Paragraph with spacing after it. */
    public static Paragraph paragraph(String text, Font font, float spacingAfter) {
        Paragraph paragraph = new Paragraph(text, font);
        paragraph.setSpacingAfter(spacingAfter);
        return paragraph;
    }

    /** Table cell with only a bottom rule, like the web tables. */
    public static PdfPCell cell(String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColor(LINE);
        cell.setPaddingTop(6);
        cell.setPaddingBottom(7);
        cell.setHorizontalAlignment(align);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    /** Upper-cased muted table header cell on a soft background. */
    public static PdfPCell headerCell(String text, int align) {
        PdfPCell cell = cell(text.toUpperCase(), bold(8, MUTED), align);
        cell.setBackgroundColor(SOFT);
        cell.setPaddingLeft(6);
        cell.setPaddingRight(6);
        return cell;
    }

    /** Borderless table cell; null text renders empty. */
    public static PdfPCell plain(String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setHorizontalAlignment(align);
        cell.setPaddingBottom(3);
        return cell;
    }

    /** Small muted label chunk (e.g. "Học viên:"). */
    public static Chunk label(String text) {
        return new Chunk(text, regular(9, MUTED));
    }

    /** Loads an embedded Unicode font from the classpath so Vietnamese text renders. */
    private static BaseFont load(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            byte[] bytes = in.readAllBytes();
            return BaseFont.createFont(path.substring(path.lastIndexOf('/') + 1), BaseFont.IDENTITY_H,
                    BaseFont.EMBEDDED, true, bytes, null);
        } catch (IOException e) {
            throw new UncheckedIOException("Missing PDF font " + path, e);
        }
    }
}
