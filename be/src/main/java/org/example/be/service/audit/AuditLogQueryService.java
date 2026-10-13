package org.example.be.service.audit;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.PageResponse;
import org.example.be.dto.audit.AuditDtos.AdminAuditLogResponse;
import org.example.be.dto.audit.AuditDtos.TeacherAuditLogResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Read side of administration.audit_logs. Teachers only see rows of their own tenant (teacher_id); the admin only
 * sees its own actions and system jobs (no tenant), never teachers' business changes.
 */
@Service
@RequiredArgsConstructor
public class AuditLogQueryService {

    /** Teacher-facing categories and the audit actions they group. */
    public static final Map<String, List<String>> TEACHER_CATEGORIES = Map.of(
            "ATTENDANCE", List.of("ATTENDANCE_UPDATED"),
            "GRADE", List.of("GRADE_SCORE_UPDATED", "TEST_EXPORTED_TO_GRADEBOOK"),
            "TUITION", List.of("INVOICE_VOIDED", "PAYMENT_VOIDED", "TUITION_OVERRIDE_CHANGED", "DISCOUNT_ADDED",
                    "SURCHARGE_ADDED", "SESSION_ADJUSTMENT_ADDED", "CLASS_DISCOUNT_ADDED", "CLASS_DISCOUNT_REMOVED"),
            "STUDENT", List.of("STUDENTS_MERGED", "STUDENT_PASSWORD_RESET"),
            "ACCOUNT", List.of("SUBSCRIPTION_PAYMENT_CONFIRMED", "SUBSCRIPTION_PAYMENT_REJECTED"));

    private static final TypeReference<Map<String, Object>> JSON_MAP = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final JsonMapper jsonMapper;

    /**
     * Changes in the teacher's data, newest first, optionally limited to one category (see {@link #TEACHER_CATEGORIES})
     * and one class. Max 100 rows per page.
     */
    @Transactional(readOnly = true)
    public PageResponse<TeacherAuditLogResponse> teacherLogs(Long teacherId, String category, Long classId, int page, int size) {
        int pageSize = Math.max(1, Math.min(size, 100));
        int pageNumber = Math.max(0, page);
        List<String> actions = StringUtils.hasText(category)
                ? TEACHER_CATEGORIES.getOrDefault(category.toUpperCase(Locale.ROOT), List.of("-")) : null;
        String actionFilter = actions == null ? "" : " and a.action_name in (" + String.join(",", actions.stream().map(a -> "?").toList()) + ")";
        List<Object> params = new ArrayList<>();
        params.add(teacherId);
        if (actions != null) {
            params.addAll(actions);
        }
        params.add(classId);
        params.add(classId);
        String body = TEACHER_LOGS.formatted(actionFilter);
        long total = jdbc.sql("select count(*) from (" + body + ") x").params(params).query(Long.class).single();
        List<Object> paged = new ArrayList<>(params);
        paged.add(pageSize);
        paged.add((long) pageNumber * pageSize);
        List<TeacherAuditLogResponse> content = jdbc.sql(body + " order by l.created_at desc, l.id desc limit ? offset ?")
                .params(paged).query((rs, i) -> toTeacherLog(rs)).list();
        return new PageResponse<>(content, pageNumber, pageSize, total, (int) ((total + pageSize - 1) / pageSize));
    }

    /** The admin's own actions and system jobs (rows without a tenant), newest first; optional exact action filter. */
    @Transactional(readOnly = true)
    public PageResponse<AdminAuditLogResponse> adminLogs(String action, int page, int size) {
        int pageSize = Math.max(1, Math.min(size, 100));
        int pageNumber = Math.max(0, page);
        String actionName = StringUtils.hasText(action) ? action.trim().toUpperCase(Locale.ROOT) : null;
        String filter = """
                from administration.audit_logs a
                left join identity.users actor on actor.id = a.actor_user_id
                left join identity.users target on a.entity_table = 'users' and target.id = a.entity_id
                left join profile.teacher_profiles tp on tp.user_id = target.id
                left join profile.students st on st.user_id = target.id
                where (actor.role = 'ADMIN' or (a.actor_user_id is null and a.teacher_id is null))
                  and (cast(? as varchar) is null or a.action_name = ?)
                """;
        long total = jdbc.sql("select count(*) " + filter).params(actionName, actionName).query(Long.class).single();
        List<AdminAuditLogResponse> content = jdbc.sql("""
                        select a.id, a.action_name, a.entity_table, a.entity_id, a.old_values::text as old_values,
                               a.new_values::text as new_values, a.created_at,
                               case when actor.id is null then 'Hệ thống' else 'Quản trị viên' end as actor_name,
                               coalesce(tp.full_name, st.display_name, target.email, target.username) as target_name
                        """ + filter + " order by a.created_at desc, a.id desc limit ? offset ?")
                .params(actionName, actionName, pageSize, (long) pageNumber * pageSize)
                .query((rs, i) -> new AdminAuditLogResponse(rs.getLong("id"), rs.getString("action_name"),
                        rs.getString("entity_table"), rs.getLong("entity_id"), rs.getString("actor_name"),
                        rs.getString("target_name"), json(rs.getString("old_values")), json(rs.getString("new_values")),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
        return new PageResponse<>(content, pageNumber, pageSize, total, (int) ((total + pageSize - 1) / pageSize));
    }

    /**
     * Teacher log rows with the enrollment each change belongs to resolved per entity table, then class, student and a
     * short subject. {@code %s} is the optional action filter; parameters: teacherId, [actions], classId, classId.
     */
    private static final String TEACHER_LOGS = """
            select l.*, c.id as class_id, c.class_name, st.display_name as student_name,
                   case when l.actor_user_id = l.teacher_id then 'Bạn'
                        when actor.role = 'ADMIN' then 'Quản trị viên' else 'Hệ thống' end as actor_name,
                   case l.entity_table
                     when 'grade_item_scores' then (select gi.item_name from grading.grade_item_scores s
                                                    join grading.grade_items gi on gi.id = s.grade_item_id where s.id = l.entity_id)
                     when 'session_attendances' then (select 'Buổi ' || to_char(cs.starts_at at time zone 'Asia/Ho_Chi_Minh', 'DD/MM/YYYY HH24:MI')
                                                      from classroom.session_attendances x
                                                      join classroom.class_sessions cs on cs.id = x.session_id where x.id = l.entity_id)
                     when 'tuition_invoices' then (select 'Phiếu ' || i.invoice_number from finance.tuition_invoices i where i.id = l.entity_id)
                     when 'tuition_payments' then (select 'Phiếu ' || i.invoice_number from finance.tuition_payments p
                                                   join finance.tuition_invoices i on i.id = p.invoice_id where p.id = l.entity_id)
                     when 'tests' then (select t.test_title from assessment.tests t where t.id = l.entity_id)
                     when 'students' then (select s.display_name from profile.students s where s.id = l.entity_id)
                   end as subject
            from (
              select a.id, a.actor_user_id, a.teacher_id, a.action_name, a.entity_table, a.entity_id,
                     a.old_values::text as old_values, a.new_values::text as new_values, a.created_at,
                     case a.entity_table
                       when 'grade_item_scores' then (select s.enrollment_id from grading.grade_item_scores s where s.id = a.entity_id)
                       when 'session_attendances' then (select x.enrollment_id from classroom.session_attendances x where x.id = a.entity_id)
                       when 'tuition_invoices' then (select i.enrollment_id from finance.tuition_invoices i where i.id = a.entity_id)
                       when 'tuition_payments' then (select i.enrollment_id from finance.tuition_payments p
                                                     join finance.tuition_invoices i on i.id = p.invoice_id where p.id = a.entity_id)
                       when 'enrollment_tuition_overrides' then a.entity_id
                       when 'enrollment_discounts' then (select d.enrollment_id from finance.enrollment_discounts d where d.id = a.entity_id)
                       when 'enrollment_surcharges' then (select d.enrollment_id from finance.enrollment_surcharges d where d.id = a.entity_id)
                       when 'session_count_adjustments' then (select d.enrollment_id from finance.session_count_adjustments d where d.id = a.entity_id)
                     end as enrollment_id
              from administration.audit_logs a
              where a.teacher_id = ?%s
            ) l
            left join identity.users actor on actor.id = l.actor_user_id
            left join classroom.class_enrollments e on e.id = l.enrollment_id and e.teacher_id = l.teacher_id
            left join finance.class_discounts cd on l.entity_table = 'class_discounts' and cd.id = l.entity_id
            left join classroom.classes c on c.id = coalesce(e.class_id, cd.class_id) and c.teacher_id = l.teacher_id
            left join profile.students st on st.id = e.student_id
            where (cast(? as bigint) is null or c.id = ?)
            """;

    /** Maps a row of {@link #TEACHER_LOGS}, adding the teacher-facing category of the action. */
    private TeacherAuditLogResponse toTeacherLog(ResultSet rs) throws SQLException {
        String action = rs.getString("action_name");
        long classId = rs.getLong("class_id");
        return new TeacherAuditLogResponse(rs.getLong("id"), action, categoryOf(action), rs.getString("actor_name"),
                rs.wasNull() ? null : classId, rs.getString("class_name"), rs.getString("student_name"),
                rs.getString("subject"), json(rs.getString("old_values")), json(rs.getString("new_values")),
                rs.getTimestamp("created_at").toInstant());
    }

    /** Category key of an action, OTHER when it belongs to none. */
    static String categoryOf(String action) {
        return TEACHER_CATEGORIES.entrySet().stream().filter(e -> e.getValue().contains(action)).map(Map.Entry::getKey)
                .findFirst().orElse("OTHER");
    }

    /** Parses a jsonb text column into a map (null stays null). */
    private Map<String, Object> json(String value) {
        return value == null ? null : jsonMapper.readValue(value, JSON_MAP);
    }
}
