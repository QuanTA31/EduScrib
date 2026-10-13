package org.example.be;

import org.example.be.entity.grading.GradeComponent.PeriodType;
import org.example.be.exception.ApiException;
import org.example.be.service.grading.GradePeriods;
import org.example.be.service.grading.GradePeriods.Period;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Pure unit tests for grading period normalization and Vietnamese labels. */
class GradePeriodsTest {

    private static String label(Period p) {
        return GradePeriods.label(p.type(), p.start(), p.end());
    }

    /** A month anchor expands to the whole month. */
    @Test
    void monthExpandsToWholeMonth() {
        Period p = GradePeriods.normalize(PeriodType.MONTH, LocalDate.of(2026, 9, 17), null);
        assertThat(p.start()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(p.end()).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(label(p)).isEqualTo("Tháng 09/2026");
    }

    /** A week anchor expands to Monday-Sunday. */
    @Test
    void weekExpandsToMondayToSunday() {
        Period p = GradePeriods.normalize(PeriodType.WEEK, LocalDate.of(2026, 9, 17), null);
        assertThat(p.start()).isEqualTo(LocalDate.of(2026, 9, 14));
        assertThat(p.end()).isEqualTo(LocalDate.of(2026, 9, 20));
        assertThat(label(p)).isEqualTo("Tuần 38/2026");
    }

    /** The week label uses the ISO week-based year. */
    @Test
    void weekLabelUsesIsoWeekYear() {
        Period p = GradePeriods.normalize(PeriodType.WEEK, LocalDate.of(2027, 1, 1), null);
        assertThat(p.start()).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(p.end()).isEqualTo(LocalDate.of(2027, 1, 3));
        assertThat(label(p)).isEqualTo("Tuần 53/2026");
    }

    /** A quarter anchor expands to the whole quarter. */
    @Test
    void quarterExpandsToWholeQuarter() {
        Period p = GradePeriods.normalize(PeriodType.QUARTER, LocalDate.of(2026, 8, 5), null);
        assertThat(p.start()).isEqualTo(LocalDate.of(2026, 7, 1));
        assertThat(p.end()).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(label(p)).isEqualTo("Quý 3/2026");
    }

    /** A year anchor expands to the whole year. */
    @Test
    void yearExpandsToWholeYear() {
        Period p = GradePeriods.normalize(PeriodType.YEAR, LocalDate.of(2026, 5, 5), null);
        assertThat(p.start()).isEqualTo(LocalDate.of(2026, 1, 1));
        assertThat(p.end()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(label(p)).isEqualTo("Năm 2026");
    }

    /** A day period ignores the end date. */
    @Test
    void dayIgnoresEnd() {
        Period p = GradePeriods.normalize(PeriodType.DAY, LocalDate.of(2026, 9, 17), LocalDate.of(2026, 12, 1));
        assertThat(p.start()).isEqualTo(LocalDate.of(2026, 9, 17));
        assertThat(p.end()).isEqualTo(LocalDate.of(2026, 9, 17));
        assertThat(label(p)).isEqualTo("17/09/2026");
    }

    /** A course keeps both dates; the label is short when within one year. */
    @Test
    void courseKeepsDatesAndLabels() {
        Period same = GradePeriods.normalize(PeriodType.COURSE, LocalDate.of(2026, 9, 5), LocalDate.of(2026, 12, 20));
        assertThat(same.start()).isEqualTo(LocalDate.of(2026, 9, 5));
        assertThat(same.end()).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(label(same)).isEqualTo("05/09 – 20/12/2026");
        Period cross = GradePeriods.normalize(PeriodType.COURSE, LocalDate.of(2026, 9, 5), LocalDate.of(2027, 5, 31));
        assertThat(label(cross)).isEqualTo("05/09/2026 – 31/05/2027");
    }

    /** NONE and null clear both dates and give no label. */
    @Test
    void noneClearsDates() {
        for (PeriodType type : new PeriodType[]{PeriodType.NONE, null}) {
            Period p = GradePeriods.normalize(type, LocalDate.of(2026, 9, 17), LocalDate.of(2026, 9, 20));
            assertThat(p.type()).isEqualTo(PeriodType.NONE);
            assertThat(p.start()).isNull();
            assertThat(p.end()).isNull();
            assertThat(label(p)).isNull();
        }
    }

    /** Missing dates or a reversed course are rejected with 400. */
    @Test
    void invalidInputIsRejected() {
        assertThatThrownBy(() -> GradePeriods.normalize(PeriodType.COURSE, LocalDate.of(2026, 9, 5), null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> GradePeriods.normalize(PeriodType.COURSE, LocalDate.of(2026, 9, 5), LocalDate.of(2026, 9, 1)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> GradePeriods.normalize(PeriodType.MONTH, null, null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
