package br.com.wadahouse.model;

import java.time.Instant;

public record TrainingClass(Long id, String name, String description, String modality, String level,
                            Integer capacity, boolean active, Instant createdAt, Instant updatedAt) { }
