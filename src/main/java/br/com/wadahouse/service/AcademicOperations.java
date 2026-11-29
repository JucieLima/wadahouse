package br.com.wadahouse.service;
import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.TrainingClassRepository;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
/** Transaction and live operator checks shared by lessons and attendance. No hardware or UI. */
@Component
public class AcademicOperations {
    private record Actor(long id,long generation) { }
    private final TrainingClassRepository classes;
    private final br.com.wadahouse.repository.TrainingSessionRepository lessons;
    private final AuthorizationService auth;
    private final SessionService session;
    private final TransactionTemplate transactions;
    private final ThreadLocal<Long> automationActor=new ThreadLocal<>();
    public AcademicOperations(TrainingClassRepository classes,br.com.wadahouse.repository.TrainingSessionRepository lessons,AuthorizationService auth,SessionService session,PlatformTransactionManager manager) {
        this.classes=classes;this.lessons=lessons;this.auth=auth;this.session=session;transactions=new TransactionTemplate(manager);
    }
    private Actor actor(Permission permission) { if(automationActor.get()!=null)return new Actor(automationActor.get(),-1);auth.require(permission);return new Actor(auth.currentUser().id(),session.generation()); }
    /** Internal lifecycle capability, never exposed to a controller. Existing FK attribution is
     * the session's creating operator; SYSTEM actions are separately audited explicitly. */
    <T>T automated(long responsible,Supplier<T> work){
        if(automationActor.get()!=null)throw new IllegalStateException("Operação automática já iniciada.");
        automationActor.set(responsible);try{return write(Permission.RUN_SESSIONS,work);}finally{automationActor.remove();}
    }
    private void check(Actor expected,Permission permission) {
        if(!expected.equals(actor(permission)))throw new SecurityException("A sessão mudou durante a operação. Atualize a tela.");
    }
    public <T>T read(Permission permission,Supplier<T> work) { var actor=actor(permission);T value=work.get();check(actor,permission);return value; }
    public <T>T write(Permission permission,Supplier<T> work) {
        var actor=actor(permission);
        try { return transactions.execute(tx -> {classes.lockWrites();check(actor,permission);T value=work.get();check(actor,permission);return value;}); }
        catch(DataAccessException failure) {
            String detail=String.valueOf(failure.getMostSpecificCause().getMessage());
            if(detail.contains("SQLITE_BUSY")||detail.contains("SQLITE_LOCKED"))throw new IllegalStateException("O banco está ocupado. Aguarde e tente novamente.");
            if(detail.contains("UNIQUE"))throw new IllegalArgumentException("Já existe um registro para esta aula e aluno ou para este horário. Atualize a tela.");
            throw failure;
        }
    }
    public TrainingClass requireClass(long id) {
        var value=classes.find(id).orElseThrow(() -> new IllegalArgumentException("Turma não encontrada."));
        if(!allowedClass(id))throw new SecurityException("Você só pode consultar e operar aulas das turmas em que atua atualmente.");
        return value;
    }
    public boolean allowedSession(TrainingSession lesson){return allowedClass(lesson.classId()) || auth.currentUser().role()==Role.TEACHER && lesson.teacherId()==operator();}
    public TrainingClass requireSession(TrainingSession lesson){
        if(!allowedSession(lesson))throw new SecurityException("Você só pode gerenciar aulas de suas turmas ou nas quais foi designado ministrante.");
        return classes.find(lesson.classId()).orElseThrow(()->new IllegalArgumentException("Turma não encontrada."));
    }
    public boolean allowedSessionClass(long id){return allowedClass(id) || lessons.taughtBy(operator()).stream().anyMatch(l->l.classId()==id);}
    public void requireSessionClass(long id){if(!allowedSessionClass(id))throw new SecurityException("Você não tem acesso às aulas desta turma.");}
    public boolean allowedClass(long id) { return automationActor.get()!=null || auth.currentUser().role()!=Role.TEACHER || classes.teaches(id,auth.currentUser().id()); }
    boolean system(){return automationActor.get()!=null;}
    public long operator() { return automationActor.get()!=null?automationActor.get():auth.currentUser().id(); }
    public boolean admin() { return automationActor.get()!=null || auth.currentUser().role()==Role.ADMIN || auth.currentUser().role()==Role.DEVELOPER; }
    public static String reason(String value) {
        String text=value==null?"":value.strip();
        if(text.isBlank())throw new IllegalArgumentException("Informe uma justificativa para a operação.");
        if(text.length()>2000)throw new IllegalArgumentException("A justificativa deve ter até 2000 caracteres.");return text;
    }
}
