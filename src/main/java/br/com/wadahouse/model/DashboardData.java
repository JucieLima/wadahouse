package br.com.wadahouse.model;

import java.time.*;
import java.util.*;

/** Projeção de leitura; valores nulos indicam indicadores fora da permissão do titular. */
public record DashboardData(String institution, String userName, boolean personal,
        LocalDate today, Instant loadedAt, ZoneId zone, int days, Set<Permission> permissions,
        Long activeStudents, Long activeClasses, Long activeSchedules, Long presences,
        LocalDate knownSince, List<DailyPresence> daily, List<BeltCount> belts,
        List<AgendaItem> agenda, List<RecentActivity> activities) {
    public DashboardData {
        permissions=Set.copyOf(permissions);daily=List.copyOf(daily);belts=List.copyOf(belts);
        agenda=List.copyOf(agenda);activities=List.copyOf(activities);
    }
    public LocalDate from(){return today.minusDays(days-1L);}
    public boolean can(Permission permission){return permissions.contains(permission);}
    public record DailyPresence(LocalDate date, Long count) { }
    public record BeltCount(Belt belt, long count, double percentage) {
        public String name(){return belt==null?"Não informada":belt.toString();}
    }
    public record AgendaItem(long id, LocalTime start, LocalTime end, String className, String teacher,
            TrainingSession.Status status, TrainingSession.Type type, long presences) { }
    public record RecentActivity(long sessionId, String className, String action, boolean attendance, Instant at) { }
}
