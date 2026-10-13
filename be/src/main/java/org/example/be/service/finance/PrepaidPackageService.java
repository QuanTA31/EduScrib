package org.example.be.service.finance;

import lombok.RequiredArgsConstructor;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.service.classroom.AttendanceChangedEvent;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.SessionAttendanceRepository;
import org.example.be.dto.finance.FinanceDtos.PrepaidBalanceResponse;
import org.example.be.dto.finance.FinanceDtos.PrepaidPackageResponse;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.finance.PrepaidPackageSessionUsage;
import org.example.be.entity.finance.PrepaidSessionPackage;
import org.example.be.entity.finance.SessionCountAdjustment;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.repository.finance.PrepaidPackageSessionUsageRepository;
import org.example.be.repository.finance.PrepaidSessionPackageRepository;
import org.example.be.repository.finance.SessionCountAdjustmentRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Prepaid session packages: a package is created when its invoice is issued, and every charged attendance
 * consumes one session (oldest package first). Manual +/- session adjustments change the balance without billing.
 */
@Service
@RequiredArgsConstructor
public class PrepaidPackageService {

    private final PrepaidSessionPackageRepository packageRepository;
    private final PrepaidPackageSessionUsageRepository usageRepository;
    private final SessionAttendanceRepository attendanceRepository;
    private final SessionCountAdjustmentRepository adjustmentRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final TuitionTermsService termsService;

    /** Recomputes prepaid package usage whenever attendance of the given enrollments changes. */
    @EventListener
    public void onAttendanceChanged(AttendanceChangedEvent event) {
        enrollmentRepository.findByIdIn(event.enrollmentIds()).forEach(this::reconcile);
    }

    /** Creates the package bought by an issued PREPAID_PACKAGE invoice. */
    @Transactional
    public void createForInvoice(TuitionInvoice invoice, int sessions, ZoneId zone) {
        if (packageRepository.findByInvoiceId(invoice.getId()).isPresent()) {
            return;
        }
        PrepaidSessionPackage pack = new PrepaidSessionPackage();
        pack.setTeacherId(invoice.getTeacherId());
        pack.setEnrollmentId(invoice.getEnrollmentId());
        pack.setInvoiceId(invoice.getId());
        pack.setTotalSessions(sessions);
        pack.setPurchasedOn(invoice.getIssuedAt() != null ? invoice.getIssuedAt().atZone(zone).toLocalDate() : LocalDate.now(zone));
        packageRepository.saveAndFlush(pack);
        enrollmentRepository.findById(invoice.getEnrollmentId()).ifPresent(this::reconcile);
    }

    /** A voided package invoice cancels its package; its sessions move to the next package (or become owed). */
    @Transactional
    public void cancelForInvoice(Long invoiceId) {
        packageRepository.findByInvoiceId(invoiceId).ifPresent(pack -> {
            usageRepository.deleteByPackageIds(List.of(pack.getId()));
            pack.setPackageStatus(PrepaidSessionPackage.Status.CANCELLED);
            packageRepository.flush();
            enrollmentRepository.findById(pack.getEnrollmentId()).ifPresent(this::reconcile);
        });
    }

    /** Rebuilds which attendance used which package (idempotent). */
    @Transactional
    public void reconcile(ClassEnrollment enrollment) {
        Optional<TuitionTerms> terms = termsService.currentTerms(enrollment.getClassId(), enrollment.getId());
        if (terms.isEmpty() || terms.get().feeModel() != FeeModel.PREPAID_PACKAGE) {
            return;
        }
        List<PrepaidSessionPackage> packages = livePackages(enrollment.getId());
        if (packages.isEmpty()) {
            return;
        }
        usageRepository.deleteByPackageIds(packages.stream().map(PrepaidSessionPackage::getId).toList());
        Iterator<SessionAttendance> charged = chargedAttendances(enrollment.getId(), terms.get()).iterator();
        List<PrepaidPackageSessionUsage> usages = new ArrayList<>();
        for (PrepaidSessionPackage pack : packages) {
            int used = 0;
            while (used < pack.getTotalSessions() && charged.hasNext()) {
                PrepaidPackageSessionUsage usage = new PrepaidPackageSessionUsage();
                usage.setPackageId(pack.getId());
                usage.setAttendanceId(charged.next().getId());
                usages.add(usage);
                used++;
            }
            if (pack.getPackageStatus() != PrepaidSessionPackage.Status.EXPIRED) {
                pack.setPackageStatus(used >= pack.getTotalSessions()
                        ? PrepaidSessionPackage.Status.EXHAUSTED : PrepaidSessionPackage.Status.ACTIVE);
            }
        }
        usageRepository.saveAll(usages);
    }

    /** Balance of a prepaid student; empty when the class is not billed by package. */
    @Transactional(readOnly = true)
    public Optional<PrepaidBalanceResponse> balance(ClassEnrollment enrollment) {
        Optional<TuitionTerms> terms = termsService.currentTerms(enrollment.getClassId(), enrollment.getId());
        if (terms.isEmpty() || terms.get().feeModel() != FeeModel.PREPAID_PACKAGE) {
            return Optional.empty();
        }
        List<PrepaidSessionPackage> packages = livePackages(enrollment.getId());
        Map<Long, Long> usedByPackage = packages.isEmpty() ? Map.of()
                : usageRepository.findByPackageIdIn(packages.stream().map(PrepaidSessionPackage::getId).toList()).stream()
                .collect(Collectors.groupingBy(PrepaidPackageSessionUsage::getPackageId, Collectors.counting()));
        int purchased = packages.stream().mapToInt(PrepaidSessionPackage::getTotalSessions).sum();
        int used = chargedAttendances(enrollment.getId(), terms.get()).size();
        int adjusted = adjustmentRepository.findByEnrollmentIdAndDeletedAtIsNullOrderByEffectiveDateDesc(enrollment.getId())
                .stream().mapToInt(SessionCountAdjustment::getAdjustmentCount).sum();
        List<PrepaidPackageResponse> packageResponses = packages.stream()
                .map(p -> new PrepaidPackageResponse(p.getId(), p.getInvoiceId(), p.getTotalSessions(),
                        usedByPackage.getOrDefault(p.getId(), 0L).intValue(), p.getPurchasedOn(), p.getPackageStatus()))
                .toList();
        return Optional.of(new PrepaidBalanceResponse(purchased, used, adjusted, purchased + adjusted - used, packageResponses));
    }

    /** Packages of the enrollment that are not cancelled, oldest first. */
    private List<PrepaidSessionPackage> livePackages(Long enrollmentId) {
        return packageRepository.findByEnrollmentIdOrderByPurchasedOnAscIdAsc(enrollmentId).stream()
                .filter(p -> p.getPackageStatus() != PrepaidSessionPackage.Status.CANCELLED)
                .toList();
    }

    /** Attendance marks of the enrollment that consume a session under the tuition terms. */
    private List<SessionAttendance> chargedAttendances(Long enrollmentId, TuitionTerms terms) {
        return attendanceRepository.findActiveForEnrollment(enrollmentId).stream()
                .filter(a -> terms.isCharged(a.getAttendanceStatus()))
                .toList();
    }
}
