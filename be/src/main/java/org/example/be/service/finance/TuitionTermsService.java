package org.example.be.service.finance;

import lombok.RequiredArgsConstructor;
import org.example.be.config.EduscribProperties;
import org.example.be.entity.finance.ClassTuitionPolicy;
import org.example.be.repository.finance.ClassTuitionPolicyRepository;
import org.example.be.repository.finance.EnrollmentTuitionOverrideRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;

/** Resolves the tuition rule of one student (class policy + per-student override). */
@Service
@RequiredArgsConstructor
public class TuitionTermsService {

    private final ClassTuitionPolicyRepository policyRepository;
    private final EnrollmentTuitionOverrideRepository overrideRepository;
    private final EduscribProperties properties;

    /** Class policy in effect on the date, or the latest one when none covers it. */
    @Transactional(readOnly = true)
    public Optional<ClassTuitionPolicy> policyAt(Long classId, LocalDate date) {
        return policyRepository.findEffective(classId, date)
                .or(() -> policyRepository.findFirstByClassIdOrderByEffectiveFromDesc(classId));
    }

    /** Effective tuition terms of an enrollment on the date. */
    @Transactional(readOnly = true)
    public Optional<TuitionTerms> termsAt(Long classId, Long enrollmentId, LocalDate date) {
        return policyAt(classId, date)
                .map(policy -> TuitionTerms.of(policy, overrideRepository.findByEnrollmentId(enrollmentId).orElse(null)));
    }

    /** Effective tuition terms of an enrollment today. */
    @Transactional(readOnly = true)
    public Optional<TuitionTerms> currentTerms(Long classId, Long enrollmentId) {
        return termsAt(classId, enrollmentId, LocalDate.now(properties.zoneId()));
    }
}
