package br.com.wadahouse.model;

import java.time.Instant;

/** Reference to a template kept exclusively on the device. Contains no biometric sample. */
public record StudentBiometric(String id, long studentId, String deviceSerial, long templateId,
                               String fingerLabel, Instant createdAt) { }
