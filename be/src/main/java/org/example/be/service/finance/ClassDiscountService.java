package org.example.be.service.finance;

import lombok.RequiredArgsConstructor;
import org.example.be.service.classroom.ClassroomAccess;
import org.example.be.service.audit.AuditLogService;
import org.example.be.exception.ApiException;
import org.example.be.dto.finance.FinanceDtos.DiscountRequest;
import org.example.be.dto.finance.FinanceDtos.DiscountResponse;
import org.example.be.entity.finance.ClassDiscount;
import org.example.be.entity.finance.EnrollmentDiscount;
import org.example.be.repository.finance.ClassDiscountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Class-wide discounts ("giảm giá theo lớp"): one rule for every student of the class, applied when invoices are
 * computed (see InvoiceService). Invoices already created keep their amounts.
 */
@Service
@RequiredArgsConstructor
public class ClassDiscountService {

    private final ClassDiscountRepository discountRepository;
    private final ClassroomAccess access;
    private final AuditLogService auditLogService;
    private final TuitionTermsService termsService;

    /** Active discounts of the teacher's class, newest first; 404 for another teacher's class. */
    @Transactional(readOnly = true)
    public List<DiscountResponse> list(Long teacherId, Long classId) {
        access.requireClass(teacherId, classId);
        return discountRepository.findByClassIdAndDeletedAtIsNullOrderByValidFromDesc(classId).stream()
                .map(ClassDiscountService::toResponse).toList();
    }

    /**
     * Adds a class-wide discount (percent ≤ 100, fixed VND or free sessions) for a date range; audited. Free sessions
     * are only allowed on per-session classes (400 otherwise).
     */
    @Transactional
    public DiscountResponse add(Long teacherId, Long classId, DiscountRequest request) {
        access.requireClass(teacherId, classId);
        if (request.discountType() == EnrollmentDiscount.Type.PERCENTAGE && request.discountValue() > 100) {
            throw ApiException.badRequest("Giảm theo % không vượt quá 100");
        }
        if (request.validUntil() != null && request.validUntil().isBefore(request.validFrom())) {
            throw ApiException.badRequest("Ngày kết thúc phải sau ngày bắt đầu");
        }
        if (request.discountType() == EnrollmentDiscount.Type.FREE_SESSIONS) {
            termsService.requireFreeSessionsAllowed(classId, request.validFrom());
        }
        ClassDiscount discount = new ClassDiscount();
        discount.setTeacherId(teacherId);
        discount.setClassId(classId);
        discount.setDiscountType(request.discountType());
        discount.setDiscountValue(request.discountValue());
        discount.setReason(request.reason() == null || request.reason().isBlank() ? null : request.reason().trim());
        discount.setValidFrom(request.validFrom());
        discount.setValidUntil(request.validUntil());
        discountRepository.save(discount);
        auditLogService.record(teacherId, teacherId, "CLASS_DISCOUNT_ADDED", "class_discounts", discount.getId(), null,
                values(discount));
        return toResponse(discount);
    }

    /** Soft-deletes a class discount owned by the teacher (404 otherwise); audited. */
    @Transactional
    public void remove(Long teacherId, Long discountId) {
        ClassDiscount discount = discountRepository.findByIdAndTeacherIdAndDeletedAtIsNull(discountId, teacherId)
                .orElseThrow(() -> ApiException.notFound("giảm giá"));
        discount.setDeletedAt(Instant.now());
        auditLogService.record(teacherId, teacherId, "CLASS_DISCOUNT_REMOVED", "class_discounts", discountId, values(discount), null);
    }

    /** Audit values of a discount. */
    private static Map<String, Object> values(ClassDiscount d) {
        Map<String, Object> values = new HashMap<>();
        values.put("type", d.getDiscountType().name());
        values.put("value", d.getDiscountValue());
        values.put("reason", d.getReason());
        return values;
    }

    /** Maps a class discount to the shared discount DTO. */
    private static DiscountResponse toResponse(ClassDiscount d) {
        return new DiscountResponse(d.getId(), d.getDiscountType(), d.getDiscountValue(), d.getReason(), d.getValidFrom(),
                d.getValidUntil());
    }
}
