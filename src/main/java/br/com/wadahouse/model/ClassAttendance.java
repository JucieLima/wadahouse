package br.com.wadahouse.model;
import java.time.Instant;
public record ClassAttendance(long id,long sessionId,long studentId,Status status,Source source,
        Instant recordedAt,long recordedBy,String justification,boolean exceptional,long revision,Instant updatedAt) {
    public enum Status { PRESENT, ABSENT }
    public enum Source { MANUAL, BIOMETRIC }
}
