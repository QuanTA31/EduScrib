package org.example.be.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "finance", name = "teacher_bank_accounts")
public class TeacherBankAccount extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    /** VietQR bank identifier (BIN), e.g. 970436 = Vietcombank. */
    @Column(name = "bank_bin", nullable = false, length = 8)
    private String bankBin;

    @Column(name = "bank_short_name", nullable = false, length = 50)
    private String bankShortName;

    @Column(name = "account_number", nullable = false, length = 30)
    private String accountNumber;

    @Column(name = "account_holder_name", nullable = false, length = 150)
    private String accountHolderName;

    @Column(name = "is_default", nullable = false)
    private boolean defaultAccount;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
