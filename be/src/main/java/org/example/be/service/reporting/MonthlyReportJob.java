package org.example.be.service.reporting;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.config.EduscribProperties;
import org.example.be.service.scheduling.ScheduledJobLock;
import org.example.be.service.notification.NotificationService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * Prepares last month's report drafts so teachers only need to review, comment and send them. Nothing is sent to
 * students automatically.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MonthlyReportJob {

    private final ClassroomRepository classroomRepository;
    private final MonthlyReportService monthlyReportService;
    private final NotificationService notificationService;
    private final EduscribProperties properties;
    private final ScheduledJobLock jobLock;

    /** On the 1st of each month at 06:00 (Vietnam time): drafts for every active class, one notice per teacher. */
    @Scheduled(cron = "0 0 6 1 * *", zone = "Asia/Ho_Chi_Minh")
    public void run() {
        jobLock.runExclusively("monthly-report-drafts", () -> {
            int drafts = prepareDrafts(LocalDate.now(properties.zoneId()).minusMonths(1));
            if (drafts > 0) {
                log.info("Prepared {} monthly report drafts", drafts);
            }
        });
    }

    /**
     * Generates (or refreshes unpublished) reports of the month containing {@code month} for every active class, each
     * class in its own transaction; returns the number of reports prepared.
     */
    public int prepareDrafts(LocalDate month) {
        Map<Long, Integer> perTeacher = new HashMap<>();
        for (Classroom classroom : classroomRepository.findByClassStatusAndDeletedAtIsNull(ClassStatus.ACTIVE)) {
            try {
                int count = monthlyReportService.generate(classroom.getTeacherId(), classroom.getId(), month).size();
                perTeacher.merge(classroom.getTeacherId(), count, Integer::sum);
            } catch (RuntimeException e) {
                log.warn("Monthly report drafts failed for class {}: {}", classroom.getId(), e.getMessage());
            }
        }
        String label = "%02d/%d".formatted(month.getMonthValue(), month.getYear());
        perTeacher.forEach((teacherId, count) -> {
            if (count > 0) {
                notificationService.notify(teacherId, "MONTHLY_REPORTS_DRAFTED", "Đã chuẩn bị " + count + " báo cáo tháng " + label,
                        "Xem lại, thêm nhận xét và gửi cho học viên.", "/app/reports");
            }
        });
        return perTeacher.values().stream().mapToInt(Integer::intValue).sum();
    }
}
