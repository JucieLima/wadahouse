package br.com.wadahouse.model;

import java.time.Instant;

public record ClassTeacher(long id, long classId, long userId, boolean responsible, Instant assignedAt, Instant endedAt) {
    public boolean active() { return endedAt == null; }
}
