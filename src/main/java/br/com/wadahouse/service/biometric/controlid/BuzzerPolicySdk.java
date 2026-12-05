package br.com.wadahouse.service.biometric.controlid;

import CIDBio.*;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Guard immediately before the SDK delegate, also used with mocked SDKs in regressions. */
final class BuzzerPolicySdk implements ControlIdSdk {
    private static final Logger log = LoggerFactory.getLogger(BuzzerPolicySdk.class);
    private final ControlIdSdk delegate;
    private final BuzzerMode mode;
    private final java.util.concurrent.atomic.AtomicLong writeAttempts = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong nativeWrites = new java.util.concurrent.atomic.AtomicLong();

    long writeAttempts() { return writeAttempts.get(); }
    long nativeWrites() { return nativeWrites.get(); }
    BuzzerMode mode() { return mode; }

    BuzzerPolicySdk(ControlIdSdk delegate, BuzzerMode mode) {
        this.delegate = Objects.requireNonNull(delegate);
        this.mode = Objects.requireNonNull(mode);
        log.info("Política BUZZER_ON: modo={}", mode);
    }

    private String origin() {
        return StackWalker.getInstance().walk(frames -> frames
                .filter(f -> !f.getClassName().equals(BuzzerPolicySdk.class.getName()))
                .limit(3).map(f -> f.getClassName()+"."+f.getMethodName()).collect(Collectors.joining(" <- ")));
    }

    private ParameterResult read(java.util.function.Supplier<ParameterResult> action) {
        var at = OffsetDateTime.now();
        String origin = origin();
        try {
            var result = action.get();
            log.info("BUZZER_ON leitura dataHora={} modo={} origem={} solicitado=consulta retCode={} valor={}",
                    at, mode, origin, result == null ? null : result.getRetCode(), result == null ? null : result.getValue());
            return result;
        } catch (RuntimeException | LinkageError failure) {
            log.warn("BUZZER_ON leitura dataHora={} modo={} origem={} retCode=SEM_RETORNO excecao={}", at, mode, origin, failure.getClass().getSimpleName());
            throw failure;
        }
    }

    @Override public ParameterResult getBuzzer() { return read(delegate::getBuzzer); }
    @Override public ParameterResult getParameter(ConfigParam parameter) {
        return parameter == ConfigParam.BUZZER_ON ? read(() -> delegate.getParameter(parameter)) : delegate.getParameter(parameter);
    }
    @Override public RetCode setBuzzer(String value) {
        writeAttempts.incrementAndGet();
        var at = OffsetDateTime.now();
        String origin = origin();
        if (mode == BuzzerMode.PASSIVE) {
            log.warn("BUZZER_ON escrita BLOQUEADA dataHora={} modo={} origem={} solicitado={} retCode=NAO_EXECUTADO", at, mode, origin, value);
            throw new IllegalStateException("Escrita de BUZZER_ON bloqueada pelo modo PASSIVE.");
        }
        try {
            nativeWrites.incrementAndGet();
            var code = delegate.setBuzzer(value);
            log.info("BUZZER_ON escrita dataHora={} modo={} origem={} solicitado={} retCode={}", at, mode, origin, value, code);
            return code;
        } catch (RuntimeException | LinkageError failure) {
            log.warn("BUZZER_ON escrita dataHora={} modo={} origem={} solicitado={} retCode=SEM_RETORNO excecao={}", at, mode, origin, value, failure.getClass().getSimpleName());
            throw failure;
        }
    }

    @Override public RetCode setSerialPort(String port) { return delegate.setSerialPort(port); }
    @Override public RetCode initialize() { return delegate.initialize(); }
    @Override public RetCode terminate() { return delegate.terminate(); }
    @Override public DeviceInfo information() { return delegate.information(); }
    @Override public TemplateIDs templateIds() { return delegate.templateIds(); }
    @Override public RetCode enroll(long id) { return delegate.enroll(id); }
    @Override public RetCode deleteTemplate(long id) { return delegate.deleteTemplate(id); }
    @Override public IdentifyResult identify() { return delegate.identify(); }
    @Override public Template template(long id) { return delegate.template(id); }
    @Override public MatchResult matchTemplates(String first, String second) { return delegate.matchTemplates(first, second); }
    @Override public Template captureTemplate() { return delegate.captureTemplate(); }
    @Override public RetCode saveTemplate(long id, String template) { return delegate.saveTemplate(id, template); }
    @Override public RetCode checkFingerprint(){return delegate.checkFingerprint();}
    @Override public Template mergeTemplates(String a,String b,String c){return delegate.mergeTemplates(a,b,c);}
    @Override public MatchResult matchTemplateById(long id, String template) { return delegate.matchTemplateById(id, template); }
    @Override public RetCode cancelCapture() { return delegate.cancelCapture(); }
}
