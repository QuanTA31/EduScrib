package org.example.be.service.audit;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

/** Writes to the append-only administration.audit_logs table. */
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;

    /** Appends a row to administration.audit_logs; old/new values are stored as jsonb. */
    public void record(Long actorUserId, Long teacherId, String action, String entityTable, Long entityId,
                       Map<String, ?> oldValues, Map<String, ?> newValues) {
        jdbcClient.sql("""
                        insert into administration.audit_logs
                          (actor_user_id, teacher_id, action_name, entity_table, entity_id, old_values, new_values)
                        values (?, ?, ?, ?, ?, cast(? as jsonb), cast(? as jsonb))
                        """)
                .params(actorUserId, teacherId, action, entityTable, entityId, toJson(oldValues), toJson(newValues))
                .update();
    }

    /** Serializes values to JSON, or null. */
    private String toJson(Map<String, ?> values) {
        return values == null ? null : jsonMapper.writeValueAsString(values);
    }
}
