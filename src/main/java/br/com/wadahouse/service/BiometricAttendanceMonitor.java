package br.com.wadahouse.service;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.service.biometric.*;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.OptionalLong;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Service;

/** Single application coordinator. A lease spans the entire run, including pauses and cancellation.
 * No transaction is held while waiting for the device. Snapshots contain no template identifiers. */
@Service
public final class BiometricAttendanceMonitor {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(BiometricAttendanceMonitor.class);
    private static final class CaptureInterrupted extends RuntimeException { }
    public enum State { STOPPED, STARTING, WAITING, PAUSING, PAUSED, STOPPING, DISCONNECTED, REVOKED, ERROR,
        PREPARING_EXCLUSIVE, EXCLUSIVE_OPERATION, RESUMING }
    public record Snapshot(State state,BiometricReader.Information device,ClassAttendanceService.BiometricResult result,
                           String message,Instant occurredAt) { }
    @org.springframework.beans.factory.annotation.Autowired private OperationFeedback feedback;
    private boolean readerOperational,readerUnavailable;
    private void sound(br.com.wadahouse.model.SoundEvent event){if(feedback!=null)feedback.emit(event);}
    private final StudentBiometricService biometrics;
    private final ClassAttendanceService attendance;
    private final AuthorizationService auth;
    private final SessionService identity;
    private final OperationalAvailability availability;
    private final AcademicTime time;
    private boolean automaticRun;
    private volatile boolean automaticSuppressed;
    public boolean automaticSuppressed(){return automaticSuppressed;}
    public boolean automaticRun(){return automaticRun;}
    public void allowAutomatic(){require();automaticSuppressed=false;}
    synchronized void startAutomatic(){
        if(running() || automaticSuppressed || exclusiveHold())return;
        publish(State.STARTING,snapshot.device(),null,"Conectando ao leitor…");
        BiometricReader.Information info;
        try { info=biometrics.connectAutomatic(); }
        catch(BiometricException failure) {
            String message=readerFailure(failure);
            publish(State.DISCONNECTED,null,null,message);
            log.warn("Leitor indisponível na conexão automática: {} ({})",failure.reason(),failure.sdkCode());
            throw failure;
        }
        var lease=biometrics.reserveAutomaticMonitor();
        automaticRun=true;stopping=false;paused=false;fixed=null;screenActive=()->true;
        finished=new CompletableFuture<>();publish(State.STARTING,info,null,"Preparando monitor automático…");
        log.info("Monitor biométrico automático iniciado: leitor {} ({})",info.serialNumber(),info.model());
        worker.execute(()->run(lease));
    }
    private volatile long ownerGeneration=-1;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r -> {var t=new Thread(r,"biometric-attendance-monitor");t.setDaemon(true);return t;});
    private volatile Snapshot snapshot=new Snapshot(State.STOPPED,null,null,"Monitor parado.",Instant.now());
    private volatile boolean stopping,paused;
    private volatile CompletableFuture<Void> finished=CompletableFuture.completedFuture(null);
    private volatile Long fixed;
    private volatile java.util.function.BooleanSupplier screenActive=() -> true;

    /** A handoff is the only way another biometric operation gets the native gate. The worker never
     * cancels a capture to speed it up: it stops starting cycles and releases the lease after the
     * current native call returns naturally. */
    private record RunContext(boolean automatic,Long fixed,BooleanSupplier screenActive) { }
    private static final class Handoff {
        private final String purpose;
        private final RunContext context;
        private final CompletableFuture<Void> ready=new CompletableFuture<>();
        private volatile boolean canceled;
        private Handoff(String purpose,RunContext context){this.purpose=purpose;this.context=context;}
    }
    private final AtomicReference<Handoff> handoff=new AtomicReference<>();
    public boolean exclusiveHold(){return handoff.get()!=null;}
    public String exclusivePurpose(){var h=handoff.get();return h==null?null:h.purpose;}
    private boolean handoffPending(){var h=handoff.get();return h!=null && !h.canceled;}

    /** Called by the central manager on a background task. Completes when the worker has actually
     * released the reader; waiting never blocks the JavaFX thread and never cancels native work. */
    public synchronized CompletableFuture<Void> prepareExclusive(String purpose){
        var existing=handoff.get();
        if(existing!=null)return existing.ready;
        var created=new Handoff(purpose,new RunContext(automaticRun,fixed,screenActive));
        handoff.set(created);
        if(running()){
            publish(State.PREPARING_EXCLUSIVE,snapshot.device(),snapshot.result(),preparingMessage(purpose));
            log.info("Transição do monitor para operação exclusiva ({}) solicitada; aguardando término natural da captura.",purpose);
        }else{
            publish(State.EXCLUSIVE_OPERATION,snapshot.device(),snapshot.result(),"Leitor liberado para " + purpose + ".");
            created.ready.complete(null);
        }
        return created.ready;
    }
    /** Abandons only the request. An in-flight native capture continues untouched. Called by the
     * central manager while it still owns the handoff; after acquisition, cancellation belongs to
     * the operation's own native capture and finishExclusive() handles the transition. */
    public synchronized void cancelExclusiveRequest(){
        var current=handoff.get();
        if(current==null)return;
        current.canceled=true;
        if(!current.ready.isDone()){
            current.ready.complete(null);
        }
        handoff.compareAndSet(current,null);
        if(running())publish(State.WAITING,snapshot.device(),snapshot.result(),"Aguardando digital…");
        else publish(State.STOPPED,snapshot.device(),null,"Solicitação exclusiva cancelada. Leitor liberado; reconexão automática disponível.");
    }
    /** Called in a finally block by the central manager. Restarts only a monitoring run that was
     * active before the handoff and was not explicitly stopped or paused by the operator. */
    public void finishExclusive(){
        var current=handoff.getAndSet(null);
        if(current==null)return;
        if(current.canceled)return;
        var context=current.context;
        boolean restart=!automaticSuppressed && enabled();
        if(restart && !context.automatic)
            restart=context.fixed()==null || attendance.monitorLessonValid(context.fixed());
        if(restart){
            publish(State.RESUMING,snapshot.device(),snapshot.result(),"Retomando monitoramento automático…");
            try{
                if(context.automatic)startAutomatic();
                else start(context.fixed(),context.screenActive());
            }catch(RuntimeException failure){
                log.warn("Não foi possível retomar o monitoramento após operação exclusiva: {}",failure.getMessage());
            }
        }else publish(State.STOPPED,snapshot.device(),null,"Monitoramento não retomado após a operação exclusiva.");
    }
    private static String preparingMessage(String purpose){
        return "cadastro de digital".equals(purpose)
                ? "Preparando leitor biométrico para o cadastro. Aguarde alguns instantes."
                : "Preparando leitor biométrico para " + purpose + ". Aguarde alguns instantes.";
    }

    public BiometricAttendanceMonitor(StudentBiometricService biometrics,ClassAttendanceService attendance,AuthorizationService auth,SessionService identity,OperationalAvailability availability,AcademicTime time) {
        this.biometrics=biometrics;this.attendance=attendance;this.auth=auth;this.identity=identity;this.availability=availability;this.time=time;
    }
    private final java.util.concurrent.CopyOnWriteArrayList<java.util.function.Consumer<Snapshot>> observers=new java.util.concurrent.CopyOnWriteArrayList<>();
    public void subscribe(java.util.function.Consumer<Snapshot> observer){observers.add(observer);}
    public void unsubscribe(java.util.function.Consumer<Snapshot> observer){observers.remove(observer);}
    public Snapshot snapshot(){return snapshot;}
    public Snapshot snapshot(long generation){
        var current=snapshot;
        if(ownerGeneration==generation)return current;
        return new Snapshot(running()?State.STOPPING:State.STOPPED,current.device(),null,
                running()?"Encerrando o monitor da sessão anterior. Aguarde a liberação do leitor.":"Monitor parado. Selecione uma aula para começar.",current.occurredAt());
    }
    public boolean running(){return !finished.isDone();}
    public boolean enabled(){return biometrics.enabled();}
    public void connect() {
        require();
        synchronized(this){if(running())throw new IllegalStateException("Pare o monitor antes de conectar o leitor.");}
        ownerGeneration=identity.currentGeneration();
        try {
            var info=biometrics.connect().device();
            publish(State.STOPPED,info,null,"Leitor conectado. Escolha a aula ou use a resolução automática.");
        } catch(BiometricException failure) {
            String message=readerFailure(failure);publish(State.DISCONNECTED,null,null,message);
            throw new IllegalStateException(message,failure);
        }
    }
    public void disconnect() {
        require();ownerGeneration=identity.currentGeneration();
        stop().join();
        try {
            biometrics.disconnect();
            publish(State.DISCONNECTED,null,null,"Leitor desconectado. Use Conectar leitor para retomar.");
        } catch(BiometricException failure) {
            String message=readerFailure(failure);publish(State.DISCONNECTED,snapshot.device(),null,message);
            throw new IllegalStateException(message,failure);
        }
    }
    public synchronized void start(Long fixedLesson) {
        start(fixedLesson,() -> true);
    }
    public synchronized void start(Long fixedLesson,java.util.function.BooleanSupplier screenActive) {
        require();
        if(running())throw new IllegalStateException("O monitor já está em execução. Use Retomar se estiver pausado.");
        if(!attendance.monitorLessonValid(fixedLesson))throw new IllegalArgumentException("Selecione uma aula em andamento.");
        var lease=biometrics.reserveMonitor();
        ownerGeneration=identity.currentGeneration();
        automaticRun=false;stopping=false;paused=false;fixed=fixedLesson;this.screenActive=screenActive;finished=new CompletableFuture<>();
        publish(State.STARTING,snapshot.device(),null,"Preparando monitor…");
        worker.execute(() -> run(lease));
    }
    public synchronized void pause() {
        require();
        if(!running())throw new IllegalStateException("Inicie o monitor antes de pausar.");
        automaticSuppressed=true;availability.invalidate();
        paused=true;publish(State.PAUSING,snapshot.device(),snapshot.result(),"Pausando: aguardando liberação da captura.");
    }
    public synchronized void resume() {
        require();
        if(snapshot.state()!=State.PAUSED)throw new IllegalStateException("Aguarde a pausa completa antes de retomar.");
        if(!automaticRun && !attendance.monitorLessonValid(fixed))throw new IllegalStateException("A aula fixa foi encerrada ou cancelada. Pare e escolha outra aula.");
        automaticSuppressed=false;paused=false;
    }
    /** Also usable after logout or page removal: stopping never requires the old permission. */
    public synchronized CompletableFuture<Void> stop() {
        automaticSuppressed=true;
        if(running())availability.invalidate();
        if(running()) {stopping=true;publish(State.STOPPING,snapshot.device(),snapshot.result(),"Parando: aguardando liberação efetiva do leitor.");}
        return finished;
    }
    private void require(){auth.require(Permission.MANAGE_BIOMETRICS);auth.require(Permission.RECORD_ATTENDANCE);}
    private void valid(StudentBiometricService.MonitorLease lease) {
        lease.validate();
        if(stopping || paused || !screenActive.getAsBoolean())throw new CaptureInterrupted();
    }
    private void run(StudentBiometricService.MonitorLease lease) {
        State terminal=State.STOPPED;
        String finalMessage="Monitor parado. Leitor liberado para outras operações.";
        CompletableFuture<BiometricReader.TimedIdentification> capture=null;
        CompletableFuture<Void> cancellation=null;
        try {
            var info=lease.information();
            publish(State.WAITING,info,null,"Aguardando digital…");
            while(!stopping) {
                lease.validate();
                // A requested handoff never cancels a capture: it simply prevents the next cycle.
                if(handoffPending())break;
                if(!screenActive.getAsBoolean()){stopping=true;break;}
                if(!automaticRun && !attendance.monitorLessonValid(fixed)) {
                    paused=true;
                    publish(State.PAUSED,info,snapshot.result(),"A aula fixa foi encerrada ou cancelada. Pare o monitor e selecione outra aula.");
                }
                if(paused){if(snapshot.state()!=State.PAUSED){availability.interrupted("Monitor pausado");publish(State.PAUSED,info,snapshot.result(),"Monitor pausado. Captura cancelada e concluída.");}delay(150);continue;}
                publish(State.WAITING,info,snapshot.result(),snapshot.result()==null?"Aguardando digital…":snapshot.message());
                Instant proofFrom=time.now();
                availability.captureStarted(proofFrom);
                try {
                    lease.information();
                    Instant captureFrom=time.now();
                    var completedAt=new java.util.concurrent.atomic.AtomicReference<Instant>();
                    // The adapter stamps inside the native task, before completing this future.
                    // The device's own detect timeout bounds the idle wait, so no cancellation is needed to probe it.
                    synchronized(this){
                        // Atomic with prepareExclusive(): no capture can be queued after a handoff request.
                        if(handoffPending())break;
                        capture=lease.identify(time::now).whenComplete((result,error)->completedAt.set(time.now()));
                    }
                    cancellation=null;
                    while(!capture.isDone()) {
                        try {lease.validate();if(!automaticRun && !attendance.monitorLessonValid(fixed))paused=true;}
                        catch(SecurityException revoked){stopping=true;terminal=State.REVOKED;finalMessage="Sessão revogada ou substituída. Entre novamente e inicie outro monitor.";}
                        if(!screenActive.getAsBoolean())stopping=true;
                        if((stopping || paused) && cancellation==null)cancellation=lease.cancel();
                        delay(100);
                    }
                    if(cancellation!=null)await(cancellation);
                    if(handoffPending())break;
                    OptionalLong id;
                    Instant identifiedAt;
                    try {var observation=await(capture);id=observation.templateId();identifiedAt=observation.identifiedAt();}
                    catch(BiometricException failure) {
                        if(stopping || paused)continue;
                        // No finger, a poor sample or a firmware capture error is an idle condition, not a dead reader.
                        // Stopping here would leave the reader unavailable and the terminal silent until the next retry.
                        if(failure.reason()==BiometricException.Reason.TIMEOUT || failure.reason()==BiometricException.Reason.CANCELED
                                || failure.reason()==BiometricException.Reason.CAPTURE) {
                            String idle=switch(failure.reason()) {
                                case TIMEOUT -> "Tempo de espera esgotado. Aguardando nova digital…";
                                case CANCELED -> "Captura cancelada. Aguardando nova digital…";
                                default -> "Não foi possível ler a digital. Reposicione o dedo e tente novamente.";
                            };
                            log.debug("Ciclo de captura sem identificação: {} ({})",failure.reason(),failure.sdkCode());
                            publishOccurrence(State.WAITING,info,null,idle);
                            // A timeout alone is not availability evidence. Require a successful device query.
                            lease.information();
                            if(failure.reason()==BiometricException.Reason.TIMEOUT)availability.confirmed(proofFrom,captureFrom,completedAt.get(),time.now());
                            else availability.interrupted("Captura "+(failure.reason()==BiometricException.Reason.CAPTURE?"não concluída":"cancelada"));
                            delay(800);continue;
                        }
                        throw failure;
                    }
                    capture=null;
                    if(stopping || paused)continue;
                    try {
                        valid(lease);
                        lease.information(); // Validate the device identity before using its association.
                        if(id.isEmpty()){
                            log.info("Identificação 1:N sem correspondência no leitor {}",info.serialNumber());
                            publishIdentification(info,null,"Digital não reconhecida. Reposicione o dedo e tente novamente.");
                        }
                        else {
                            var evidence=lease.evidence(id.getAsLong(),identifiedAt,() -> valid(lease));
                            var result=automaticRun?attendance.recordAutomaticBiometric(evidence):attendance.recordBiometric(evidence,fixed);
                            log.info("Identificação 1:N concluída: template={} resultado={} aluno={}",id.getAsLong(),result.status(),
                                    result.student()==null?"-":result.student().id());
                            publishIdentification(info,result,result.message());
                        }
                    } catch(CaptureInterrupted interrupted) {
                        // A pause/stop during the write rolls back through AcademicOperations;
                        // it is a lifecycle request, not a permission revocation.
                        continue;
                    }
                    lease.information(); // Reconfirm availability after academic processing, regardless of its outcome.
                    availability.confirmed(proofFrom,captureFrom,identifiedAt,time.now());
                } finally { availability.captureFinished(); }
                // Prevent aggressive loops, also when a device immediately repeats a held finger.
                for(int i=0;i<10 && !stopping && !paused && !handoffPending();i++){lease.validate();delay(100);}
            }
        } catch(BiometricException failure) {
            terminal=State.DISCONNECTED;lease.disconnected();
            finalMessage=readerFailure(failure);
        } catch(SecurityException failure) {
            terminal=State.REVOKED;finalMessage="Presença não autorizada. Sessão revogada ou substituída; inicie outro monitor após entrar novamente.";
        } catch(RuntimeException failure) {
            // Logout may happen between the lease check and an academic repository read.
            // Recheck the owner so a closed session is not mistaken for a database failure.
            boolean revoked=false;
            try{lease.validate();}catch(SecurityException expired){revoked=true;}catch(RuntimeException unavailable){/* retain the operation failure */}
            terminal=revoked?State.REVOKED:State.ERROR;
            finalMessage=revoked?"Sessão revogada ou substituída. Entre novamente e inicie outro monitor."
                    :"Falha na operação. Nenhuma nova leitura será gravada. Confira a frequência persistida antes de reiniciar; verifique o banco e a conexão.";
            if(!revoked && (failure instanceof IllegalArgumentException || failure instanceof IllegalStateException))
                finalMessage=failure.getMessage()+" Monitor parado; confira a frequência antes de reiniciar.";
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("Monitor biométrico interrompido: {}",failure.getClass().getSimpleName());
        } finally {
            // Never release the gate while native work may still be executing, even after an error.
            if(capture!=null && !capture.isDone()) {
                try {await(lease.cancel());}catch(RuntimeException failure){finalMessage="Falha ao cancelar. Aguardando o retorno da captura para liberar o leitor.";}
                try {capture.handle((v,e)->null).join();}catch(RuntimeException ignored){/* wait for actual completion */}
            }
            if(cancellation!=null)cancellation.handle((v,e)->null).join();
            var transferred=handoff.get();
            if(transferred!=null && !transferred.canceled){
                finalMessage="Coleta biométrica temporariamente indisponível: " + transferred.purpose + ".";
                publish(State.EXCLUSIVE_OPERATION,snapshot.device(),null,occupiedMessage(transferred.purpose));
            }
            try{availability.interrupted(finalMessage);}catch(RuntimeException telemetryFailure){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Disponibilidade não persistida; coleta sem comprovação.");}
            lease.release();
            synchronized(this){
                if(transferred==null || transferred.canceled)
                    publish(terminal,snapshot.device(),terminal==State.STOPPED?snapshot.result():null,finalMessage);
                finished.complete(null);
            }
            if(transferred!=null && !transferred.canceled)transferred.ready.complete(null);
        }
    }
    private static String occupiedMessage(String purpose){
        return "cadastro de digital".equals(purpose)
                ? "Leitor temporariamente ocupado. Aguarde a conclusão do cadastro."
                : "Leitor temporariamente ocupado. Aguarde a conclusão da operação.";
    }
    private void publish(State state,BiometricReader.Information device,ClassAttendanceService.BiometricResult result,String message) {
        var previous=snapshot;
        if(previous.state()==state && java.util.Objects.equals(previous.device(),device)
                && java.util.Objects.equals(previous.result(),result) && previous.message().equals(message))return;
        publishOccurrence(state,device,result,message);
    }
    /** A completed 1:N attempt is always a response: a repeated outcome must still reach the terminal. */
    private void publishIdentification(BiometricReader.Information device,ClassAttendanceService.BiometricResult result,String message) {
        sound(result==null?br.com.wadahouse.model.SoundEvent.FINGERPRINT_UNKNOWN:switch(result.status()){
            case RECORDED -> br.com.wadahouse.model.SoundEvent.ATTENDANCE_SUCCESS;
            case ALREADY_PRESENT -> br.com.wadahouse.model.SoundEvent.ATTENDANCE_DUPLICATE;
            case AMBIGUOUS -> br.com.wadahouse.model.SoundEvent.ATTENDANCE_PENDING;
            case UNASSOCIATED -> br.com.wadahouse.model.SoundEvent.FINGERPRINT_UNLINKED;
            case NO_LESSON, NO_ENROLLMENT, INVALID_LESSON -> br.com.wadahouse.model.SoundEvent.NO_ELIGIBLE_CLASS;
            default -> br.com.wadahouse.model.SoundEvent.ATTENDANCE_ERROR;
        });
        snapshot=new Snapshot(State.WAITING,device,result,message,time.now());
        for(var observer:observers)try{observer.accept(snapshot);}catch(RuntimeException observerFailure){log.warn("Terminal indisponível; monitor preservado.");}
    }
    private synchronized void publishOccurrence(State state,BiometricReader.Information device,ClassAttendanceService.BiometricResult result,String message) {
        var previous=snapshot;
        if(state==State.DISCONNECTED){
            if(readerOperational){readerOperational=false;readerUnavailable=true;sound(br.com.wadahouse.model.SoundEvent.READER_DISCONNECTED);}
        }else if(device!=null && (state==State.WAITING || state==State.STOPPED)){
            if(!readerOperational && readerUnavailable)sound(br.com.wadahouse.model.SoundEvent.READER_RECONNECTED);
            readerOperational=true;readerUnavailable=false;
        }
        if(state==State.ERROR && previous.state()!=State.ERROR)sound(br.com.wadahouse.model.SoundEvent.ATTENDANCE_ERROR);
        snapshot=new Snapshot(state,device,result,message,time.now());
        boolean occurrence=result!=null && result!=previous.result();
        if(occurrence || state!=previous.state() || result==null && message.startsWith("Digital não reconhecida")){
            var event=occurrence?snapshot:new Snapshot(state,device,null,message,snapshot.occurredAt());
            for(var observer:observers)try{observer.accept(event);}catch(RuntimeException observerFailure){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Terminal indisponível; monitor preservado.");}
        }
    }
    private static void delay(long millis) {
        try {Thread.sleep(millis);}catch(InterruptedException failure){Thread.currentThread().interrupt();throw new IllegalStateException("Monitor interrompido.");}
    }
    private static String readerFailure(BiometricException failure) {
        return switch(failure.reason()) {
            case COMMUNICATION -> failure.sdkCode().equals("ERROR_NO_DEVICE") ? "Equipamento não encontrado. Confira USB, driver e porta COM; feche outros programas que utilizam o leitor." : "Falha de comunicação ou porta indisponível. Confira USB, driver, porta COM e outros programas que utilizam o leitor.";
            case NATIVE_LIBRARY -> "Biblioteca nativa indisponível ou incompatível. Execute o diagnóstico e confira o SDK x64 e suas dependências antes de reconectar.";
            case UNAVAILABLE -> "Função indisponível no leitor ou SDK. Confira a instalação e a compatibilidade antes de reconectar.";
            case BUSY -> "Leitor ocupado. Aguarde a operação atual terminar antes de conectar novamente.";
            case NOT_INITIALIZED, CLOSED -> "Leitor desconectado. Use Conectar leitor antes de iniciar o monitor.";
            case TIMEOUT -> "Tempo de espera esgotado. Confira o leitor e tente conectar novamente.";
            case CANCELED -> "Operação do leitor cancelada. Aguarde sua liberação antes de tentar novamente.";
            case CAPTURE -> "Não foi possível ler a digital. Reposicione o dedo e confira o leitor antes de reiniciar o monitor.";
            default -> "Operação do leitor não concluída. Confira a conexão e reconecte explicitamente antes de continuar.";
        };
    }
    private static <T>T await(CompletableFuture<T> future) {
        try{return future.join();}catch(CompletionException failure){if(failure.getCause() instanceof RuntimeException cause)throw cause;throw failure;}
    }
    @PreDestroy void shutdown(){
        try{stop().get(5,TimeUnit.SECONDS);}
        catch(Exception failure){org.slf4j.LoggerFactory.getLogger(getClass()).warn("Encerramento aguardando liberação nativa do leitor; reserva preservada.");}
        worker.shutdown();
    }
}
