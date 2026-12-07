package br.com.wadahouse.service;

import br.com.wadahouse.model.Permission;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Service;

/** Single operational entry point for the reader. The monitor, enrollment, diagnostic and
 * maintenance flows all reach the device through this coordination; there is no second worker and
 * no second reservation. Database rules stay in StudentBiometricService and ClassAttendanceService. */
@Service
public final class BiometricDeviceManager {
    public static final String ENROLLMENT = "cadastro de digital";
    public static final String MAINTENANCE = "manutenção do leitor";
    public static final String DIAGNOSTIC = "diagnóstico do leitor";

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(BiometricDeviceManager.class);
    private static final long HANDOFF_TIMEOUT_MS = 45_000;

    /** The operator abandoned the request while waiting for the reader. Never an error sound. */
    public static final class OperationCanceled extends RuntimeException {
        public OperationCanceled() { super("Solicitação cancelada. Nenhuma operação no leitor foi iniciada."); }
    }

    public record DeviceSnapshot(boolean enabled, BiometricAttendanceMonitor.State state, String message,
            String model, String firmware, String serial, String port, String sdkVersion,
            String captureTimeout, String buzzer, String mode, int templateCount, Instant queriedAt) { }

    private final BiometricAttendanceMonitor monitor;
    private final StudentBiometricService biometrics;
    private final AuthorizationService auth;
    private final AcademicTime time;
    private volatile DeviceSnapshot lastSnapshot;
    private volatile boolean cancelRequested;
    private int exclusiveDepth;

    public BiometricDeviceManager(BiometricAttendanceMonitor monitor, StudentBiometricService biometrics,
            AuthorizationService auth, AcademicTime time) {
        this.monitor = monitor; this.biometrics = biometrics; this.auth = auth; this.time = time;
    }

    /** Called on a background task. Suspends capture cycles, waits for the native gate to be truly
     * released, runs the operation and resumes monitoring exactly when it is still enabled.
     * Nested calls reuse the same handoff: an inner inspection never releases or restarts the
     * monitor while an outer exclusive operation is still querying the same reader. */
    public synchronized <T> T exclusive(String purpose, Callable<T> work, BooleanSupplier canceled) {
        auth.require(Permission.MANAGE_BIOMETRICS);
        if (exclusiveDepth > 0) {
            if (cancelRequested || (canceled != null && canceled.getAsBoolean())) throw new OperationCanceled();
            try { return work.call(); }
            catch (RuntimeException failure) { throw failure; }
            catch (Exception failure) { throw new IllegalStateException("Não foi possível concluir a operação biométrica.", failure); }
        }
        exclusiveDepth++;
        cancelRequested = false;
        boolean acquired = false;
        long requestedAt=System.nanoTime();
        try {
            CompletableFuture<Void> ready = monitor.prepareExclusive(purpose);
            awaitHandoff(ready, canceled);
            acquired = true;
            log.info("Acesso exclusivo recebido após {} ms; finalidade={}; estado={}",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-requestedAt),purpose,monitor.snapshot().state());
            if (cancelRequested || (canceled != null && canceled.getAsBoolean())) throw new OperationCanceled();
            biometrics.ensureConnected();
            return work.call();
        } catch (OperationCanceled failure) {
            if (!acquired) {log.warn("Solicitação exclusiva encerrada sem aquisição após {} ms; estado={}; motivo={}",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-requestedAt),monitor.snapshot().state(),failure.getClass().getSimpleName());monitor.cancelExclusiveRequest();}
            throw failure;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            if (!acquired) monitor.cancelExclusiveRequest();
            throw new IllegalStateException("Solicitação interrompida. Nenhuma operação no leitor foi iniciada.", failure);
        } catch (RuntimeException failure) {
            if (!acquired) {log.warn("Solicitação exclusiva encerrada sem aquisição após {} ms; estado={}; motivo={}",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-requestedAt),monitor.snapshot().state(),failure.getClass().getSimpleName());monitor.cancelExclusiveRequest();}
            throw failure;
        } catch (Exception failure) {
            if (!acquired) monitor.cancelExclusiveRequest();
            throw new IllegalStateException("Não foi possível concluir a operação biométrica.", failure);
        } finally {
            exclusiveDepth--;
            // Only the outermost operation that actually received the gate may resume monitoring.
            if (acquired) monitor.finishExclusive();
        }
    }

    private void awaitHandoff(CompletableFuture<Void> ready, BooleanSupplier canceled) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(HANDOFF_TIMEOUT_MS);
        while (!ready.isDone()) {
            if (cancelRequested || (canceled != null && canceled.getAsBoolean()))
                throw new OperationCanceled();
            if (System.nanoTime() >= deadline)
                throw new IllegalStateException("O leitor não concluiu a operação anterior a tempo. Tente novamente; o monitoramento permanece ativo.");
            Thread.sleep(50);
        }
        // The monitor releases the service gate before completing the handoff. Wait for the same
        // gate to be visibly free so a connection attempt already in flight cannot overlap.
        while (!biometrics.gateFree()) {
            if (System.nanoTime() >= deadline)
                throw new IllegalStateException("O leitor ainda está ocupado. Aguarde a operação atual terminar.");
            Thread.sleep(20);
        }
    }

    /** Cancels only a pending request; an active native capture belongs to its own operation. */
    public void cancelRequest() { cancelRequested = true; }

    /** Last real query, not a cached value presented as current. */
    public DeviceSnapshot snapshot() {
        var live = monitor.snapshot();
        var current = lastSnapshot;
        if (current == null) return new DeviceSnapshot(biometrics.enabled(), live.state(), live.message(),
                null, null, null, null, null, null, null, null, 0, null);
        return new DeviceSnapshot(biometrics.enabled(), live.state(), live.message(), current.model(),
                current.firmware(), current.serial(), current.port(), current.sdkVersion(), current.captureTimeout(),
                current.buzzer(), current.mode(), current.templateCount(), current.queriedAt());
    }

    /** Current state plus real device data. No templates, samples or academic records are exposed. */
    public DeviceSnapshot refresh() { return exclusive(MAINTENANCE, this::readDevice, () -> false); }

    /** Inventory read through the same handoff, keeping the status snapshot aligned with the device. */
    public StudentBiometricService.Inventory inspect() {
        return exclusive(MAINTENANCE, () -> {
            var inventory = biometrics.inspect();
            lastSnapshot = snapshotOf(inventory);
            return inventory;
        }, () -> false);
    }

    private DeviceSnapshot readDevice() { return snapshotOf(biometrics.inspect()); }

    private DeviceSnapshot snapshotOf(StudentBiometricService.Inventory inventory) {
        Map<String,String> parameters = biometrics.deviceDiagnostics();
        var device = inventory.device();
        var values = new LinkedHashMap<>(parameters);
        var snapshot = new DeviceSnapshot(true, monitor.snapshot().state(), "Informações consultadas no equipamento.",
                device.model(), device.firmware(), device.serialNumber(),
                values.get("Porta serial"), values.get("SDK"), values.get("Timeout de captura"),
                values.get("Buzzer físico"), operationMode(), inventory.templates().size(), time.now());
        lastSnapshot = snapshot;
        return snapshot;
    }

    /** Positive communication check: initializes if needed and confirms the device identity. */
    public DeviceSnapshot testCommunication() { return refresh(); }

    /** Diagnostic only: no attendance, pending identification, enrollment or link change. */
    public StudentBiometricService.Identification testIdentification() {
        return exclusive(DIAGNOSTIC, biometrics::identify, () -> false);
    }

    /** Explicit reconnection, used only by the technical action. Normal transitions keep the session. */
    public DeviceSnapshot reconnect() {
        return exclusive(MAINTENANCE, () -> {
            biometrics.disconnect();
            biometrics.ensureConnected();
            return readDevice();
        }, () -> false);
    }

    private String operationMode() {
        return !monitor.enabled() ? "Desabilitado"
                : monitor.exclusiveHold() ? "Operação exclusiva"
                : monitor.automaticRun() ? "Monitoramento automático" : "Pronto para identificação";
    }

    public void pauseMonitoring() {
        auth.require(Permission.MANAGE_BIOMETRICS);
        auth.require(Permission.RECORD_ATTENDANCE);
        monitor.pause();
    }

    public void resumeMonitoring() {
        auth.require(Permission.MANAGE_BIOMETRICS);
        auth.require(Permission.RECORD_ATTENDANCE);
        monitor.resume();
    }
}
