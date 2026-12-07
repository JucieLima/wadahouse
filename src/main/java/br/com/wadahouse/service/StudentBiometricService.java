package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.biometric.*;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Application coordination. Blocking methods must be invoked by a background Task, never the FX thread.
 * Database transactions are short and never encompass USB capture.
 */
@Service
public class StudentBiometricService {
    @org.springframework.beans.factory.annotation.Autowired private AcademicTime presentationTime;
    public java.time.ZoneId academyZone(){return presentationTime.zone();}
    public record DeviceTemplate(String serial, long templateId, StudentBiometric association, Student student) { }
    public record Inventory(BiometricReader.Information device, Set<Long> deviceIds, Set<Long> unassociatedIds,
                            List<DeviceTemplate> templates, List<StudentBiometricRepository.DeletionPending> pendingDeletions) { }
    public enum Presence { PRESENT, MISSING, NOT_CHECKED }
    public record Listed(StudentBiometric association, Presence presence) { }
    public enum IdentificationStatus { IDENTIFIED, INACTIVE_STUDENT, UNASSOCIATED, NOT_RECOGNIZED }
    public record Identification(IdentificationStatus status, Student student, String deviceSerial, Long templateId) { }
    private record Operator(long id, long session) { }

    public static final class DeletionFailure extends IllegalStateException {
        public DeletionFailure(String operationId, long templateId, Throwable cause) {
            super("Não foi possível confirmar toda a exclusão do ID " + templateId
                    + ". Confira o leitor e os vínculos antes de continuar. Referência: " + operationId + ".", cause);
        }
    }

    /** Preserves the recovery reference even when the database itself is unavailable. No samples in this exception. */
    public static final class EnrollmentFailure extends IllegalStateException {
        private final String operationId;
        private final long templateId;
        private final String deviceSerial;
        private final String detailCode;
        public EnrollmentFailure(String operationId, String serial, long templateId, String code) {
            super("Cadastro não associado (" + code + "). O leitor pode conter a digital. Não repita o cadastro: atualize o leitor e "
                    + "use Vincular ID existente após conferir. Referência: " + operationId + "; leitor: " + serial + "; ID: " + templateId + ".");
            this.operationId = operationId; this.deviceSerial = serial; this.templateId = templateId;
            this.detailCode = code;
        }
        public String operationId() { return operationId; }
        public long templateId() { return templateId; }
        public String deviceSerial() { return deviceSerial; }
        public String detailCode() { return detailCode; }
    }

    @org.springframework.beans.factory.annotation.Autowired private OperationFeedback feedback;
    @org.springframework.beans.factory.annotation.Autowired private BiometricTemplateRepository templates;
    @org.springframework.beans.factory.annotation.Autowired private BiometricIntegrityService integrity;
    @org.springframework.beans.factory.annotation.Autowired private AcademySettingsRepository settings;
    private volatile EnrollmentSession activeEnrollment;
    private final Object enrollmentLock=new Object();
    private void sound(br.com.wadahouse.model.SoundEvent event){if(feedback!=null)feedback.emit(event);}
    private final StudentRepository students;
    private final StudentBiometricRepository associations;
    private final AuthorizationService authorization;
    private final SessionService session;
    private final ObjectProvider<BiometricReader> readers;
    private final TransactionTemplate transactions;
    private final SecureRandom random = new SecureRandom();
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile String connectedSerial;
    private volatile Operator captureOwner;
    private volatile boolean cancelRequested;

    public StudentBiometricService(StudentRepository students, StudentBiometricRepository associations,
            AuthorizationService authorization, SessionService session, ObjectProvider<BiometricReader> readers,
            PlatformTransactionManager manager) {
        this.students = students; this.associations = associations; this.authorization = authorization;
        this.session = session; this.readers = readers; this.transactions = new TransactionTemplate(manager);
    }

    public boolean enabled() { return readers.getIfAvailable() != null; }

    /** The single native gate. The central manager waits for it before handing work to this service. */
    public boolean gateFree() { return !busy.get(); }

    /** Connection is automatic: an operation initializes the adapter only when there is no live session. */
    public void ensureConnected() {
        exclusive(() -> {
            if (connectedSerial == null) {
                await(reader().initialize());
                connectedSerial = serial(await(reader().information()));
            }
            return null;
        });
    }

    /** Current equipment parameters, without templates, samples or academic data. */
    public Map<String,String> deviceDiagnostics() {
        return exclusive(() -> { device(); return Map.copyOf(reader().diagnostics()); });
    }

    /** Reserves the same gate used by enrollment, inventory, manual identification and deletion.
     * The coordinator retains this lease until capture AND native cancellation have completed. */
    MonitorLease reserveMonitor() {
        Operator actor = operator();
        if (!busy.compareAndSet(false, true)) throw new IllegalStateException("O leitor está ocupado por outra operação.");
        try { revalidate(actor); return new MonitorLease(actor); }
        catch (RuntimeException failure) { busy.set(false); throw failure; }
    }

    /** Package-scoped capability exclusively for the application-owned automatic monitor. */
    MonitorLease reserveAutomaticMonitor(){
        if(!enabled())throw new IllegalStateException("Biometria real desabilitada na configuração.");
        if(!busy.compareAndSet(false,true))throw new IllegalStateException("O leitor está ocupado por outra operação.");
        return new MonitorLease(null);
    }
    BiometricReader.Information connectAutomatic(){
        return exclusiveReader(()->{if(connectedSerial==null)await(reader().disconnect());await(reader().initialize());var info=await(reader().information());connectedSerial=serial(info);return info;});
    }
    final class MonitorLease {
        private final Operator actor;
        private boolean released;
        private MonitorLease(Operator actor) { this.actor = actor; }
        void validate() {
            if (released) throw new SecurityException("Monitor encerrado.");
            if(actor==null){if(!enabled())throw new SecurityException("Biometria desabilitada.");return;}
            try { revalidate(actor); authorization.require(Permission.RECORD_ATTENDANCE); }
            catch (IllegalStateException failure) { throw new SecurityException("Sessão encerrada ou substituída.",failure); }
        }
        BiometricReader.Information information() { validate(); return device(); }
        CompletableFuture<BiometricReader.TimedIdentification> identify(java.util.function.Supplier<java.time.Instant> clock) { validate(); return reader().identifyTimed(clock); }
        CompletableFuture<Void> cancel() { return reader().cancelCapture(); }
        BiometricIdentification evidence(long id, java.time.Instant identifiedAt,Runnable contextValidation) {
            validate();
            return new BiometricIdentification(connectedSerial, id, identifiedAt,() -> { validate(); contextValidation.run(); });
        }
        void release() { released = true; busy.set(false); }
        void disconnected() { connectedSerial = null; }
    }

    public void disconnect() {
        exclusive(() -> { await(reader().disconnect()); connectedSerial = null; return null; });
    }

    public Inventory connect() {
        return exclusive(() -> {
            Operator actor = operator();
            await(reader().initialize());
            var info = await(reader().information());
            connectedSerial = serial(info);
            var inventory = inventory(info);
            revalidate(actor);
            return inventory;
        });
    }

    public Inventory inspect() {
        return exclusive(() -> {
            Operator actor = operator();
            var inventory = inventory(device());
            revalidate(actor);
            return inventory;
        });
    }

    private Inventory inventory(BiometricReader.Information info) {
        Set<Long> ids = Set.copyOf(await(reader().templateIds()));
        Set<Long> orphans = new TreeSet<>(ids);
        orphans.removeAll(associations.associatedIds(info.serialNumber()));
        var linked = new HashMap<Long, StudentBiometric>();
        associations.forDevice(info.serialNumber()).forEach(a -> linked.put(a.templateId(), a));
        var templates = ids.stream().sorted().map(id -> {
            var a = linked.get(id);
            return new DeviceTemplate(info.serialNumber(), id, a, a == null ? null : student(a.studentId(), false));
        }).toList();
        return new Inventory(info, ids, Set.copyOf(orphans), templates, associations.pendingDeletions(info.serialNumber()));
    }

    public List<Listed> list(long studentId) {
        Operator actor = operator();
        student(studentId, false);
        var rows = associations.forStudent(studentId).stream().map(a -> new Listed(a, Presence.NOT_CHECKED)).toList();
        revalidate(actor);
        return rows;
    }

    public List<Listed> listChecked(long studentId) {
        return exclusive(() -> {
            Operator actor = operator();
            student(studentId, false);
            var info = device();
            var ids = await(reader().templateIds());
            var rows = associations.forStudent(studentId).stream().map(a -> new Listed(a,
                    !a.deviceSerial().equals(info.serialNumber()) ? Presence.NOT_CHECKED
                            : ids.contains(a.templateId()) ? Presence.PRESENT : Presence.MISSING)).toList();
            revalidate(actor);
            return rows;
        });
    }

    public List<StudentBiometricRepository.Pending> pending() {
        Operator actor = operator();
        var pending = associations.pending();
        revalidate(actor);
        return pending;
    }

    /** All operator enrollment requires the four-capture interaction, including legacy saved strategies. */
    public StudentBiometric enroll(long studentId,String fingerLabel){
        operator();student(studentId,true);
        if(!gateFree())throw new IllegalStateException("O leitor está ocupado por outra operação.");
        if(connectedSerial==null)throw new IllegalStateException("Leitor não conectado. A conexão é automática; aguarde a inicialização e tente novamente.");
        throw new IllegalStateException("Abra o cadastro gerenciado em Alunos para acompanhar as quatro capturas. O comando convencional que grava antes da conferência não é permitido.");
    }
    public EnrollmentStrategy enrollmentStrategy(){operator();return EnrollmentStrategy.MANAGED;}
    public StudentBiometric enroll(long studentId,String fingerLabel,EnrollmentSession interaction){
        return exclusive(()->enrollManaged(studentId,fingerLabel,interaction));
    }

    private StudentBiometric enrollManaged(long studentId,String fingerLabel,EnrollmentSession flow){
        if(feedback!=null)feedback.beginEnrollment();
        Operator actor=operator();captureOwner=actor;activeEnrollment=flow;
        String operation=null,serial=null;long id=0;boolean durable=false;
        try{
            student(studentId,true);String label=label(fingerLabel);serial=device().serialNumber();
            if(!reader().supportsManagedEnrollment())throw new BiometricException(BiometricException.Reason.UNAVAILABLE,"cadastro gerenciado","UNSUPPORTED_MANAGED_ENROLLMENT");
            templates.checkKey();String compatibility=await(reader().templateCompatibility());
            String merged=null,validation=null;
            for(;;){
                try{
                    String[] samples=new String[3];
                    try{
                        for(int n=0;n<3;n++){
                            for(;;){
                                var sample=managedSample(flow,actor,n,"Captura "+(n+1)+" de 3 — "+label);
                                flow.publish(EnrollmentSession.Stage.MATCHING,n,"Validando amostras…");
                                boolean compatible=true;
                                for(int previous=0;previous<n;previous++){
                                    validateEnrollment(actor,flow);
                                    if(!await(reader().matches(samples[previous],sample.template())))compatible=false;
                                }
                                if(!compatible){rejected(flow,n,"Amostra diferente das anteriores. Retire o dedo e repita a captura.");continue;}
                                samples[n]=sample.template();
                                sound(SoundEvent.ENROLLMENT_CAPTURE_SUCCESS);
                                flow.publish(EnrollmentSession.Stage.ACCEPTED,n+1,"Amostra "+(n+1)+" aceita. Retire o dedo.");break;
                            }
                        }
                        validateEnrollment(actor,flow);flow.publish(EnrollmentSession.Stage.MERGING,3,"Preparando template biométrico…");
                        merged=await(reader().merge(samples[0],samples[1],samples[2]));validateTemplate(merged);
                        for(String sample:samples){validateEnrollment(actor,flow);if(!await(reader().matches(merged,sample)))throw new IllegalStateException("Não foi possível confirmar o composto com as três amostras. Reinicie o cadastro.");}
                    }finally{Arrays.fill(samples,null);}
                    for(;;){
                        var sample=managedSample(flow,actor,3,"Validação final — reapresente o mesmo dedo; captura independente");
                        validateEnrollment(actor,flow);flow.publish(EnrollmentSession.Stage.VALIDATING,3,"Validando a quarta captura independente…");
                        if(!await(reader().matches(merged,sample.template()))){rejected(flow,3,"A validação final não correspondeu. Retire o dedo e repita ou reinicie o cadastro.");continue;}
                        validation=sample.template();sound(SoundEvent.ENROLLMENT_CAPTURE_SUCCESS);
                        flow.publish(EnrollmentSession.Stage.ACCEPTED,4,"Validação independente aceita.");break;
                    }
                    break;
                }catch(EnrollmentSession.Restart restart){merged=null;validation=null;flow.publish(EnrollmentSession.Stage.WAITING,0,"Cadastro reiniciado. Amostras anteriores descartadas.");}
            }
            validateEnrollment(actor,flow);
            integrity.requireUnique(reader(),serial,merged,null,()->validateEnrollment(actor,flow),text->flow.publish(EnrollmentSession.Stage.MATCHING,4,text));
            var used=new HashSet<>(await(reader().templateIds()));used.addAll(associations.usedIds(serial));used.addAll(templates.ids(serial));id=allocate(used);
            var association=new StudentBiometric(UUID.randomUUID().toString(),studentId,serial,id,label,Instant.now());
            operation=UUID.randomUUID().toString();String op=operation,content=merged;
            // Once critical, cancel requests leave this coordinated write to finish and report its outcome.
            synchronized(enrollmentLock){validateEnrollment(actor,flow);flow.beginPersistence();}
            flow.publish(EnrollmentSession.Stage.SAVING,4,"Salvando cadastro. Aguarde a conferência; esta etapa não pode ser interrompida.");
            transactions.executeWithoutResult(tx->{
                revalidate(actor);student(studentId,true);
                associations.operation(op,studentId,actor.id(),association.deviceSerial(),association.templateId(),"ENROLL","RESERVED");
                templates.store(association,content,compatibility);
                associations.state(op,"CAPTURE_REQUESTED","MANAGED_WRITE_PREPARED");
            });
            durable=true;
            revalidate(actor);student(studentId,true);device();
            if(await(reader().templateIds()).contains(id))throw new BiometricException(BiometricException.Reason.ID_OCCUPIED,"salvar composto","ID_OCCUPIED");
            await(reader().saveNewTemplate(id,merged));
            String actual=await(reader().exportTemplate(id));
            if(!TemplateCipher.hash(merged).equals(TemplateCipher.hash(actual)))throw new BiometricException(BiometricException.Reason.SDK_ERROR,"conferir template","TEMPLATE_HASH_MISMATCH");
            if(!await(reader().matchesById(id,validation)))throw new BiometricException(BiometricException.Reason.SDK_ERROR,"conferir cadastro","SAVED_TEMPLATE_NOT_MATCHING");
            device(); // Final identity confirmation is part of the same exclusive operation.
            transactions.executeWithoutResult(tx->{revalidate(actor);student(studentId,true);associations.insert(association);associations.state(op,"LINKED","MANAGED_SUCCESS");});
            sound(SoundEvent.ENROLLMENT_SUCCESS);flow.publish(EnrollmentSession.Stage.COMPLETE,4,"Cadastro concluído e associado.");return association;
        }catch(RuntimeException failure){
            if(failure instanceof BiometricException bio && bio.reason()==BiometricException.Reason.COMMUNICATION)connectedSerial=null;
            boolean canceled=cancelRequested || failure instanceof BiometricException bio && bio.reason()==BiometricException.Reason.CANCELED;
            if(!canceled)sound(SoundEvent.ENROLLMENT_ERROR);
            flow.publish(EnrollmentSession.Stage.FAILED,0,canceled?"Cadastro cancelado. Amostras temporárias descartadas.":"Falha de cadastro. "+(durable?"Há uma pendência de conferência; não repita antes de reconciliar.":"Nenhuma digital foi gravada."));
            if(durable){markForReview(operation,"REVIEW_REQUIRED",code(failure));throw new EnrollmentFailure(operation,serial,id,code(failure));}
            throw failure;
        }finally{activeEnrollment=null;captureOwner=null;}
    }
    private void validateEnrollment(Operator actor,EnrollmentSession flow){revalidate(actor);flow.checkCanceled();checkCanceled();}
    private static void validateTemplate(String value){
        if(value==null || value.isBlank() || value.length()>1024*1024)throw new IllegalStateException("Template inválido. Reinicie o cadastro.");
        byte[] decoded=null;
        try{decoded=Base64.getDecoder().decode(value);if(decoded.length==0)throw new IllegalArgumentException();}
        catch(IllegalArgumentException e){throw new IllegalStateException("Template inválido. Reinicie o cadastro.");}
        finally{if(decoded!=null)Arrays.fill(decoded,(byte)0);}
    }
    private void rejected(EnrollmentSession flow,int accepted,String message){sound(SoundEvent.ENROLLMENT_CAPTURE_ERROR);flow.publish(EnrollmentSession.Stage.REJECTED,accepted,message);}
    private BiometricReader.Sample managedSample(EnrollmentSession flow,Operator actor,int accepted,String title){
        for(;;){
            flow.prompt(EnrollmentSession.Stage.REMOVE,accepted,title+". Retire o dedo e clique em Continuar captura.",()->validateEnrollment(actor,flow));
            validateEnrollment(actor,flow);
            if(!await(reader().sensorFree())){flow.publish(EnrollmentSession.Stage.REMOVE,accepted,"O sensor ainda está ocupado. Retire o dedo antes de continuar.");continue;}
            flow.publish(EnrollmentSession.Stage.PRESENT,accepted,title+". Apresente agora o dedo selecionado.");
            try{
                CompletableFuture<BiometricReader.Sample> future;
                synchronized(enrollmentLock){validateEnrollment(actor,flow);future=reader().captureSample();}
                flow.publish(EnrollmentSession.Stage.CAPTURING,accepted,title+". Aguardando a captura do dedo…");
                var sample=await(future);validateEnrollment(actor,flow);
                if(sample==null)throw new IllegalStateException("Captura sem amostra utilizável. Reinicie o cadastro.");
                validateTemplate(sample.template());
                if(sample.quality()<0 || sample.quality()>100)throw new BiometricException(BiometricException.Reason.CAPTURE,"capturar amostra","INVALID_QUALITY");
                return sample;
            }catch(BiometricException failure){
                if(failure.reason()!=BiometricException.Reason.CAPTURE && failure.reason()!=BiometricException.Reason.TIMEOUT)throw failure;
                rejected(flow,accepted,failure.reason()==BiometricException.Reason.TIMEOUT?"Tempo esgotado. Retire o dedo e repita a captura.":"A captura não foi aceita. Retire o dedo e repita a captura.");
            }
        }
    }

    /** Linking reads the selected content and captures proof; it never overwrites or deletes templates. */
    public StudentBiometric linkExisting(long studentId, long templateId, String fingerLabel, boolean confirmed) {
        return linkExisting(studentId, null, templateId, fingerLabel, confirmed);
    }

    public StudentBiometric linkExisting(long studentId, String expectedSerial, long templateId, String fingerLabel, boolean confirmed) {
        return exclusive(() -> {
            Operator actor = operator();
            confirmation(confirmed);
            student(studentId, true);
            String label = label(fingerLabel);
            if (templateId <= 0) throw new IllegalArgumentException("Informe um ID positivo.");
            var info = device();
            if (expectedSerial != null && !expectedSerial.equals(info.serialNumber()))
                throw new IllegalStateException("O leitor mudou. Atualize a tabela antes de vincular.");
            if (!await(reader().templateIds()).contains(templateId))
                throw new IllegalArgumentException("O ID não existe no leitor conectado.");
            String serial = info.serialNumber();
            if (associations.find(serial, templateId).isPresent())
                throw new IllegalArgumentException("Esta digital já possui uma associação local. Desvincule-a explicitamente antes de alterar.");
            var association = new StudentBiometric(UUID.randomUUID().toString(), studentId, serial, templateId, label, Instant.now());
            templates.checkKey();
            String compatibility=await(reader().templateCompatibility());
            String template=await(reader().exportTemplate(templateId));
            validateTemplate(template);
            integrity.requireUnique(reader(),serial,template,templateId,()->{revalidate(actor);checkCanceled();},text->{});
            captureOwner=actor;
            CompletableFuture<BiometricReader.Sample> proofFuture;
            synchronized(enrollmentLock){revalidate(actor);checkCanceled();proofFuture=reader().captureSample();}
            var proof=await(proofFuture);validateTemplate(proof.template());
            if(proof.quality()<0||proof.quality()>100)throw new IllegalStateException("A amostra de conferência é inválida. Vínculo não realizado.");
            if(!await(reader().matches(template,proof.template())))throw new IllegalArgumentException("A digital apresentada não corresponde ao ID selecionado. Vínculo não realizado; confira a titularidade.");
            revalidate(actor);checkCanceled();
            if(!await(reader().templateIds()).contains(templateId)||!TemplateCipher.hash(await(reader().exportTemplate(templateId))).equals(TemplateCipher.hash(template)))
                throw new IllegalStateException("O conteúdo do leitor mudou. Atualize o inventário antes de vincular.");
            transactions.executeWithoutResult(tx -> {
                revalidate(actor); student(studentId, true);
                associations.insert(association);
                templates.store(association,template,compatibility);
                associations.operation(UUID.randomUUID().toString(), studentId, actor.id(), serial, templateId, "LINK", "COMPLETED");
                associations.resolve(serial, templateId);
            });
            return association;
        });
    }

    public void unlink(String associationId, boolean confirmed) {
        // Local-only operation: no native I/O. It must remain available while the monitor is
        // capturing or the reader is disconnected, so it does not take the native gate.
        Operator actor = operator();
        confirmation(confirmed);
        transactions.executeWithoutResult(tx -> {
            revalidate(actor);
            var a = associations.find(associationId).orElseThrow(() -> new IllegalArgumentException("Associação não encontrada."));
            associations.operation(UUID.randomUUID().toString(), a.studentId(), actor.id(), a.deviceSerial(), a.templateId(), "UNLINK", "COMPLETED");
            associations.delete(a.id());
        });
    }

    /** Only the explicitly selected device ID is deleted. Native I/O never holds a database transaction.
     * A retry first verifies the deletion journal: if the template is already absent, the remaining
     * local link and earlier journal entries are reconciled without sending another native command. */
    public void deleteFromDevice(String expectedSerial, long templateId, String expectedAssociationId, boolean confirmed) {
        exclusive(() -> {
            Operator actor = operator();
            confirmation(confirmed);
            if (templateId <= 0) throw new IllegalArgumentException("Selecione uma digital válida.");
            var info = device();
            if (!info.serialNumber().equals(expectedSerial))
                throw new IllegalStateException("O leitor mudou. Atualize a tabela antes de excluir.");
            var association = associations.find(expectedSerial, templateId).orElse(null);
            String currentId = association == null ? null : association.id();
            if (!Objects.equals(currentId, expectedAssociationId))
                throw new IllegalStateException("O vínculo dessa digital mudou. Atualize a tabela e confira o titular antes de excluir.");
            var pending = associations.pendingDeletions(expectedSerial).stream()
                    .filter(row -> row.templateId() == templateId).toList();
            if (!await(reader().templateIds()).contains(templateId)) {
                if (pending.isEmpty() && templates.ids(expectedSerial).contains(templateId)) {
                    String operation=UUID.randomUUID().toString();
                    revalidate(actor);
                    associations.requestDeletion(operation,expectedSerial,templateId,currentId,actor.id());
                    reconcileAbsent(expectedSerial,templateId,currentId,operation);
                    return null;
                }
                if (!pending.isEmpty()) {
                    reconcileAbsent(expectedSerial, templateId, currentId, pending.getFirst().operationId());
                    return null;
                }
                throw new IllegalArgumentException("Essa digital não está no leitor. Atualize a tabela.");
            }
            String operation = UUID.randomUUID().toString();
            revalidate(actor);
            associations.requestDeletion(operation, expectedSerial, templateId, currentId, actor.id());
            try {
                revalidate(actor);
                await(reader().deleteTemplate(templateId));
                associations.deletionState(operation, "DEVICE_DELETED", "SUCCESS");
                if (await(reader().templateIds()).contains(templateId))
                    throw new IllegalStateException("O leitor ainda informa essa digital. Confira o equipamento.");
                transactions.executeWithoutResult(tx -> {
                    revalidate(actor);
                    String latestId = associations.find(expectedSerial, templateId).map(StudentBiometric::id).orElse(null);
                    if (!Objects.equals(latestId, currentId))
                        throw new IllegalStateException("O vínculo local mudou durante a exclusão. Confira as associações.");
                    if (currentId != null) associations.delete(currentId);
                    templates.delete(expectedSerial,templateId);
                    associations.resolve(expectedSerial, templateId);
                    associations.deletionState(operation, "COMPLETED", "SUCCESS");
                    associations.completePendingDeletions(expectedSerial, templateId, "RECONCILED_RETRY");
                });
                return null;
            } catch (RuntimeException failure) {
                if (failure instanceof BiometricException bio && bio.reason() == BiometricException.Reason.COMMUNICATION)
                    connectedSerial = null;
                try { associations.deletionState(operation, "REVIEW_REQUIRED", code(failure)); }
                catch (RuntimeException ignored) { /* Keep the durable REQUESTED/DEVICE_DELETED recovery entry. */ }
                throw new DeletionFailure(operation, templateId, failure);
            }
        });
    }

    private void reconcileAbsent(String serial, long templateId, String expectedAssociationId, String reference) {
        try {
            transactions.executeWithoutResult(tx -> {
                String latestId = associations.find(serial, templateId).map(StudentBiometric::id).orElse(null);
                if (!Objects.equals(latestId, expectedAssociationId))
                    throw new IllegalStateException("O vínculo local mudou durante a conferência. Atualize a tabela.");
                if (expectedAssociationId != null) associations.delete(expectedAssociationId);
                templates.delete(serial,templateId);
                associations.resolve(serial, templateId);
                associations.completePendingDeletions(serial, templateId, "RECONCILED_ABSENT");
            });
        } catch (RuntimeException failure) {
            throw new DeletionFailure(reference, templateId, failure);
        }
    }

    public BiometricIntegrityService.Check verifyLocalIntegrity(){var actor=operator();var result=integrity.verifyLocal();revalidate(actor);return result;}
    public BiometricIntegrityService.Audit auditDuplicates(java.util.function.BooleanSupplier canceled,java.util.function.Consumer<String> progress){
        return exclusive(()->{var actor=operator();String serial=device().serialNumber();var result=integrity.audit(reader(),serial,canceled,progress,()->revalidate(actor));if(result.failureCode().equals("COMMUNICATION"))connectedSerial=null;revalidate(actor);return result;});
    }
    public record Details(String text,boolean canImport) { }
    public Details details(String associationId,boolean compareDevice){
        java.util.function.Supplier<Details> inspect=()->{
            var actor=operator();var a=associations.find(associationId).orElseThrow(()->new IllegalArgumentException("Vínculo não encontrado. Atualize a lista."));
            var owner=student(a.studentId(),false);String content=null,crypto="Não existe template local",presence="Não consultada",exact="Não verificada",similar="Não comparada";
            try{content=templates.read(a.deviceSerial(),a.templateId()).orElse(null);if(content!=null)crypto="AES-GCM e SHA-256 válidos";}catch(RuntimeException failure){crypto="Integridade não confirmada; preserve banco e chave";}
            if(compareDevice){
                var info=device();if(!info.serialNumber().equals(a.deviceSerial()))presence="Outro leitor conectado";
                else if(!await(reader().templateIds()).contains(a.templateId()))presence="Ausente";
                else{presence="ID presente";String remote=await(reader().exportTemplate(a.templateId()));if(content!=null){exact=TemplateCipher.hash(content).equals(TemplateCipher.hash(remote))?"Conteúdo idêntico":"Conteúdo divergente";similar=await(reader().matches(content,remote))?"Correspondência positiva pelo SDK":"Sem correspondência pelo SDK";}}
            }
            revalidate(actor);
            return new Details("Aluno: "+owner.fullName()+"\nDedo: "+a.fingerLabel()+"\nID: "+a.templateId()+"\nData do vínculo: "+a.createdAt()+"\nOrigem: "+associations.origin(a.deviceSerial(),a.templateId())+"\nSituação: vinculado\nBanco: "+crypto+"\nEquipamento: "+presence+"\nIgualdade exata: "+exact+"\nSimilaridade: "+similar+"\nConferência: "+java.time.Instant.now()+" (esta consulta; não é histórico persistido)",!templates.contains(a.deviceSerial(),a.templateId()));
        };
        return compareDevice?exclusive(inspect):inspect.get();
    }
    public void importLocalContent(String associationId,boolean confirmed){
        exclusive(()->{
            confirmation(confirmed);var actor=operator();var a=associations.find(associationId).orElseThrow(()->new IllegalArgumentException("Vínculo não encontrado."));
            if(templates.contains(a.deviceSerial(),a.templateId()))throw new IllegalStateException("Já existe conteúdo local. Nenhum registro criptografado será sobrescrito.");
            if(!a.deviceSerial().equals(device().serialNumber())||!await(reader().templateIds()).contains(a.templateId()))throw new IllegalStateException("Conecte o leitor do vínculo e confira a presença deste ID.");
            String content=await(reader().exportTemplate(a.templateId()));validateTemplate(content);
            integrity.requireUnique(reader(),a.deviceSerial(),content,a.templateId(),()->{revalidate(actor);checkCanceled();},text->{});
            captureOwner=actor;CompletableFuture<BiometricReader.Sample> proof;
            synchronized(enrollmentLock){revalidate(actor);checkCanceled();proof=reader().captureSample();}
            var captured=await(proof);validateTemplate(captured.template());
            if(captured.quality()<0||captured.quality()>100||!await(reader().matches(content,captured.template())))throw new IllegalStateException("A amostra não confirmou a titularidade do ID. Nenhum conteúdo foi importado.");
            if(!TemplateCipher.hash(content).equals(TemplateCipher.hash(await(reader().exportTemplate(a.templateId())))))throw new IllegalStateException("Conteúdo alterado durante a conferência. Atualize o inventário.");
            String compatibility=await(reader().templateCompatibility());
            transactions.executeWithoutResult(tx->{revalidate(actor);if(!associations.find(associationId).orElseThrow().equals(a))throw new IllegalStateException("Vínculo alterado. Atualize a lista.");templates.store(a,content,compatibility);associations.operation(UUID.randomUUID().toString(),a.studentId(),actor.id(),a.deviceSerial(),a.templateId(),"LINK","COMPLETED");});
            return null;
        });
    }
    public void recoverMissing(String associationId,boolean confirmed){
        exclusive(()->{
            confirmation(confirmed);var actor=operator();var a=associations.find(associationId).orElseThrow(()->new IllegalArgumentException("Vínculo não encontrado."));
            if(!a.deviceSerial().equals(device().serialNumber()))throw new IllegalStateException("Conecte o leitor original do vínculo.");
            if(await(reader().templateIds()).contains(a.templateId()))throw new IllegalStateException("O ID já existe no leitor. Nenhum conteúdo será sobrescrito.");
            String content=templates.read(a.deviceSerial(),a.templateId()).orElseThrow(()->new IllegalStateException("Template local ausente. Não há conteúdo para recuperar."));validateTemplate(content);
            String expected=templates.compatibility(a.deviceSerial(),a.templateId()),actual=await(reader().templateCompatibility());
            if(!expected.equals(actual))throw new IllegalStateException("Compatibilidade diferente da armazenada. Recuperação bloqueada; confira modelo, firmware e formato.");
            integrity.requireUnique(reader(),a.deviceSerial(),content,a.templateId(),()->{revalidate(actor);checkCanceled();},text->{});
            await(reader().saveNewTemplate(a.templateId(),content));
            if(!TemplateCipher.hash(content).equals(TemplateCipher.hash(await(reader().exportTemplate(a.templateId())))))throw new IllegalStateException("Reinserção não confirmada. Preserve os dados e confira o leitor; não repita automaticamente.");
            return null;
        });
    }

    public Identification identify() {
        return exclusive(() -> {
            Operator actor = operator();
            captureOwner = actor;
            String serial = device().serialNumber();
            beginCapture(actor);
            try {
                checkCanceled();
                var result = await(reader().identify());
                revalidate(actor);
                if (result.isEmpty()) return new Identification(IdentificationStatus.NOT_RECOGNIZED, null, serial, null);
                long id = result.getAsLong();
                var association = associations.find(serial, id);
                if (association.isEmpty()) return new Identification(IdentificationStatus.UNASSOCIATED, null, serial, id);
                var student = student(association.get().studentId(), false);
                return new Identification(student.active() ? IdentificationStatus.IDENTIFIED : IdentificationStatus.INACTIVE_STUDENT,
                        student, serial, id);
            } finally { captureOwner = null; }
        });
    }

    /** Runs on a different background Task so it remains available while enroll/identify block. */
    public void cancelCapture() {
        Operator actor = operator();
        Operator owner = captureOwner;
        if (owner == null) return;
        if (!owner.equals(actor)) throw new SecurityException("A captura pertence a outra sessão.");
        CompletableFuture<Void> cancellation;
        synchronized(enrollmentLock){
            if(activeEnrollment!=null && activeEnrollment.critical())return;
            cancelRequested = true;
            if(activeEnrollment!=null)activeEnrollment.cancel();
            cancellation=reader().cancelCapture();
        }
        await(cancellation);
    }

    private void beginCapture(Operator actor) {
        revalidate(actor);
        captureOwner = actor;
        checkCanceled();
    }

    private void checkCanceled() {
        if (cancelRequested) throw new BiometricException(BiometricException.Reason.CANCELED, "capturar", "CANCEL_REQUESTED");
    }

    private <T> T exclusive(Supplier<T> action) {
        operator();return exclusiveReader(action);
    }
    private <T> T exclusiveReader(Supplier<T> action){
        if (!busy.compareAndSet(false, true)) throw new IllegalStateException("O leitor está ocupado por outra operação.");
        cancelRequested = false;
        try { return action.get(); }
        catch (BiometricException e) {
            if (e.reason() == BiometricException.Reason.COMMUNICATION) connectedSerial = null;
            throw e;
        } finally { captureOwner = null; busy.set(false); }
    }

    private BiometricReader.Information device() {
        if (connectedSerial == null) throw new IllegalStateException("Leitor não conectado. A conexão é automática; aguarde a inicialização e tente novamente.");
        var info = await(reader().information());
        if (!connectedSerial.equals(serial(info))) {
            connectedSerial = null;
            throw new IllegalStateException("O dispositivo mudou. Confira o leitor e tente novamente.");
        }
        return info;
    }

    private static String serial(BiometricReader.Information info) {
        if (info.serialNumber() == null || info.serialNumber().isBlank())
            throw new IllegalStateException("O leitor não informou um número de série estável.");
        return info.serialNumber();
    }

    private BiometricReader reader() {
        var reader = readers.getIfAvailable();
        if (reader == null) throw new IllegalStateException("Biometria real desabilitada na configuração.");
        return reader;
    }

    private Operator operator() {
        authorization.require(Permission.MANAGE_BIOMETRICS);
        return new Operator(authorization.currentUser().id(), session.generation());
    }

    private void revalidate(Operator actor) {
        if (!actor.equals(operator())) throw new SecurityException("A sessão mudou durante a operação biométrica.");
    }

    private Student student(long id, boolean mustBeActive) {
        var student = students.find(id).orElseThrow(() -> new IllegalArgumentException("Aluno não encontrado."));
        if (mustBeActive && !student.active()) throw new IllegalArgumentException("Aluno inativo: cadastro biométrico não permitido.");
        return student;
    }

    private long allocate(Set<Long> used) {
        for (int i = 0; i < 100; i++) {
            long id = 1_000_000L + random.nextLong(1_000_000_000L);
            if (!used.contains(id)) return id;
        }
        throw new IllegalStateException("Não foi possível reservar um ID biométrico livre.");
    }

    private static String label(String label) {
        String value = label == null ? "" : label.strip();
        if (value.length() > 60) throw new IllegalArgumentException("Identificação do dedo deve ter até 60 caracteres.");
        return value;
    }

    private static void confirmation(boolean confirmed) {
        if (!confirmed) throw new IllegalArgumentException("Confirmação explícita necessária; nenhuma alteração realizada.");
    }

    private void markForReview(String id, String state, String code) {
        try { associations.state(id, state, code); }
        catch (RuntimeException ignored) { /* Durable RESERVED/CAPTURE_REQUESTED entry still signals recovery after restart. */ }
    }

    private static String code(RuntimeException e) {
        return e instanceof BiometricException bio ? bio.sdkCode() : "APPLICATION_OR_DATABASE_FAILURE";
    }

    /** Sample rejection (merging, capture or no finger) and capture timeout can be retried by the
     * operator without any system or connection change. */
    private static boolean recoverableCapture(RuntimeException failure) {
        return failure instanceof BiometricException bio
                && (bio.reason() == BiometricException.Reason.CAPTURE || bio.reason() == BiometricException.Reason.TIMEOUT);
    }

    private static <T> T await(CompletableFuture<T> future) {
        try { return future.join(); }
        catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) throw cause;
            throw new IllegalStateException("Falha na comunicação com o leitor.");
        }
    }
}
