package org.example.be.service.grading;

import org.example.be.entity.grading.GradeComponent.PeriodType;
import org.example.be.exception.ApiException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;

/**
 * Grading periods of grade components ("kỳ chấm điểm"): the single place that normalizes a period from an anchor date
 * and renders its Vietnamese label, shared by the grade book and the GRADES Excel report.
 */
public final class GradePeriods {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("dd/MM");

    /** Static helper; not instantiable. */
    private GradePeriods() {
    }

    /** A normalized period: NONE has both dates null, any other type has both dates with end >= start. */
    public record Period(PeriodType type, LocalDate start, LocalDate end) {
    }

    /**
     * Normalizes a period chosen by the teacher. DAY = the anchor day; WEEK = Monday–Sunday (ISO) containing the anchor;
     * MONTH/QUARTER/YEAR = the calendar period containing the anchor; COURSE = exactly {@code anchor}..{@code end}.
     * {@code end} is ignored for every type except COURSE; null type means NONE (both dates cleared).
     *
     * @param anchor any day inside the period, or the first day of a COURSE
     * @param end    last day of a COURSE (inclusive)
     * @throws ApiException 400 when a required date is missing or a COURSE ends before it starts
     */
    public static Period normalize(PeriodType type, LocalDate anchor, LocalDate end) {
        if (type == null || type == PeriodType.NONE) {
            return new Period(PeriodType.NONE, null, null);
        }
        if (type == PeriodType.COURSE) {
            if (anchor == null || end == null) {
                throw ApiException.badRequest("Chọn ngày bắt đầu và ngày kết thúc của chương trình học");
            }
            if (end.isBefore(anchor)) {
                throw ApiException.badRequest("Ngày kết thúc phải bằng hoặc sau ngày bắt đầu");
            }
            return new Period(type, anchor, end);
        }
        if (anchor == null) {
            throw ApiException.badRequest("Chọn thời điểm cho kỳ chấm điểm");
        }
        return switch (type) {
            case DAY -> new Period(type, anchor, anchor);
            case WEEK -> {
                LocalDate monday = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                yield new Period(type, monday, monday.plusDays(6));
            }
            case MONTH -> new Period(type, anchor.withDayOfMonth(1), anchor.with(TemporalAdjusters.lastDayOfMonth()));
            case QUARTER -> {
                LocalDate first = LocalDate.of(anchor.getYear(), ((anchor.getMonthValue() - 1) / 3) * 3 + 1, 1);
                yield new Period(type, first, first.plusMonths(3).minusDays(1));
            }
            case YEAR -> new Period(type, anchor.withDayOfYear(1), anchor.with(TemporalAdjusters.lastDayOfYear()));
            default -> throw new IllegalStateException("Unhandled period type " + type);
        };
    }

    /**
     * Vietnamese label of a stored period: "17/09/2026", "Tuần 38/2026" (ISO week + week-based year), "Tháng 09/2026",
     * "Quý 3/2026", "Năm 2026", "05/09 – 20/12/2026" (COURSE in one year) or "05/09/2026 – 31/05/2027".
     *
     * @return null when the type is NONE/null or the start date is missing
     */
    public static String label(PeriodType type, LocalDate start, LocalDate end) {
        if (type == null || type == PeriodType.NONE || start == null) {
            return null;
        }
        return switch (type) {
            case DAY -> start.format(DAY);
            case WEEK -> "Tuần " + start.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) + "/" + start.get(IsoFields.WEEK_BASED_YEAR);
            case MONTH -> "Tháng " + String.format("%02d", start.getMonthValue()) + "/" + start.getYear();
            case QUARTER -> "Quý " + ((start.getMonthValue() - 1) / 3 + 1) + "/" + start.getYear();
            case YEAR -> "Năm " + start.getYear();
            case COURSE -> courseLabel(start, end);
            default -> null;
        };
    }

    /** "05/09 – 20/12/2026" when both days fall in one year, otherwise full dates on both sides; open end = start only. */
    private static String courseLabel(LocalDate start, LocalDate end) {
        if (end == null) {
            return start.format(DAY);
        }
        if (start.getYear() == end.getYear()) {
            return start.format(DAY_MONTH) + " – " + end.format(DAY);
        }
        return start.format(DAY) + " – " + end.format(DAY);
    }
}
