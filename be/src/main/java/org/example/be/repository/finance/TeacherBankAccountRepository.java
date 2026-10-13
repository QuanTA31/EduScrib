package org.example.be.repository.finance;

import org.example.be.entity.finance.TeacherBankAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TeacherBankAccountRepository extends JpaRepository<TeacherBankAccount, Long> {

    /** Teacher's active bank accounts in creation order. */
    List<TeacherBankAccount> findByTeacherIdAndDeletedAtIsNullOrderByCreatedAt(Long teacherId);

    /** Teacher's default bank account for VietQR. */
    Optional<TeacherBankAccount> findFirstByTeacherIdAndDefaultAccountTrueAndDeletedAtIsNull(Long teacherId);

    /** Account used for VietQR: the default one, else the oldest active account (self-heals a lost default flag). */
    Optional<TeacherBankAccount> findFirstByTeacherIdAndDeletedAtIsNullOrderByDefaultAccountDescCreatedAtAsc(Long teacherId);

    /** Bank account by id scoped to the owning teacher (tenant check). */
    Optional<TeacherBankAccount> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);
}
