package org.example.be.dto.audit;

import java.time.Instant;
import java.util.Map;

public final class AuditDtos {

    /** Holder of nested DTO records; not instantiable. */
    private AuditDtos() {
    }

    /** One row of the admin's own action log; system jobs have no actor. {@code targetName} is the affected account. */
    public record AdminAuditLogResponse(Long id, String action, String entityTable, Long entityId, String actorName,
                                        String targetName, Map<String, Object> oldValues, Map<String, Object> newValues,
                                        Instant createdAt) {
    }

    /**
     * One change in a teacher's own data (money, attendance, grades, students) with readable context: class, student
     * and the record it touched (grade item, session time, invoice number, test title).
     */
    public record TeacherAuditLogResponse(Long id, String action, String category, String actorName, Long classId,
                                          String className, String studentName, String subject,
                                          Map<String, Object> oldValues, Map<String, Object> newValues, Instant createdAt) {
    }
}
