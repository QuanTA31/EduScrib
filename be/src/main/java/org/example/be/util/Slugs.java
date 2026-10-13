package org.example.be.util;

import java.text.Normalizer;
import java.util.Locale;

public final class Slugs {

    /** Static helper; not instantiable. */
    private Slugs() {
    }

    /** "Nguyễn Thu Hà" -> "nguyen-thu-ha". */
    public static String fromVietnamese(String text) {
        String withoutMarks = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
        String slug = withoutMarks.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        if (slug.length() > 50) {
            slug = slug.substring(0, 50).replaceAll("-$", "");
        }
        return slug.isEmpty() ? "giao-vien" : slug;
    }
}
