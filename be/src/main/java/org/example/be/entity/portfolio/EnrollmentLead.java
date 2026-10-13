package org.example.be.entity.portfolio;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

/** Sign-up request left on the public teacher page /t/:slug. */
@Getter
@Setter
@Entity
@Table(schema = "classroom", name = "enrollment_leads")
public class EnrollmentLead extends BaseEntity {

    public enum Status { NEW, CONTACTED, ENROLLED, DROPPED }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "class_id")
    private Long classId;

    @Column(name = "contact_name", nullable = false, length = 150)
    private String contactName;

    @Column(name = "student_name", length = 150)
    private String studentName;

    @Column(name = "phone_number", length = 20)
    private String phoneNumber;

    @Column(length = 254)
    private String email;

    @Column(columnDefinition = "text")
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(name = "lead_status", nullable = false, length = 20)
    private Status leadStatus = Status.NEW;

    @Column(name = "teacher_note", columnDefinition = "text")
    private String teacherNote;

    /** Student profile created from this enquiry, if any. */
    @Column(name = "converted_student_id")
    private Long convertedStudentId;
}
