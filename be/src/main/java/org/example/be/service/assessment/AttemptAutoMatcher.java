package org.example.be.service.assessment;

import lombok.RequiredArgsConstructor;
import org.example.be.entity.assessment.Test;
import org.example.be.entity.assessment.TestAttempt;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.user.Student;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.user.StudentRepository;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Links an anonymous link attempt to a student by the typed name. Only students currently enrolled in the classes the
 * test is given to are candidates, so another teacher's students are never matched.
 */
@Component
@RequiredArgsConstructor
public class AttemptAutoMatcher {

    private final ClassEnrollmentRepository enrollmentRepository;
    private final StudentRepository studentRepository;

    /** Normalizes a name for comparison: NFC, trimmed, single spaces, lower case; null becomes empty. */
    public static String normalizeName(String name) {
        if (name == null) {
            return "";
        }
        return Normalizer.normalize(name, Normalizer.Form.NFC).trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /**
     * Matches an unlinked attempt when exactly one student of the test's assigned classes has the same normalized name.
     * Sets {@code matchedStudentId} and leaves {@code matchedByUserId} null (null marks an automatic match). Tests without
     * assigned classes (free link) are never matched.
     *
     * @return true when the attempt was matched
     */
    public boolean tryMatch(Test test, TestAttempt attempt) {
        if (attempt.getStudentId() != null || attempt.getMatchedStudentId() != null) {
            return false;
        }
        String taker = normalizeName(attempt.getTakerName());
        Set<Long> classIds = TestTakingService.assignedClasses(test);
        if (taker.isEmpty() || classIds.isEmpty()) {
            return false;
        }
        List<Long> studentIds = classIds.stream()
                .flatMap(classId -> enrollmentRepository.findCurrentByClassId(classId).stream())
                .map(ClassEnrollment::getStudentId).distinct().toList();
        List<Long> matches = studentRepository.findAllById(studentIds).stream()
                .filter(s -> s.getDeletedAt() == null)
                .filter(s -> normalizeName(s.getDisplayName()).equals(taker))
                .map(Student::getId).collect(Collectors.toList());
        if (matches.size() != 1) {
            return false;
        }
        attempt.setMatchedStudentId(matches.getFirst());
        attempt.setMatchedByUserId(null);
        return true;
    }
}
