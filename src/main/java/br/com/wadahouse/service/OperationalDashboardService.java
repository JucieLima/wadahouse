package br.com.wadahouse.service;

import br.com.wadahouse.model.Permission;
import br.com.wadahouse.repository.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class OperationalDashboardService {
    public record PendingRow(long id,String description,List<ClassAttendanceService.MonitorLesson> candidates){@Override public String toString(){return description;}}
    public record Data(String state,List<AttendanceAutomationRepository.Notice> notices,List<PendingRow> pending,boolean canMonitor) { }
    private final AttendanceAutomationRepository repository;
    private final TrainingSessionRepository lessons;
    private final StudentRepository students;
    private final AcademicOperations ops;
    private final AuthorizationService auth;
    private final BiometricAttendanceMonitor monitor;
    private final ClassAttendanceService attendance;
    private final SessionService identity;
    public OperationalDashboardService(AttendanceAutomationRepository repository,TrainingSessionRepository lessons,StudentRepository students,
            AcademicOperations ops,AuthorizationService auth,BiometricAttendanceMonitor monitor,ClassAttendanceService attendance,SessionService identity){
        this.repository=repository;this.lessons=lessons;this.students=students;this.ops=ops;this.auth=auth;this.monitor=monitor;this.attendance=attendance;this.identity=identity;
    }
    public long sessionStamp(){return identity.currentGeneration();}
    public boolean isCurrent(long stamp){return identity.isCurrent(stamp);}
    public Data load(){return ops.read(Permission.VIEW_SESSIONS,()->{
        var notices=repository.notices().stream().filter(n->n.sessionId()==null?ops.admin():lessons.find(n.sessionId()).map(s->ops.allowedClass(s.classId())).orElse(false)).map(n->{
            if(n.sessionId()==null)return n;
            var lesson=lessons.find(n.sessionId()).orElseThrow();
            return new AttendanceAutomationRepository.Notice(n.key(),n.sessionId(),ops.requireClass(lesson.classId()).name()+" — "+lesson.date().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))+" "+lesson.start()+"–"+lesson.end()+". "+n.message());
        }).toList();
        var pending=ops.admin() && auth.can(Permission.RECORD_ATTENDANCE)?repository.pending().stream().map(p->new PendingRow(p.id(),
            students.find(p.studentId()).orElseThrow().fullName()+" — "+p.identifiedAt().atZone(attendance.academyZone()).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")),
            p.candidates().stream().map(id->lessons.find(id).orElseThrow()).map(s->new ClassAttendanceService.MonitorLesson(s,ops.requireClass(s.classId()).name())).toList())).toList():List.<PendingRow>of();
        var s=monitor.snapshot();
        String status=s.state()==BiometricAttendanceMonitor.State.WAITING?"Ativo — aguardando digital":s.message();
        return new Data(monitor.enabled()?status:"Biometria desabilitada na configuração.",notices,pending,auth.can(Permission.MANAGE_BIOMETRICS)&&auth.can(Permission.RECORD_ATTENDANCE));
    });}
    public void resolve(long stamp,long pending,long session,String reason){
        ops.write(Permission.RECORD_ATTENDANCE,()->{
            if(!identity.isCurrent(stamp))throw new SecurityException("Sua sessão mudou. Reabra o Dashboard para atribuir a presença.");
            auth.require(Permission.MANAGE_BIOMETRICS);attendance.resolveIdentification(pending,session,reason);
            if(!identity.isCurrent(stamp))throw new SecurityException("Sua sessão mudou durante a atribuição. Atualize o Dashboard.");return null;
        });
    }
}
