package br.com.wadahouse.service;

import br.com.wadahouse.model.TrainingSession;
import java.time.*;

/** Inclusive boundaries, calculated in nanoseconds without truncating minutes. */
public record CollectionWindow(Instant from, Instant through) {
    public static CollectionWindow of(TrainingSession lesson, AcademicTime time, int percent) {
        if (percent < 1 || percent > 100) throw new IllegalArgumentException("Informe uma tolerância de 1 a 100%.");
        Instant start = time.at(lesson.date(), lesson.start());
        long nanos = Duration.between(start, time.at(lesson.date(), lesson.end())).toNanos();
        return new CollectionWindow(start.minus(Duration.ofMinutes(15)), start.plusNanos(nanos / 100 * percent));
    }
    public boolean contains(Instant instant) { return !instant.isBefore(from) && !instant.isAfter(through); }
}
