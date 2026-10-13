package org.example.be.support;

import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.service.AuthService;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.ClassRequest;
import org.example.be.dto.classroom.ClassroomDtos.WeeklySlotRequest;
import org.example.be.service.classroom.ClassroomService;
import org.example.be.auth.security.JwtService;
import org.example.be.dto.finance.FinanceDtos.TuitionPolicyRequest;
import org.example.be.entity.finance.FeeModel;
import org.example.be.dto.user.StudentDtos.CreateStudentRequest;
import org.example.be.dto.user.StudentDtos.EnrollRequest;
import org.example.be.entity.user.Student;
import org.example.be.entity.user.TeacherStudent;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherStudentRepository;
import org.example.be.service.user.TeacherStudentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/**
 * Full-stack tests against the local PostgreSQL database "eduscrib_test" (Flyway migrates it on start).
 * Every test runs in a transaction that is rolled back. Requires DB_PASSWORD (and optionally TEST_DB_URL).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected JwtService jwtService;
    @Autowired
    protected AuthService authService;
    @Autowired
    protected ClassroomService classroomService;
    @Autowired
    protected TeacherStudentService teacherStudentService;
    @Autowired
    protected StudentRepository studentRepository;
    @Autowired
    protected TeacherStudentRepository teacherStudentRepository;

    /** Creates a teacher account with a profile; returns the user id. */
    protected Long createTeacher(String name) {
        User user = authService.createUser(UserRole.TEACHER, "gv-" + UUID.randomUUID() + "@test.local", null, "Password#123");
        authService.createTeacherProfile(user.getId(), name);
        return user.getId();
    }

    /** Returns [userId, studentId]. */
    protected Long[] createStudentAccount(String displayName) {
        String username = "hv" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        User user = authService.createUser(UserRole.STUDENT, null, username, "Password#123");
        Student student = new Student();
        student.setUserId(user.getId());
        student.setDisplayName(displayName);
        return new Long[]{user.getId(), studentRepository.save(student).getId()};
    }

    /** Creates a class with Monday and Thursday 18:00–19:30 slots and the given fee policy. */
    protected ClassDetailResponse createClass(Long teacherId, String name, FeeModel feeModel, long fee, LocalDate startDate) {
        return classroomService.createClass(teacherId, new ClassRequest(name, "Toán", "Lớp 6", null, null, 20, null,
                startDate, null, true, true, true,
                List.of(new WeeklySlotRequest(1, LocalTime.of(18, 0), LocalTime.of(19, 30)),
                        new WeeklySlotRequest(4, LocalTime.of(18, 0), LocalTime.of(19, 30))),
                new TuitionPolicyRequest(feeModel, fee, null, false, false, 7, null)));
    }

    /** Creates a teacher-managed student enrolled in the class; returns the student id. */
    protected Long createManagedStudent(Long teacherId, String name, Long classId) {
        return teacherStudentService.createStudent(teacherId, new CreateStudentRequest(name, null, null, classId, true, null)).id();
    }

    /** Links a student account to the teacher and enrolls it in the class. */
    protected void enrollAccount(Long teacherId, Long studentId, Long classId) {
        enrollAccount(teacherId, studentId, classId, null);
    }

    /** Same as {@link #enrollAccount(Long, Long, Long)} with an explicit enrollment date (null = today). */
    protected void enrollAccount(Long teacherId, Long studentId, Long classId, LocalDate enrolledOn) {
        if (!teacherStudentRepository.existsByTeacherIdAndStudentId(teacherId, studentId)) {
            TeacherStudent relation = new TeacherStudent();
            relation.setTeacherId(teacherId);
            relation.setStudentId(studentId);
            teacherStudentRepository.save(relation);
        }
        teacherStudentService.enroll(teacherId, classId, new EnrollRequest(studentId, enrolledOn));
    }

    /** Authorization header value with a fresh access token for the user. */
    protected String bearer(Long userId, UserRole role) {
        return "Bearer " + jwtService.createAccessToken(userId, role);
    }
}
