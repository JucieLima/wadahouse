package br.com.wadahouse.service.biometric.controlid;

import CIDBio.ConfigParam;
import CIDBio.ParameterResult;
import CIDBio.RetCode;
import br.com.wadahouse.service.biometric.BiometricException;
import br.com.wadahouse.service.biometric.BiometricReader;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.stream.Collectors;
import static br.com.wadahouse.service.biometric.BiometricException.Reason.*;

/** One SDK session per JVM (the vendor API is process-global). Captures are never queued.
 * CancelCapture is the sole intentional concurrent native call, needed to interrupt a blocking capture.
 */
public final class ControlIdBiometricReader implements BiometricReader {
    private static final Logger log = LoggerFactory.getLogger(ControlIdBiometricReader.class);
    private static final AtomicReference<ControlIdBiometricReader> OWNER = new AtomicReference<>();
    private final Object state = new Object();
    private final ControlIdSdk sdk;
    private final String serialPort;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> daemon(r, "idbio-operation"));
    private final ExecutorService canceller = Executors.newSingleThreadExecutor(r -> daemon(r, "idbio-cancel"));
    private final CompletableFuture<Void> closed = new CompletableFuture<>();
    private boolean initialized, busy, capturing, closing, cancelRequested, cancelInProgress;
    private long operationSequence;
    private final boolean buzzerEnabled;
    private final BuzzerMode buzzerMode;
    private String originalBuzzer;
    private boolean buzzerChanged;
    private String pendingEnrollmentBuzzer;

    public ControlIdBiometricReader(String serialPort) { this(serialPort,false); }
    public ControlIdBiometricReader(String serialPort,boolean buzzerEnabled){this(serialPort,buzzerEnabled,BuzzerMode.PASSIVE);}
    public ControlIdBiometricReader(String serialPort,boolean buzzerEnabled,BuzzerMode mode){this(new NativeControlIdSdk(),serialPort,buzzerEnabled,mode);}

    ControlIdBiometricReader(ControlIdSdk sdk, String serialPort) {this(sdk,serialPort,false);}
    ControlIdBiometricReader(ControlIdSdk sdk,String serialPort,boolean buzzerEnabled) {
        this(sdk,serialPort,buzzerEnabled,BuzzerMode.PASSIVE);
    }
    ControlIdBiometricReader(ControlIdSdk sdk,String serialPort,boolean buzzerEnabled,BuzzerMode mode) {
        this.buzzerEnabled=buzzerEnabled;
        this.buzzerMode=java.util.Objects.requireNonNull(mode);
        if (serialPort == null || serialPort.isBlank()) throw new IllegalArgumentException("Porta serial obrigatoria.");
        this.sdk = new BuzzerPolicySdk(sdk,mode);
        this.serialPort = serialPort.trim();
    }

    private static Thread daemon(Runnable task, String name) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }

    @Override public CompletableFuture<Void> initialize() {
        return submit("inicializar", false, () -> {
            if (initialized) { restoreEnrollmentBuzzer(); return null; }
            if (!OWNER.compareAndSet(null, this)) throw error(BUSY, "inicializar", "SESSION_IN_USE");
            try {
                log.info("Leitor Control iD: abrindo a porta serial {}", serialPort);
                check(sdk.setSerialPort(serialPort), "configurar porta");
                // ALREADY_INIT is not our session: do not adopt or terminate someone else's connection.
                check(sdk.initialize(), "inicializar");
                initialized = true;
                restoreEnrollmentBuzzer();
                configureBuzzer();
                log.info("Leitor Control iD inicializado na porta {}", serialPort);
                return null;
            } finally {
                if (!initialized) OWNER.compareAndSet(this, null);
            }
        });
    }

    private void configureBuzzer(){
        if(buzzerMode==BuzzerMode.PASSIVE)return;
        originalBuzzer=null;buzzerChanged=false;
        try {
            var original=sdk.getBuzzer();
            if(original==null || original.getRetCode()!=RetCode.SUCCESS)throw new IllegalStateException("GetParameter indisponível");
            originalBuzzer=original.getValue();
            if(!"0".equals(originalBuzzer) && !"1".equals(originalBuzzer))throw new IllegalStateException("Valor original inválido");
            log.info("BUZZER_ON original preservado: {}",originalBuzzer);
            String desired=buzzerEnabled?"1":"0";
            if(!desired.equals(originalBuzzer)){
                buzzerChanged=true; // A failed write may still have reached the device.
                check(sdk.setBuzzer(desired),"configurar buzzer");
            }
            var confirmed=sdk.getBuzzer();
            if(confirmed==null || confirmed.getRetCode()!=RetCode.SUCCESS || !desired.equals(confirmed.getValue()))
                throw new IllegalStateException("Leitura de confirmação divergente");
            var info=sdk.information();
            if(info==null)throw new IllegalStateException("Consulta após configuração indisponível");
            check(info.getRetCode(),"confirmar comunicação após buzzer");
            log.info("BUZZER_ON confirmado: {}",desired);
        }catch(RuntimeException | LinkageError failure){
            log.warn("Não foi possível confirmar a configuração do buzzer; leitor preservado: {}",failure.toString());
            restoreBuzzer();
        }
    }
    private void restoreBuzzer(){
        if(buzzerMode==BuzzerMode.PASSIVE)return;
        if(!buzzerChanged || originalBuzzer==null)return;
        try {
            check(sdk.setBuzzer(originalBuzzer),"restaurar buzzer");
            var restored=sdk.getBuzzer();
            if(restored==null || restored.getRetCode()!=RetCode.SUCCESS || !originalBuzzer.equals(restored.getValue()))
                throw new IllegalStateException("Restauração não confirmada");
            buzzerChanged=false;log.info("BUZZER_ON restaurado: {}",originalBuzzer);
        }catch(RuntimeException | LinkageError failure){log.warn("Restauração do buzzer pendente: {}",failure.toString());}
    }
    @Override public CompletableFuture<Information> information() {
        return submit("informacoes", true, () -> {
            var info = sdk.information();
            check(info.getRetCode(), "informacoes");
            return new Information(info.getModel(), info.getVersion(), info.getSerialNumber());
        });
    }

    @Override public CompletableFuture<Set<Long>> templateIds() {
        return submit("listar IDs", true, this::readIds);
    }

    private Set<Long> readIds() {
        var ids = sdk.templateIds();
        if (ids.getRetCode() == RetCode.WARNING_NO_IDS_ON_DEVICE) return Set.of();
        check(ids.getRetCode(), "listar IDs");
        if (ids.getIDs() == null) throw error(SDK_ERROR, "listar IDs", "MISSING_IDS");
        return Arrays.stream(ids.getIDs()).boxed().collect(Collectors.toUnmodifiableSet());
    }

    @Override public CompletableFuture<Void> enroll(long templateId) {
        if (templateId <= 0) return CompletableFuture.failedFuture(error(INVALID_ID, "cadastrar", "POSITIVE_ID_REQUIRED"));
        return submit("cadastrar", true, () -> {
            // Fail closed if listing is unsupported; never blindly overwrite an existing ID.
            var before=readIds();
            log.info("Cadastro template={} IDs antes={}",templateId,new java.util.TreeSet<>(before));
            if (before.contains(templateId)) throw error(ID_OCCUPIED, "cadastrar", "ID_OCCUPIED");
            String original=buzzerMode==BuzzerMode.MANAGED ? readBuzzer("antes do cadastro") : null;
            if(buzzerMode==BuzzerMode.MANAGED)pendingEnrollmentBuzzer=original;
            Throwable primary=null;
            try {
                if(buzzerMode==BuzzerMode.MANAGED && original.equals("0")){
                    writeEnrollmentBuzzer("1");
                    if(!readBuzzer("durante cadastro").equals("1"))throw error(COMMUNICATION,"habilitar buzzer","BUZZER_NOT_CONFIRMED");
                }
                var code=capture(() -> {
                    log.info("CaptureAndEnroll início dataHora={} modo={} origem=enroll template={}",java.time.OffsetDateTime.now(),buzzerMode,templateId);
                    RetCode result=null;
                    try { result=sdk.enroll(templateId);return result; }
                    finally { log.info("CaptureAndEnroll término dataHora={} modo={} origem=enroll template={} retCode={}",java.time.OffsetDateTime.now(),buzzerMode,templateId,result==null?"SEM_RETORNO":result); }
                });
                log.info("CaptureAndEnroll template={} retCode={}",templateId,code);
                check(code, "cadastrar");
                log.info("Cadastro biométrico concluído no leitor: template={}", templateId);
            }catch(RuntimeException | Error failure){primary=failure;throw failure;}
            finally {
                try {
                    awaitNativeCancellation();
                    restoreEnrollmentBuzzer();
                    log.info("Cadastro template={} IDs depois={}",templateId,new java.util.TreeSet<>(readIds()));
                }catch(RuntimeException failure){if(primary!=null)failure.addSuppressed(primary);throw failure;}
            }
            return null;
        });
    }

    @Override public CompletableFuture<String> exportTemplate(long id) {
        return submit("extrair template",true,()->{
            var first=sdk.template(id);check(first.getRetCode(),"extrair template");
            var second=sdk.template(id);check(second.getRetCode(),"confirmar template");
            if(first.getTemplate()==null || first.getTemplate().isBlank() || !first.getTemplate().equals(second.getTemplate()))
                throw error(SDK_ERROR,"extrair template","UNSTABLE_TEMPLATE");
            return first.getTemplate();
        });
    }
    @Override public boolean supportsManagedEnrollment(){return true;}
    @Override public CompletableFuture<Sample> captureSample(){
        return submit("capturar amostra",true,()->{
            var sample=capture(sdk::captureTemplate);
            log.info("CaptureImageAndTemplate cadastro: retCode={} qualidade={}",sample==null?null:sample.getRetCode(),sample==null?-1:sample.getQuality());
            check(sample==null?null:sample.getRetCode(),"capturar amostra");
            validateSample(sample.getTemplate());
            if(sample.getQuality()<0 || sample.getQuality()>100)throw error(CAPTURE,"capturar amostra","INVALID_QUALITY");
            return new Sample(sample.getTemplate(),sample.getQuality());
        });
    }
    private static void validateSample(String value){
        if(value==null || value.isBlank() || value.length()>1024*1024)throw error(SDK_ERROR,"validar template","INVALID_TEMPLATE");
        byte[] decoded=null;
        try{decoded=java.util.Base64.getDecoder().decode(value);if(decoded.length==0)throw new IllegalArgumentException();}
        catch(IllegalArgumentException e){throw error(SDK_ERROR,"validar template","INVALID_TEMPLATE");}
        finally{if(decoded!=null)Arrays.fill(decoded,(byte)0);}
    }
    @Override public CompletableFuture<Boolean> sensorFree(){return submit("verificar retirada",true,()->{
        var code=sdk.checkFingerprint();if(code==RetCode.ERROR_NO_FINGER_DETECTED)return true;
        check(code,"verificar retirada");return false;
    });}
    private boolean matched(CIDBio.MatchResult result){
        log.info("Comparação de cadastro: retCode={} score={}",result==null?null:result.getRetCode(),result==null?0:result.getScore());
        if(result!=null && result.getRetCode()==RetCode.ERROR_MATCHING)return false;
        check(result==null?null:result.getRetCode(),"comparar amostras");return true;
    }
    @Override public CompletableFuture<Boolean> matches(String a,String b){return submit("comparar amostras",true,()->{validateSample(a);validateSample(b);return matched(sdk.matchTemplates(a,b));});}
    @Override public CompletableFuture<String> merge(String a,String b,String c){return submit("mesclar amostras",true,()->{
        validateSample(a);validateSample(b);validateSample(c);var result=sdk.mergeTemplates(a,b,c);
        check(result==null?null:result.getRetCode(),"mesclar amostras");validateSample(result.getTemplate());return result.getTemplate();
    });}
    @Override public CompletableFuture<Void> saveNewTemplate(long id,String template){return submit("salvar composto",true,()->{
        if(id<=0)throw error(INVALID_ID,"salvar composto","POSITIVE_ID_REQUIRED");validateSample(template);
        if(readIds().contains(id))throw error(ID_OCCUPIED,"salvar composto","ID_OCCUPIED");
        check(sdk.saveTemplate(id,template),"salvar composto");return null;
    });}
    @Override public CompletableFuture<Boolean> matchesById(long id,String template){return submit("conferir composto por ID",true,()->{validateSample(template);return matched(sdk.matchTemplateById(id,template));});}
    @Override public CompletableFuture<String> templateCompatibility() {
        return submit("consultar formato",true,()->{
            var format=sdk.getParameter(ConfigParam.TEMPLATE_FORMAT);check(format.getRetCode(),"consultar formato");
            var info=sdk.information();check(info.getRetCode(),"consultar compatibilidade");
            if(format.getValue()==null || format.getValue().isBlank())throw error(SDK_ERROR,"consultar formato","EMPTY_FORMAT");
            return "SDK Java 1.7.0; modelo="+info.getModel()+"; firmware="+info.getVersion()+"; formato="+format.getValue();
        });
    }

    private void writeEnrollmentBuzzer(String value){
        var code=sdk.setBuzzer(value);log.info("SetParameter BUZZER_ON={} retCode={}",value,code);
        check(code,"configurar buzzer do cadastro");
    }
    private String readBuzzer(String context){
        var value=sdk.getBuzzer();
        log.info("GetParameter BUZZER_ON {} retCode={}",context,value==null?null:value.getRetCode());
        check(value==null?null:value.getRetCode(),"consultar buzzer "+context);
        if(!"0".equals(value.getValue()) && !"1".equals(value.getValue()))throw error(COMMUNICATION,"consultar buzzer","INVALID_BUZZER_VALUE");
        log.info("BUZZER_ON {}: {}",context,value.getValue());return value.getValue();
    }
    private void restoreEnrollmentBuzzer(){
        if(buzzerMode==BuzzerMode.PASSIVE)return;
        if(pendingEnrollmentBuzzer==null)return;
        try {
            // A failed SetParameter may have reached the device; the original remains pending until readback.
            if(pendingEnrollmentBuzzer.equals("0"))writeEnrollmentBuzzer("0");
            String confirmed=readBuzzer("após cadastro/recuperação");
            if(pendingEnrollmentBuzzer.equals("1") && !confirmed.equals("1")){
                writeEnrollmentBuzzer("1");confirmed=readBuzzer("após restauração do original habilitado");
            }
            if(!pendingEnrollmentBuzzer.equals(confirmed))throw error(COMMUNICATION,"restaurar buzzer","BUZZER_NOT_RESTORED");
            pendingEnrollmentBuzzer=null;
        }catch(RuntimeException | LinkageError failure){
            log.warn("Buzzer não restaurado; identificação bloqueada até recuperação da conexão.");
            throw error(COMMUNICATION,"restaurar buzzer","BUZZER_RESTORE_PENDING");
        }
    }
    private void awaitNativeCancellation(){
        boolean interrupted=false;
        synchronized(state){while(cancelInProgress){try{state.wait();}catch(InterruptedException failure){interrupted=true;}}}
        if(interrupted)Thread.currentThread().interrupt();
    }

    @Override public CompletableFuture<Void> deleteTemplate(long templateId) {
        if (templateId <= 0) return CompletableFuture.failedFuture(error(INVALID_ID, "excluir", "POSITIVE_ID_REQUIRED"));
        return submit("excluir", true, () -> {
            check(sdk.deleteTemplate(templateId), "excluir");
            return null;
        });
    }

    @Override public CompletableFuture<OptionalLong> identify() {
        return submit("identificar", true, () -> identifyInside(java.time.Instant::now).templateId());
    }

    @Override public CompletableFuture<TimedIdentification> identifyTimed(java.util.function.Supplier<java.time.Instant> clock) {
        return submit("identificar",true,()->identifyInside(clock));
    }
    private TimedIdentification identifyInside(java.util.function.Supplier<java.time.Instant> clock) {
        var result=capture(sdk::identify);
        var identifiedAt=clock.get();
        log.info("Identificação 1:N: retCode={} id={}", result.getRetCode(), result.getId());
        if(result.getRetCode()==RetCode.ERROR_NOT_IDENTIFIED)return new TimedIdentification(OptionalLong.empty(),identifiedAt);
        check(result.getRetCode(),"identificar");
        return new TimedIdentification(OptionalLong.of(result.getId()),identifiedAt);
    }

    private <T> T capture(Supplier<T> action) {
        synchronized (state) {
            if (closing) throw error(CLOSED, "capturar", "CLOSED");
            if (cancelRequested) throw error(CANCELED, "capturar", "CANCEL_REQUESTED");
            capturing = true;
        }
        try { return action.get(); }
        finally { synchronized (state) { capturing = false; } }
    }

    private <T> CompletableFuture<T> submit(String operation, boolean needsSession, Supplier<T> action) {
        synchronized (state) {
            if (closing) return CompletableFuture.failedFuture(error(CLOSED, operation, "CLOSED"));
            if (busy) return CompletableFuture.failedFuture(error(BUSY, operation, "OPERATION_IN_PROGRESS"));
            if (needsSession && !initialized)
                return CompletableFuture.failedFuture(error(NOT_INITIALIZED, operation, "NOT_INITIALIZED"));
            busy = true;
            cancelRequested = false;
            operationSequence++;
            var future = new CompletableFuture<T>();
            long started = System.nanoTime();
            worker.execute(() -> {
                T value = null;
                Throwable failure = null;
                try {
                    synchronized (state) {
                        if (closing) throw error(CLOSED, operation, "CLOSED");
                    }
                    if(pendingEnrollmentBuzzer!=null && !operation.equals("inicializar") && !operation.equals("desconectar"))
                        throw error(COMMUNICATION,operation,"BUZZER_RESTORE_PENDING");
                    value = action.get();
                } catch (LinkageError e) {
                    log.error("Biblioteca biométrica ausente ou incompatível. Execute o diagnóstico da instalação.",e);
                    failure = error(NATIVE_LIBRARY, operation, "NATIVE_LOAD_OR_LINK_FAILED");
                } catch (Throwable e) {
                    if(pendingEnrollmentBuzzer==null && operation.equals("identificar") && e instanceof BiometricException bio
                            && bio.reason()!=TIMEOUT && bio.reason()!=CAPTURE && bio.reason()!=CANCELED)restoreBuzzer();
                    failure = e;
                } finally {
                    boolean shouldClose;
                    boolean interrupted = false;
                    synchronized (state) {
                        capturing = false;
                        // Keep the operation reserved until a concurrent native cancellation returns.
                        while (cancelInProgress) {
                            try { state.wait(); }
                            catch (InterruptedException e) { interrupted = true; }
                        }
                        busy = false;
                        shouldClose = closing;
                    }
                    if (shouldClose) finishClose();
                    if (interrupted) Thread.currentThread().interrupt();
                }
                T result = value;
                Throwable problem = failure;
                long elapsedMillis = (System.nanoTime() - started) / 1_000_000;
                if (problem == null) log.debug("Operação nativa '{}' concluída em {} ms", operation, elapsedMillis);
                else log.debug("Operação nativa '{}' falhou em {} ms: {}", operation, elapsedMillis, problem.getMessage());
                // User callbacks may call close(); never run them on the native worker.
                ForkJoinPool.commonPool().execute(() -> {
                    if (problem == null) future.complete(result); else future.completeExceptionally(problem);
                });
            });
            return future;
        }
    }

    @Override public Map<String,String> diagnostics() {
        Map<String,String> values=new LinkedHashMap<>();
        values.put("SDK", "Control iD Java SDK 1.7.0");
        values.put("Porta serial", serialPort);
        parameter(values, "Timeout de captura", ConfigParam.DETECT_TIMEOUT, "ms");
        parameter(values, "Buzzer físico", ConfigParam.BUZZER_ON, "");
        return Map.copyOf(values);
    }

    private void parameter(Map<String,String> values,String label,ConfigParam parameter,String suffix) {
        try {
            ParameterResult result=sdk.getParameter(parameter);
            values.put(label,result!=null && result.getRetCode()==RetCode.SUCCESS && result.getValue()!=null
                    ? result.getValue()+suffix : "Não informado pelo equipamento");
        } catch(RuntimeException | LinkageError failure) {
            values.put(label,"Não informado pelo equipamento");
        }
    }

    @Override public CompletableFuture<Void> cancelCapture() {
        synchronized (state) {
            if (closing) return CompletableFuture.failedFuture(error(CLOSED, "cancelar", "CLOSED"));
            return requestCancel();
        }
    }

    private CompletableFuture<Void> requestCancel() {
        long targetOperation = operationSequence;
        if (busy) cancelRequested = true;
        return CompletableFuture.runAsync(() -> {
            synchronized (state) {
                if (!capturing || operationSequence != targetOperation) return;
                cancelInProgress = true;
            }
            // Never hold the state monitor across a potentially blocking native call.
            try { check(sdk.cancelCapture(), "cancelar"); }
            catch (LinkageError e) { throw error(NATIVE_LIBRARY, "cancelar", "NATIVE_LOAD_OR_LINK_FAILED"); }
            finally {
                synchronized (state) {
                    cancelInProgress = false;
                    state.notifyAll();
                }
            }
        }, canceller);
    }

    @Override public CompletableFuture<Void> closeAsync() {
        synchronized (state) {
            if (closing) return closed;
            closing = true;
            if (busy) requestCancel();
            else worker.execute(this::finishClose);
            return closed;
        }
    }

    @Override public CompletableFuture<Void> disconnect() {
        return submit("desconectar", false, () -> {
            if (initialized) { check(sdk.terminate(), "desconectar"); initialized = false; }
            OWNER.compareAndSet(this, null);
            return null;
        });
    }

    /** Called only after the active operation has returned. Never terminate underneath a native capture. */
    private void finishClose() {
        Throwable failure = null;
        try {
            if (initialized) {
                check(sdk.terminate(), "encerrar");
                initialized = false;
            }
            OWNER.compareAndSet(this, null);
        } catch (LinkageError e) {
            failure = error(NATIVE_LIBRARY, "encerrar", "NATIVE_LOAD_OR_LINK_FAILED");
        } catch (Throwable e) {
            // Keep JVM ownership on uncertain termination; a new reader must not reuse a possibly live session.
            failure = e;
        } finally {
            worker.shutdown();
            canceller.shutdown();
        }
        Throwable problem = failure;
        ForkJoinPool.commonPool().execute(() -> {
            if (problem == null) closed.complete(null); else closed.completeExceptionally(problem);
        });
    }

    @Override public void close() {
        try { closeAsync().get(5, TimeUnit.SECONDS); }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw error(CANCELED, "encerrar", "THREAD_INTERRUPTED");
        } catch (TimeoutException e) {
            throw error(TIMEOUT, "encerrar", "CAPTURE_STILL_RUNNING");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException cause) throw cause;
            throw error(SDK_ERROR, "encerrar", "CLOSE_FAILED");
        }
    }

    private static void check(RetCode code, String operation) {
        log.debug("Operação nativa '{}' retornou {}", operation, code);
        if (code == RetCode.SUCCESS) return;
        var reason = code == null ? SDK_ERROR : switch (code) {
            case ERROR_BUSY, WARNING_ALREADY_INIT -> BUSY;
            case ERROR_CAPTURE_TIMEOUT -> TIMEOUT;
            case ERROR_COMM_USB, ERROR_NO_DEVICE, ERROR_IO_ON_HOST -> COMMUNICATION;
            case ERROR_UNAVAILABLE_FEATURE -> UNAVAILABLE;
            case ERROR_CAPTURE_CANCELED -> CANCELED;
            case ERROR_TEMPLATE_ALREADY_ENROLLED, WARNING_OVERWRITING_TEMPLATE -> ID_OCCUPIED;
            case ERROR_INVALID_ARGUMENT, ERROR_NULL_ARGUMENT -> INVALID_ID;
            case ERROR_CAPTURE, ERROR_NO_FINGER_DETECTED, ERROR_MERGING -> CAPTURE;
            default -> SDK_ERROR;
        };
        throw error(reason, operation, code == null ? "UNKNOWN_RETURN_CODE" : code.name());
    }

    private static BiometricException error(BiometricException.Reason reason, String operation, String code) {
        return new BiometricException(reason, operation, code);
    }
}
