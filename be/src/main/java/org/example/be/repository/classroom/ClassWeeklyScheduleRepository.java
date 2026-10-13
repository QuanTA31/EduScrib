package org.example.be.repository.classroom;

import org.example.be.entity.classroom.ClassWeeklySchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ClassWeeklyScheduleRepository extends JpaRepository<ClassWeeklySchedule, Long> {

    /** All weekly slot versions of a class (past and current), ordered by weekday and time. */
    List<ClassWeeklySchedule> findByClassIdOrderByDayOfWeekAscStartTimeAsc(Long classId);

    /** Weekly slot versions of many classes, ordered by weekday and time (batch loading for lists). */
    List<ClassWeeklySchedule> findByClassIdInOrderByDayOfWeekAscStartTimeAsc(java.util.Collection<Long> classIds);
}
