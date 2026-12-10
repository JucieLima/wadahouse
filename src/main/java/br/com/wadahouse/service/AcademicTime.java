package br.com.wadahouse.service;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
@Component
public class AcademicTime {
    private final ZoneId zone;
    public AcademicTime(@Value("${wadahouse.academy-zone:America/Fortaleza}") String zone) { this.zone=ZoneId.of(zone); }
    public long monotonicNanos() { return System.nanoTime(); }
    public Instant now() { return Instant.now(); }
    public LocalDate today() { return LocalDate.now(zone); }
    public Instant at(LocalDate date,LocalTime time) { return date.atTime(time).atZone(zone).toInstant(); }
    public LocalDate date(Instant instant) { return instant.atZone(zone).toLocalDate(); }
    public ZoneId zone() { return zone; }
}
