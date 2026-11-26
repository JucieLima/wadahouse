package br.com.wadahouse.service;

import java.util.concurrent.atomic.AtomicBoolean;

/** Internal, single-use evidence. Only the service layer can issue it after a reader result.
 * No native SDK types or biometric samples enter the academic domain. */
final class BiometricIdentification {
    final String serial;
    final long templateId;
    final java.time.Instant identifiedAt;
    private final Runnable validation;
    private final AtomicBoolean used = new AtomicBoolean();

    BiometricIdentification(String serial, long templateId, java.time.Instant identifiedAt,Runnable validation) {
        this.serial = serial; this.templateId = templateId; this.identifiedAt=identifiedAt;this.validation = validation;
    }
    void consume() {
        if (!used.compareAndSet(false, true)) throw new SecurityException("Identificação já utilizada. Apresente a digital novamente.");
        validate();
    }
    void validate() { validation.run(); }
}
