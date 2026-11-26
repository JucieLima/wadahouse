package br.com.wadahouse.model;
import java.time.*;
public record TrainingSession(long id,long classId,Long scheduleId,Long lineageId,LocalDate originDate,
        LocalDate date,LocalTime start,LocalTime end,Status status,Type type,long teacherId,Long replacesId,
        String notes,long revision,Instant createdAt,Instant updatedAt,long createdBy) {
    public enum Status { SCHEDULED, IN_PROGRESS, COMPLETED, CANCELLED }
    public enum Type { REGULAR, EXTRAORDINARY, REPLACEMENT }
}
