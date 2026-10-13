package org.example.be.service.classroom;

import lombok.RequiredArgsConstructor;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassSessionRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.exception.ApiException;
import org.springframework.stereotype.Component;

/**
 * Tenant guard: loads teacher-owned rows or fails with 404 (never reveals that another teacher's row exists).
 */
@Component
@RequiredArgsConstructor
public class ClassroomAccess {

    private final ClassroomRepository classroomRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassSessionRepository sessionRepository;

    /** Loads a class owned by the teacher; 404 otherwise so ids of other tenants are not revealed. */
    public Classroom requireClass(Long teacherId, Long classId) {
        return classroomRepository.findByIdAndTeacherIdAndDeletedAtIsNull(classId, teacherId)
                .orElseThrow(() -> ApiException.notFound("lớp học"));
    }

    /** Loads an enrollment owned by the teacher; 404 otherwise. */
    public ClassEnrollment requireEnrollment(Long teacherId, Long enrollmentId) {
        return enrollmentRepository.findByIdAndTeacherIdAndDeletedAtIsNull(enrollmentId, teacherId)
                .orElseThrow(() -> ApiException.notFound("học viên trong lớp"));
    }

    /** Loads a session owned by the teacher; 404 otherwise. */
    public ClassSession requireSession(Long teacherId, Long sessionId) {
        return sessionRepository.findByIdAndTeacherIdAndDeletedAtIsNull(sessionId, teacherId)
                .orElseThrow(() -> ApiException.notFound("buổi học"));
    }
}
