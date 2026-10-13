package org.example.be.service.classroom;

import java.util.Collection;

/** Published inside the attendance transaction so other modules (prepaid packages) can react. */
public record AttendanceChangedEvent(Collection<Long> enrollmentIds) {
}
