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

    /**
     * Cleans a typed name but keeps its letter case (for storing and display): NFC, invisible format characters
     * (zero-width space/joiner, BOM, soft hyphen…) removed, whitespace collapsed to single spaces, trimmed; null becomes empty.
     */
    public static String cleanName(String name) {
        if (name == null) {
            return "";
        }
        String nfc = Normalizer.normalize(name, Normalizer.Form.NFC).replaceAll("\\p{Cf}", "");
        return nfc.replaceAll("[\\s\\p{Z}]+", " ").trim();
    }

    /** Normalizes a name for comparison: {@link #cleanName} then lower case; null becomes empty. */
    public static String normalizeName(String name) {
        return cleanName(name).toLowerCase(Locale.ROOT);
    }

    /**
     * The id of the single student currently enrolled in the test's assigned classes whose normalized name equals the
     * given name, or null when there is none or more than one (or the test has no assigned class).
     */
    public Long findUniqueStudent(Test test, String name) {
        String taker = normalizeName(name);
        Set<Long> classIds = TestTakingService.assignedClasses(test);
        if (taker.isEmpty() || classIds.isEmpty()) {
            return null;
        }
        List<Long> studentIds = classIds.stream()
                .flatMap(classId -> enrollmentRepository.findCurrentByClassId(classId).stream())
                .map(ClassEnrollment::getStudentId).distinct().toList();
        List<Long> matches = studentRepository.findAllById(studentIds).stream()
                .filter(s -> s.getDeletedAt() == null)
                .filter(s -> normalizeName(s.getDisplayName()).equals(taker))
                .map(Student::getId).collect(Collectors.toList());
        return matches.size() == 1 ? matches.getFirst() : null;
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
        Long studentId = findUniqueStudent(test, attempt.getTakerName());
        if (studentId == null) {
            return false;
        }
        attempt.setMatchedStudentId(studentId);
        attempt.setMatchedByUserId(null);
        return true;
    }
}
