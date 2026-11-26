package br.com.wadahouse.model;

import java.time.Instant;

public record ClassEnrollment(long id, long classId, long studentId, Instant enrolledAt, Instant endedAt, String notes) {
    public boolean active() { return endedAt == null; }
}
