package org.example.be.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.LocalDate;

/** A package of sessions a student bought (created when the package invoice is issued). */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "prepaid_session_packages")
public class PrepaidSessionPackage extends BaseEntity {

    public enum Status { ACTIVE, EXHAUSTED, EXPIRED, CANCELLED }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    @Column(name = "invoice_id")
    private Long invoiceId;

    @Column(name = "total_sessions", nullable = false)
    private int totalSessions;

    @Column(name = "purchased_on", nullable = false)
    private LocalDate purchasedOn;

    @Column(name = "expires_on")
    private LocalDate expiresOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "package_status", nullable = false, length = 20)
    private Status packageStatus = Status.ACTIVE;
}
