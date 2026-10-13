package org.example.be.service.finance;

import lombok.RequiredArgsConstructor;
import org.example.be.entity.classroom.Classroom;
import org.example.be.service.classroom.ClassroomAccess;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.dto.finance.FinanceDtos.TuitionPolicyRequest;
import org.example.be.dto.finance.FinanceDtos.TuitionPolicyResponse;
import org.example.be.entity.finance.ClassTuitionPolicy;
import org.example.be.entity.finance.FeeModel;
import org.example.be.repository.finance.ClassTuitionPolicyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class TuitionPolicyService {

    private final ClassTuitionPolicyRepository policyRepository;
    private final EduscribProperties properties;
    private final ClassroomAccess access;

    /**
     * Creates a new policy version. The previous version is closed the day before; invoices already issued keep
     * their snapshot amounts.
     */
    @Transactional
    public ClassTuitionPolicy setPolicy(Long teacherId, Long classId, LocalDate classStartDate, TuitionPolicyRequest request) {
        if (request.feeModel() == FeeModel.PREPAID_PACKAGE && request.packageSessionCount() == null) {
            throw ApiException.badRequest("Vui lòng nhập số buổi của gói");
        }
        validateEarlyDiscount(request);
        Optional<ClassTuitionPolicy> latest = policyRepository.findFirstByClassIdOrderByEffectiveFromDesc(classId);
        LocalDate effectiveFrom = request.effectiveFrom() != null ? request.effectiveFrom()
                : latest.isPresent() ? LocalDate.now(properties.zoneId()) : classStartDate;

        if (latest.isPresent()) {
            ClassTuitionPolicy current = latest.get();
            if (!effectiveFrom.isAfter(current.getEffectiveFrom())) {
                // Same start date (or earlier): replace the latest version instead of stacking a new one.
                apply(current, request);
                current.setEffectiveFrom(effectiveFrom);
                return current;
            }
            current.setEffectiveUntil(effectiveFrom.minusDays(1));
        }
        ClassTuitionPolicy policy = new ClassTuitionPolicy();
        policy.setTeacherId(teacherId);
        policy.setClassId(classId);
        policy.setEffectiveFrom(effectiveFrom);
        apply(policy, request);
        return policyRepository.save(policy);
    }

    /** Policy in effect today, or the latest one when none covers today. */
    @Transactional(readOnly = true)
    public Optional<ClassTuitionPolicy> currentPolicy(Long classId) {
        return policyRepository.findEffective(classId, LocalDate.now(properties.zoneId()))
                .or(() -> policyRepository.findFirstByClassIdOrderByEffectiveFromDesc(classId));
    }

    /**
     * {@link #currentPolicy(Long)} for many classes in one query: classId → policy in force today, else the version
     * with the latest effective date. Classes without any policy are absent from the map.
     */
    @Transactional(readOnly = true)
    public Map<Long, ClassTuitionPolicy> currentPolicies(Collection<Long> classIds) {
        Map<Long, ClassTuitionPolicy> result = new HashMap<>();
        if (classIds.isEmpty()) {
            return result;
        }
        LocalDate today = LocalDate.now(properties.zoneId());
        // Rows come newest first: the first covering version wins, the first version overall is the fallback
        Map<Long, ClassTuitionPolicy> latest = new HashMap<>();
        for (ClassTuitionPolicy p : policyRepository.findByClassIdInOrderByEffectiveFromDesc(classIds)) {
            latest.putIfAbsent(p.getClassId(), p);
            boolean inForce = !p.getEffectiveFrom().isAfter(today)
                    && (p.getEffectiveUntil() == null || !p.getEffectiveUntil().isBefore(today));
            if (inForce) {
                result.putIfAbsent(p.getClassId(), p);
            }
        }
        latest.forEach(result::putIfAbsent);
        return result;
    }

    /** Maps a policy to its DTO; null-safe. */
    public static TuitionPolicyResponse toResponse(ClassTuitionPolicy p) {
        return p == null ? null : new TuitionPolicyResponse(p.getId(), p.getFeeModel(), p.getFeeAmount(),
                p.getPackageSessionCount(), p.isChargesUnexcusedAbsence(), p.isChargesExcusedAbsence(),
                p.getPaymentDueDays(), p.getEffectiveFrom(), p.getEarlyDiscountType(), p.getEarlyDiscountValue(),
                p.getEarlyDiscountDays());
    }

    /**
     * Copies the current policy of another class of the teacher onto this class (new version from today, or from the
     * class start when it has no policy yet); 404 when either class belongs to another teacher.
     */
    @Transactional
    public TuitionPolicyResponse copyPolicy(Long teacherId, Long classId, Long sourceClassId) {
        Classroom target = access.requireClass(teacherId, classId);
        access.requireClass(teacherId, sourceClassId);
        ClassTuitionPolicy source = currentPolicy(sourceClassId)
                .orElseThrow(() -> ApiException.badRequest("Lớp nguồn chưa có cấu hình học phí"));
        TuitionPolicyRequest request = new TuitionPolicyRequest(source.getFeeModel(), source.getFeeAmount(),
                source.getPackageSessionCount(), source.isChargesUnexcusedAbsence(), source.isChargesExcusedAbsence(),
                source.getPaymentDueDays(), null, source.getEarlyDiscountType(), source.getEarlyDiscountValue(),
                source.getEarlyDiscountDays());
        return toResponse(setPolicy(teacherId, classId, target.getStartDate(), request));
    }

    /** Early-payment discount fields must be all set or all empty; a percentage is at most 100. */
    private static void validateEarlyDiscount(TuitionPolicyRequest request) {
        boolean any = request.earlyDiscountType() != null || request.earlyDiscountValue() != null
                || request.earlyDiscountDays() != null;
        boolean all = request.earlyDiscountType() != null && request.earlyDiscountValue() != null
                && request.earlyDiscountDays() != null;
        if (any && !all) {
            throw ApiException.badRequest("Ưu đãi đóng sớm cần đủ: hình thức giảm, mức giảm và số ngày");
        }
        if (all && request.earlyDiscountType() == ClassTuitionPolicy.DiscountType.PERCENTAGE && request.earlyDiscountValue() > 100) {
            throw ApiException.badRequest("Phần trăm ưu đãi tối đa 100%");
        }
    }

    /** Copies request fields onto a policy; package size only for prepaid classes, due days default to 7. */
    private static void apply(ClassTuitionPolicy policy, TuitionPolicyRequest request) {
        policy.setFeeModel(request.feeModel());
        policy.setFeeAmount(request.feeAmount());
        policy.setPackageSessionCount(request.feeModel() == FeeModel.PREPAID_PACKAGE ? request.packageSessionCount() : null);
        policy.setChargesUnexcusedAbsence(request.chargesUnexcusedAbsence());
        policy.setChargesExcusedAbsence(request.chargesExcusedAbsence());
        policy.setPaymentDueDays(request.paymentDueDays() != null ? request.paymentDueDays() : 7);
        policy.setEarlyDiscountType(request.earlyDiscountType());
        policy.setEarlyDiscountValue(request.earlyDiscountValue());
        policy.setEarlyDiscountDays(request.earlyDiscountDays());
    }
}
