package org.example.be.repository.grading;

import org.example.be.entity.grading.ClassGradeSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassGradeSettingsRepository extends JpaRepository<ClassGradeSettings, Long> {
}
