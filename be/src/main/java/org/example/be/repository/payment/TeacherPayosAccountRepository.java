package org.example.be.repository.payment;

import org.example.be.entity.payment.TeacherPayosAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TeacherPayosAccountRepository extends JpaRepository<TeacherPayosAccount, Long> {

    /** The teacher's PayOS account, if connected. */
    Optional<TeacherPayosAccount> findByTeacherId(Long teacherId);

    /** Account owning a webhook URL token. */
    Optional<TeacherPayosAccount> findByWebhookToken(String webhookToken);

    /** Teachers (among the given ones) whose PayOS webhook is confirmed, i.e. PayOS can be offered on their invoices. */
    @Query("""
            select a.teacherId from TeacherPayosAccount a
            where a.teacherId in :teacherIds and a.webhookConfirmedAt is not null
            """)
    List<Long> findEnabledTeacherIds(Collection<Long> teacherIds);
}
