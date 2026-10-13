package org.example.be.service.classroom;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.ClassRequest;
import org.example.be.dto.classroom.ClassroomDtos.ClassSummaryResponse;
import org.example.be.dto.classroom.ClassroomDtos.JoinCodeResponse;
import org.example.be.dto.classroom.ClassroomDtos.ScheduleConflictResponse;
import org.example.be.dto.classroom.ClassroomDtos.ScheduleUpdateRequest;
import org.example.be.dto.classroom.ClassroomDtos.WeeklySlotRequest;
import org.example.be.dto.classroom.ClassroomDtos.WeeklySlotResponse;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.classroom.ClassWeeklySchedule;
import org.example.be.entity.classroom.Classroom;
import org.example.be.entity.classroom.Subject;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassSessionRepository;
import org.example.be.repository.classroom.ClassWeeklyScheduleRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.repository.classroom.SessionAttendanceRepository;
import org.example.be.repository.classroom.SubjectRepository;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.util.SecureTokens;
import org.example.be.entity.finance.ClassTuitionPolicy;
import org.example.be.service.finance.TuitionPolicyService;
import org.example.be.service.subscription.PlanQuotaService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ClassroomService {

    private final ClassroomRepository classroomRepository;
    private final SubjectRepository subjectRepository;
    private final ClassWeeklyScheduleRepository scheduleRepository;
    private final ClassSessionRepository sessionRepository;
    private final SessionAttendanceRepository attendanceRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassroomAccess access;
    private final SessionGenerator sessionGenerator;
    private final TuitionPolicyService tuitionPolicyService;
    private final PlanQuotaService planQuotaService;
    private final EduscribProperties properties;
    private final JdbcClient jdbc;

    /**
     * Summaries of the teacher's classes: active student count, current slots, next session, fee, join code, location,
     * session progress (completed / scheduled, cancelled excluded) and this month's tuition progress (students whose
     * issued invoices overlapping the month are all paid / students with such invoices).
     */
    @Transactional(readOnly = true)
    public List<ClassSummaryResponse> listClasses(Long teacherId) {
        List<Classroom> classes = classroomRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId);
        Map<Long, String> subjects = subjectNames(teacherId);
        Map<Long, long[]> sessionCounts = sessionCounts(teacherId);
        Map<Long, long[]> tuitionCounts = monthTuitionCounts(teacherId, LocalDate.now(properties.zoneId()));
        // Everything else per class is loaded in one query per kind (no per-class queries)
        List<Long> ids = classes.stream().map(Classroom::getId).toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Long, ClassTuitionPolicy> policies = tuitionPolicyService.currentPolicies(ids);
        Map<Long, Instant> nextSessions = new HashMap<>();
        sessionRepository.findNextScheduledStarts(ids, Instant.now()).forEach(r -> nextSessions.put((Long) r[0], (Instant) r[1]));
        Map<Long, Long> studentCounts = new HashMap<>();
        enrollmentRepository.countByClassIds(ids, ClassEnrollment.Status.ACTIVE).forEach(r -> studentCounts.put((Long) r[0], (Long) r[1]));
        Map<Long, List<WeeklySlotResponse>> slots = currentSlots(ids);
        return classes.stream().map(c -> {
            ClassTuitionPolicy policy = policies.get(c.getId());
            long[] sessions = sessionCounts.getOrDefault(c.getId(), new long[2]);
            long[] tuition = tuitionCounts.getOrDefault(c.getId(), new long[2]);
            return new ClassSummaryResponse(c.getId(), c.getClassName(), subjects.get(c.getSubjectId()),
                    c.getGradeLevel(), c.getClassStatus(), c.getStartDate(), c.getEndDate(),
                    studentCounts.getOrDefault(c.getId(), 0L), c.getCapacity(), slots.getOrDefault(c.getId(), List.of()),
                    nextSessions.get(c.getId()),
                    policy != null ? policy.getFeeModel().name() : null, policy != null ? policy.getFeeAmount() : null,
                    c.getJoinCode(), c.getLocation(), sessions[0], sessions[1], tuition[0], tuition[1]);
        }).toList();
    }

    /**
     * classId → [completed sessions, non-cancelled sessions] for every class of the teacher. Cancelled sessions are
     * filtered in WHERE so the partial index ix_class_sessions_teacher_time is used.
     */
    private Map<Long, long[]> sessionCounts(Long teacherId) {
        Map<Long, long[]> result = new HashMap<>();
        jdbc.sql("""
                        select class_id, count(*) filter (where session_status = 'COMPLETED') as completed,
                               count(*) as scheduled
                        from classroom.class_sessions
                        where teacher_id = ? and deleted_at is null and session_status <> 'CANCELLED'
                        group by class_id
                        """).param(teacherId)
                .query(rs -> {
                    result.put(rs.getLong("class_id"), new long[]{rs.getLong("completed"), rs.getLong("scheduled")});
                });
        return result;
    }

    /**
     * classId → [students fully paid, students billed] for issued (non-void) invoices whose period overlaps the month
     * of {@code day}.
     */
    private Map<Long, long[]> monthTuitionCounts(Long teacherId, LocalDate day) {
        LocalDate first = day.withDayOfMonth(1);
        LocalDate last = first.plusMonths(1).minusDays(1);
        Map<Long, long[]> result = new HashMap<>();
        jdbc.sql("""
                        select class_id, count(*) filter (where all_paid) as paid, count(*) as billed
                        from (select class_id, enrollment_id, bool_and(invoice_status = 'PAID') as all_paid
                              from finance.tuition_invoices
                              where teacher_id = ? and invoice_status not in ('DRAFT', 'VOID')
                                and billing_period_start <= ? and billing_period_end >= ?
                              group by class_id, enrollment_id) per_student
                        group by class_id
                        """).params(teacherId, Date.valueOf(last), Date.valueOf(first))
                .query(rs -> {
                    result.put(rs.getLong("class_id"), new long[]{rs.getLong("paid"), rs.getLong("billed")});
                });
        return result;
    }

    /** Full detail of one class owned by the teacher. */
    @Transactional(readOnly = true)
    public ClassDetailResponse getClass(Long teacherId, Long classId) {
        return toDetail(access.requireClass(teacherId, classId));
    }

    /**
     * Creates a class with its weekly slots and tuition policy, enforces the plan's MAX_OPEN_CLASSES limit, creates a
     * join code and generates upcoming sessions.
     */
    @Transactional
    public ClassDetailResponse createClass(Long teacherId, ClassRequest request) {
        if (request.weeklySlots() == null || request.weeklySlots().isEmpty()) {
            throw ApiException.badRequest("Lịch học cần ít nhất một buổi mỗi tuần");
        }
        if (request.tuitionPolicy() == null) {
            throw ApiException.badRequest("Vui lòng thiết lập học phí cho lớp");
        }
        planQuotaService.requireClassSlot(teacherId);
        validateDates(request.startDate(), request.endDate());
        validateSlots(request.weeklySlots());

        Classroom classroom = new Classroom();
        classroom.setTeacherId(teacherId);
        applyRequest(teacherId, classroom, request);
        classroomRepository.save(classroom);

        for (WeeklySlotRequest slot : request.weeklySlots()) {
            scheduleRepository.save(newSlot(classroom, slot, request.startDate()));
        }
        tuitionPolicyService.setPolicy(teacherId, classroom.getId(), classroom.getStartDate(), request.tuitionPolicy());
        classroom.setJoinCode(newJoinCode());
        sessionGenerator.generate(classroom);
        return toDetail(classroom);
    }

    /** Updates class info and, when given, the tuition policy; then extends generated sessions. */
    @Transactional
    public ClassDetailResponse updateClass(Long teacherId, Long classId, ClassRequest request) {
        Classroom classroom = access.requireClass(teacherId, classId);
        validateDates(request.startDate(), request.endDate());
        applyRequest(teacherId, classroom, request);
        if (request.tuitionPolicy() != null) {
            tuitionPolicyService.setPolicy(teacherId, classId, classroom.getStartDate(), request.tuitionPolicy());
        }
        sessionGenerator.generate(classroom);
        return toDetail(classroom);
    }

    /**
     * Pause, resume, end or cancel a class. Cancel/end stops generation and cancels future sessions; re-opening an
     * ended class counts against the plan's open-class limit (400 when full).
     */
    @Transactional
    public ClassDetailResponse changeStatus(Long teacherId, Long classId, ClassStatus status) {
        Classroom classroom = access.requireClass(teacherId, classId);
        if (classroom.getClassStatus() == ClassStatus.CANCELLED) {
            throw ApiException.badRequest("Lớp đã huỷ, không thể thay đổi trạng thái");
        }
        if (!isOpen(classroom.getClassStatus()) && isOpen(status)) {
            planQuotaService.requireClassSlot(teacherId);
        }
        classroom.setClassStatus(status);
        if (status == ClassStatus.CANCELLED || status == ClassStatus.ENDED || status == ClassStatus.PAUSED) {
            String reason = switch (status) {
                case CANCELLED -> "Lớp đã huỷ";
                case ENDED -> "Lớp đã kết thúc";
                default -> "Lớp tạm dừng";
            };
            cancelFutureSessions(classroom.getId(), reason);
            if (status == ClassStatus.CANCELLED) {
                classroom.setCancelledAt(Instant.now());
            }
        } else if (status == ClassStatus.ACTIVE) {
            // Resume: restore sessions cancelled by the previous status, then regenerate from today.
            restoreSessionsCancelledByStatus(classroom);
            classroom.setSessionsGeneratedUntil(LocalDate.now(ZoneId.of(classroom.getTimezone())).minusDays(1));
            sessionGenerator.generate(classroom);
        }
        return toDetail(classroom);
    }

    /** Open classes (ACTIVE or PAUSED) count against the plan's MAX_OPEN_CLASSES limit. */
    private static boolean isOpen(ClassStatus status) {
        return status == ClassStatus.ACTIVE || status == ClassStatus.PAUSED;
    }

    /**
     * Replaces the weekly timetable from a date on. Past sessions and sessions that already have attendance are
     * kept; future generated sessions of the old slots are removed and regenerated from the new slots.
     */
    @Transactional
    public ClassDetailResponse updateSchedule(Long teacherId, Long classId, ScheduleUpdateRequest request) {
        Classroom classroom = access.requireClass(teacherId, classId);
        ZoneId zone = ZoneId.of(classroom.getTimezone());
        LocalDate from = request.effectiveFrom();
        if (from.isBefore(LocalDate.now(zone))) {
            throw ApiException.badRequest("Ngày áp dụng lịch mới không được ở quá khứ");
        }
        validateSlots(request.slots());
        Instant fromInstant = from.atStartOfDay(zone).toInstant();

        List<ClassSession> futureSessions = sessionRepository.findFutureScheduled(classId, fromInstant).stream()
                .filter(s -> s.getWeeklyScheduleId() != null)
                .filter(s -> !attendanceRepository.existsBySessionId(s.getId()))
                .toList();
        Set<Long> keptSlotIds = sessionRepository.findByClass(classId).stream()
                .filter(s -> s.getWeeklyScheduleId() != null && !futureSessions.contains(s))
                .map(ClassSession::getWeeklyScheduleId).collect(Collectors.toSet());
        sessionRepository.deleteAll(futureSessions);
        sessionRepository.flush();

        for (ClassWeeklySchedule slot : scheduleRepository.findByClassIdOrderByDayOfWeekAscStartTimeAsc(classId)) {
            if (slot.getEffectiveUntil() != null && slot.getEffectiveUntil().isBefore(from)) {
                continue; // already closed before the change
            }
            if (slot.getEffectiveFrom().isBefore(from)) {
                slot.setEffectiveUntil(from.minusDays(1));
            } else if (keptSlotIds.contains(slot.getId())) {
                slot.setEffectiveUntil(slot.getEffectiveFrom());
            } else {
                scheduleRepository.delete(slot);
            }
        }
        for (WeeklySlotRequest slot : request.slots()) {
            scheduleRepository.save(newSlot(classroom, slot, from));
        }
        scheduleRepository.flush();
        classroom.setSessionsGeneratedUntil(from.minusDays(1));
        sessionGenerator.generate(classroom);
        return toDetail(classroom);
    }

    /**
     * Toggles accepting join requests when {@code accepting} is set (the code stays the same); otherwise replaces the
     * join code with a new one, so the old code stops working.
     */
    @Transactional
    public JoinCodeResponse rotateJoinCode(Long teacherId, Long classId, Boolean accepting) {
        Classroom classroom = access.requireClass(teacherId, classId);
        if (accepting != null) {
            classroom.setAcceptingJoinRequests(accepting);
            return new JoinCodeResponse(classroom.getJoinCode(), classroom.isAcceptingJoinRequests());
        }
        classroom.setJoinCode(newJoinCode());
        return new JoinCodeResponse(classroom.getJoinCode(), classroom.isAcceptingJoinRequests());
    }

    /** Names of the teacher's subjects. */
    @Transactional(readOnly = true)
    public List<String> subjects(Long teacherId) {
        return subjectRepository.findByTeacherIdAndDeletedAtIsNullOrderBySubjectName(teacherId).stream()
                .map(Subject::getSubjectName).toList();
    }

    /** Weekly slots still in effect today or later. */
    public List<WeeklySlotResponse> currentSlots(Long classId) {
        LocalDate today = LocalDate.now(properties.zoneId());
        return scheduleRepository.findByClassIdOrderByDayOfWeekAscStartTimeAsc(classId).stream()
                .filter(s -> s.getEffectiveUntil() == null || !s.getEffectiveUntil().isBefore(today))
                .map(s -> new WeeklySlotResponse(s.getId(), s.getDayOfWeek(), s.getStartTime(), s.getEndTime()))
                .toList();
    }

    /** {@link #currentSlots(Long)} for many classes in one query: classId → slots still in effect today or later (empty map for no ids). */
    public Map<Long, List<WeeklySlotResponse>> currentSlots(List<Long> classIds) {
        LocalDate today = LocalDate.now(properties.zoneId());
        Map<Long, List<WeeklySlotResponse>> result = new HashMap<>();
        if (classIds.isEmpty()) {
            return result;
        }
        for (ClassWeeklySchedule s : scheduleRepository.findByClassIdInOrderByDayOfWeekAscStartTimeAsc(classIds)) {
            if (s.getEffectiveUntil() == null || !s.getEffectiveUntil().isBefore(today)) {
                result.computeIfAbsent(s.getClassId(), k -> new ArrayList<>())
                        .add(new WeeklySlotResponse(s.getId(), s.getDayOfWeek(), s.getStartTime(), s.getEndTime()));
            }
        }
        return result;
    }

    /** Cancels every future scheduled session of the class with the given reason. */
    private void cancelFutureSessions(Long classId, String reason) {
        Instant now = Instant.now();
        for (ClassSession session : sessionRepository.findFutureScheduled(classId, now)) {
            session.setSessionStatus(ClassSession.Status.CANCELLED);
            session.setCancellationReason(reason);
            session.setCancelledAt(now);
            session.setCancelledByClassStatus(true);
        }
    }

    /**
     * Restores future sessions that were cancelled because the class was paused/ended. A session of a weekly slot is
     * restored only while that slot is still in effect on its date (the timetable may have changed meanwhile) and the
     * date is not past the class end date; extra/makeup sessions (no slot) are always restored. Sessions the teacher
     * cancelled by hand are left untouched.
     */
    private void restoreSessionsCancelledByStatus(Classroom classroom) {
        ZoneId zone = ZoneId.of(classroom.getTimezone());
        Map<Long, ClassWeeklySchedule> slots = scheduleRepository
                .findByClassIdOrderByDayOfWeekAscStartTimeAsc(classroom.getId()).stream()
                .collect(Collectors.toMap(ClassWeeklySchedule::getId, s -> s));
        for (ClassSession session : sessionRepository.findFutureCancelledByClassStatus(classroom.getId(), Instant.now())) {
            LocalDate date = session.getStartsAt().atZone(zone).toLocalDate();
            if (classroom.getEndDate() != null && date.isAfter(classroom.getEndDate())) {
                continue;
            }
            if (session.getWeeklyScheduleId() != null) {
                ClassWeeklySchedule slot = slots.get(session.getWeeklyScheduleId());
                if (slot == null || slot.getEffectiveFrom().isAfter(date)
                        || (slot.getEffectiveUntil() != null && slot.getEffectiveUntil().isBefore(date))) {
                    continue;
                }
            }
            session.setSessionStatus(ClassSession.Status.SCHEDULED);
            session.setCancellationReason(null);
            session.setCancelledAt(null);
            session.setCancelledByClassStatus(false);
        }
        sessionRepository.flush();
    }

    /** A new 6-character join code not used by any class (the caller stores it on the class). */
    private String newJoinCode() {
        String code;
        do {
            code = SecureTokens.readableCode(6);
        } while (classroomRepository.existsByJoinCode(code));
        return code;
    }

    /** Copies editable fields from the request onto the class entity. */
    private void applyRequest(Long teacherId, Classroom classroom, ClassRequest request) {
        classroom.setClassName(request.className().trim());
        classroom.setSubjectId(resolveSubject(teacherId, request.subjectName()));
        classroom.setGradeLevel(request.gradeLevel());
        classroom.setInternalDescription(request.internalDescription());
        classroom.setPublicDescription(request.publicDescription());
        classroom.setCapacity(request.capacity());
        classroom.setDefaultMeetingUrl(request.defaultMeetingUrl());
        classroom.setStartDate(request.startDate());
        classroom.setEndDate(request.endDate());
        classroom.setListedPublicly(request.listedPublicly());
        classroom.setShowsFeePublicly(request.showsFeePublicly());
        classroom.setAcceptingJoinRequests(request.acceptingJoinRequests());
        classroom.setLocation(StringUtils.hasText(request.location()) ? request.location().trim() : null);
    }

    /** Finds the teacher's subject by name or creates it; null when no name is given. */
    private Long resolveSubject(Long teacherId, String subjectName) {
        if (!StringUtils.hasText(subjectName)) {
            return null;
        }
        String name = subjectName.trim();
        return subjectRepository.findFirstByTeacherIdAndSubjectNameIgnoreCaseAndDeletedAtIsNull(teacherId, name)
                .orElseGet(() -> {
                    Subject subject = new Subject();
                    subject.setTeacherId(teacherId);
                    subject.setSubjectName(name);
                    return subjectRepository.save(subject);
                }).getId();
    }

    /** Builds a weekly slot entity effective from the given date. */
    private ClassWeeklySchedule newSlot(Classroom classroom, WeeklySlotRequest request, LocalDate effectiveFrom) {
        ClassWeeklySchedule slot = new ClassWeeklySchedule();
        slot.setTeacherId(classroom.getTeacherId());
        slot.setClassId(classroom.getId());
        slot.setDayOfWeek(request.dayOfWeek().shortValue());
        slot.setStartTime(request.startTime());
        slot.setEndTime(request.endTime());
        slot.setEffectiveFrom(effectiveFrom);
        return slot;
    }

    /** Rejects slots whose end time is not after the start time. */
    private static void validateSlots(List<WeeklySlotRequest> slots) {
        for (WeeklySlotRequest slot : slots) {
            if (!slot.endTime().isAfter(slot.startTime())) {
                throw ApiException.badRequest("Giờ kết thúc phải sau giờ bắt đầu");
            }
        }
    }

    /** Rejects an end date earlier than the start date. */
    private static void validateDates(LocalDate start, LocalDate end) {
        if (end != null && end.isBefore(start)) {
            throw ApiException.badRequest("Ngày kết thúc phải sau ngày bắt đầu");
        }
    }

    /** Map of subject id to name for the teacher. */
    private Map<Long, String> subjectNames(Long teacherId) {
        return subjectRepository.findByTeacherIdAndDeletedAtIsNullOrderBySubjectName(teacherId).stream()
                .collect(Collectors.toMap(Subject::getId, Subject::getSubjectName));
    }

    /** Maps a class entity to its detail DTO, including join code, active count, slots and current tuition policy. */
    private ClassDetailResponse toDetail(Classroom c) {
        String subject = c.getSubjectId() == null ? null
                : subjectRepository.findById(c.getSubjectId()).map(Subject::getSubjectName).orElse(null);
        return new ClassDetailResponse(c.getId(), c.getClassName(), subject, c.getGradeLevel(), c.getClassStatus(),
                c.getStartDate(), c.getEndDate(), c.getInternalDescription(), c.getPublicDescription(),
                c.getCapacity(), c.getDefaultMeetingUrl(), c.isListedPublicly(), c.isShowsFeePublicly(),
                c.isAcceptingJoinRequests(),
                c.getJoinCode(),
                enrollmentRepository.countByClassIdAndEnrollmentStatusAndDeletedAtIsNull(c.getId(), ClassEnrollment.Status.ACTIVE),
                currentSlots(c.getId()),
                TuitionPolicyService.toResponse(tuitionPolicyService.currentPolicy(c.getId()).orElse(null)),
                c.getLocation(), scheduleConflicts(c));
    }

    /**
     * Other classes of the same teacher with non-cancelled sessions overlapping this class's upcoming non-cancelled
     * sessions, grouped per class (warning only; never crosses tenants because both sides filter by the class's teacher).
     */
    private List<ScheduleConflictResponse> scheduleConflicts(Classroom c) {
        sessionRepository.flush();
        return jdbc.sql("""
                        select o.class_id, cl.class_name, count(distinct a.id) as n, min(a.starts_at) as first_at
                        from classroom.class_sessions a
                        join classroom.class_sessions o on o.teacher_id = a.teacher_id and o.class_id <> a.class_id
                             and o.deleted_at is null and o.session_status <> 'CANCELLED'
                             and o.starts_at < a.ends_at and o.ends_at > a.starts_at
                        join classroom.classes cl on cl.id = o.class_id and cl.deleted_at is null
                        where a.class_id = ? and a.teacher_id = ? and a.deleted_at is null
                          and a.session_status <> 'CANCELLED' and a.starts_at >= now()
                        group by o.class_id, cl.class_name order by first_at
                        """).params(c.getId(), c.getTeacherId())
                .query((rs, i) -> new ScheduleConflictResponse(rs.getLong("class_id"), rs.getString("class_name"),
                        rs.getInt("n"), rs.getTimestamp("first_at").toInstant()))
                .list();
    }
}
