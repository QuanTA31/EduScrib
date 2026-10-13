package org.example.be.service.classroom;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.classroom.ClassWeeklySchedule;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassSessionRepository;
import org.example.be.repository.classroom.ClassWeeklyScheduleRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.config.EduscribProperties;
import org.example.be.service.scheduling.ScheduledJobLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Materialises class_sessions from weekly slots in a rolling window (today + N weeks).
 * Idempotent thanks to the unique (weekly_schedule_id, coalesce(rescheduled_from, starts_at)) index, so
 * a session moved to another time is not recreated at its original time.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionGenerator {

    private final ClassroomRepository classroomRepository;
    private final ClassWeeklyScheduleRepository scheduleRepository;
    private final ClassSessionRepository sessionRepository;
    private final EduscribProperties properties;
    private final ScheduledJobLock jobLock;

    /**
     * Creates regular sessions from the weekly slots up to the rolling window (N weeks ahead, capped by the class end
     * date); skips already generated slots. Returns the number created.
     */
    @Transactional
    public int generate(Classroom classroom) {
        if (classroom.getClassStatus() != ClassStatus.ACTIVE || classroom.getDeletedAt() != null) {
            return 0;
        }
        ZoneId zone = ZoneId.of(classroom.getTimezone());
        LocalDate windowEnd = LocalDate.now(zone).plusWeeks(properties.schedule().generationWeeksAhead());
        if (classroom.getEndDate() != null && classroom.getEndDate().isBefore(windowEnd)) {
            windowEnd = classroom.getEndDate();
        }
        LocalDate from = classroom.getSessionsGeneratedUntil() == null
                ? classroom.getStartDate()
                : classroom.getSessionsGeneratedUntil().plusDays(1);
        if (from.isBefore(classroom.getStartDate())) {
            from = classroom.getStartDate();
        }
        List<ClassWeeklySchedule> slots = scheduleRepository.findByClassIdOrderByDayOfWeekAscStartTimeAsc(classroom.getId());
        int created = 0;
        for (LocalDate date = from; !date.isAfter(windowEnd); date = date.plusDays(1)) {
            for (ClassWeeklySchedule slot : slots) {
                if (slot.getDayOfWeek() != date.getDayOfWeek().getValue() || !slot.coversDate(date)) {
                    continue;
                }
                Instant startsAt = date.atTime(slot.getStartTime()).atZone(zone).toInstant();
                if (sessionRepository.existsOccurrence(slot.getId(), startsAt)) {
                    continue;
                }
                ClassSession session = new ClassSession();
                session.setTeacherId(classroom.getTeacherId());
                session.setClassId(classroom.getId());
                session.setWeeklyScheduleId(slot.getId());
                session.setStartsAt(startsAt);
                session.setEndsAt(date.atTime(slot.getEndTime()).atZone(zone).toInstant());
                session.setMeetingUrl(slot.getMeetingUrl() != null ? slot.getMeetingUrl() : classroom.getDefaultMeetingUrl());
                sessionRepository.save(session);
                created++;
            }
        }
        if (!windowEnd.isBefore(from)) {
            classroom.setSessionsGeneratedUntil(windowEnd);
        }
        return created;
    }

    /** Daily job: keep every active class generated 8 weeks ahead (skipped while another instance runs it). */
    @Scheduled(cron = "0 30 0 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void generateForAllActiveClasses() {
        if (!jobLock.tryLockForTransaction("session-generator")) {
            return;
        }
        int total = classroomRepository.findByClassStatusAndDeletedAtIsNull(ClassStatus.ACTIVE).stream()
                .mapToInt(this::generate).sum();
        log.info("Session generator created {} sessions", total);
    }
}
