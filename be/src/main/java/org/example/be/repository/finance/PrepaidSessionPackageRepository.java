package org.example.be.repository.finance;

import org.example.be.entity.finance.PrepaidSessionPackage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PrepaidSessionPackageRepository extends JpaRepository<PrepaidSessionPackage, Long> {

    /** Packages of an enrollment in purchase order (oldest is consumed first). */
    List<PrepaidSessionPackage> findByEnrollmentIdOrderByPurchasedOnAscIdAsc(Long enrollmentId);

    /** Packages of several enrollments. */
    List<PrepaidSessionPackage> findByEnrollmentIdIn(Collection<Long> enrollmentIds);

    /** The package created when the given invoice was issued. */
    Optional<PrepaidSessionPackage> findByInvoiceId(Long invoiceId);
}
