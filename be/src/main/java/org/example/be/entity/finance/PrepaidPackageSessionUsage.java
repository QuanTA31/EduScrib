package org.example.be.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

/** One charged attendance consumed from a prepaid package. */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "prepaid_package_session_usages")
public class PrepaidPackageSessionUsage extends BaseEntity {

    @Column(name = "package_id", nullable = false)
    private Long packageId;

    @Column(name = "attendance_id", nullable = false, unique = true)
    private Long attendanceId;
}
