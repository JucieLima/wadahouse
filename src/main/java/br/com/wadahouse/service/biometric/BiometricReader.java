package br.com.wadahouse.service.biometric;

import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Hardware port. All work runs outside the caller thread; callbacks must use Platform.runLater for UI updates.
 * Device template IDs are independent of student database keys. Templates are sensitive; never log them.
 */
public interface BiometricReader extends AutoCloseable {
    record Information(String model, String firmware, String serialNumber) { }
    CompletableFuture<Void> initialize();
    CompletableFuture<Information> information();
    CompletableFuture<Set<Long>> templateIds();
    CompletableFuture<Void> enroll(long templateId);
    default CompletableFuture<String> exportTemplate(long id) { return CompletableFuture.failedFuture(new IllegalStateException("Extração de template indisponível neste leitor.")); }
    default CompletableFuture<String> templateCompatibility() { return CompletableFuture.failedFuture(new IllegalStateException("Formato de template indisponível neste leitor.")); }
    CompletableFuture<Void> deleteTemplate(long templateId);
    CompletableFuture<OptionalLong> identify();
    record TimedIdentification(OptionalLong templateId, java.time.Instant identifiedAt) { }
    /** Adapters should stamp in their native task, before publishing completion. */
    default CompletableFuture<TimedIdentification> identifyTimed(java.util.function.Supplier<java.time.Instant> clock) {
        return identify().thenApply(id -> new TimedIdentification(id,clock.get()));
    }
    CompletableFuture<Void> cancelCapture();
    /** Real, current equipment parameters for the diagnostic section. Never returns templates or samples.
     * Adapters that do not expose parameters simply report no values. */
    default java.util.Map<String,String> diagnostics(){return java.util.Map.of();}
    /** Ends a connection without destroying the adapter, allowing explicit reconnection. */
    default CompletableFuture<Void> disconnect() {
        return CompletableFuture.failedFuture(new IllegalStateException("Este leitor não oferece desconexão reutilizável."));
    }
    CompletableFuture<Void> closeAsync();
    @Override void close();
}
