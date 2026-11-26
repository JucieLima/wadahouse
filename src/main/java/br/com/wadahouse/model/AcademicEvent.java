package br.com.wadahouse.model;
import java.time.Instant;
public record AcademicEvent(long id,long sessionId,Long studentId,long actorId,String action,
        String previousValue,String newValue,String justification,Instant occurredAt) { }
