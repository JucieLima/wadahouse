package br.com.wadahouse.model;

import java.time.*;

/** Recurring local timetable, never a realized lesson. Superseded rows remain available for future lessons. */
public record ClassSchedule(long id, long classId, DayOfWeek day, LocalTime start, LocalTime end,
                            boolean active, Instant createdAt, Instant endedAt, Long supersedesId, Instant deletedAt) { }
