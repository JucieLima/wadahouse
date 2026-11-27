package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.model.DashboardData.*;
import br.com.wadahouse.repository.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static br.com.wadahouse.model.Permission.*;

@Service
public class DashboardService {
    private final SessionService session;
    private final AuthorizationService authorization;
    private final DashboardRepository repository;
    private final AcademySettingsService academy;
    private final AcademicProgramRepository program;
    private final AcademicTime time;
    private final TransactionTemplate reads;
    public DashboardService(SessionService session,AuthorizationService authorization,DashboardRepository repository,
            AcademySettingsService academy,AcademicProgramRepository program,AcademicTime time,PlatformTransactionManager manager){
        this.session=session;this.authorization=authorization;this.repository=repository;this.academy=academy;this.program=program;this.time=time;
        reads=new TransactionTemplate(manager);reads.setReadOnly(true);
    }
    public long sessionStamp(){return session.currentGeneration();}
    public boolean isCurrent(long stamp){return session.isCurrent(stamp);}
    private User require(long stamp){
        if(!session.isCurrent(stamp))throw new SecurityException("Sua sessão mudou. Reabra o Dashboard para continuar.");
        authorization.require(VIEW_DASHBOARD);return authorization.currentUser();
    }
    public DashboardData load(long stamp,int days){
        if(!Set.of(7,30,90).contains(days))throw new IllegalArgumentException("Escolha um período de 7, 30 ou 90 dias.");
        User actor=require(stamp);
        var result=reads.execute(tx->{
            var permissions=EnumSet.noneOf(Permission.class);
            var allowed=authorization.permissions();
            for(var p:List.of(READ_STUDENTS,WRITE_STUDENTS,VIEW_CLASSES,VIEW_SESSIONS,VIEW_ATTENDANCE_HISTORY,MANAGE_ACADEMY_SETTINGS))if(allowed.contains(p))permissions.add(p);
            Instant now=time.now();LocalDate today=time.date(now),from=today.minusDays(days-1L);
            boolean personal=actor.role()==Role.STUDENT;Long teacher=actor.role()==Role.TEACHER?actor.id():null;
            String institution=academy.institutionalIdentity().data().name();if(institution.isBlank())institution="WadaHouse";
            Long students=null,classes=null,schedules=null,present=null;LocalDate known=null;
            List<BeltCount> belts=new ArrayList<>();List<DailyPresence> daily=new ArrayList<>();
            if(permissions.contains(READ_STUDENTS)){
                var counts=repository.students(personal,actor.studentId());students=counts.stream().mapToLong(DashboardRepository.StudentCount::count).sum();
                long total=students;
                counts.stream().sorted(Comparator.comparingInt(c->c.belt()==null?Belt.values().length:c.belt().ordinal()))
                    .forEach(c->belts.add(new BeltCount(c.belt(),c.count(),total==0?0:100.0*c.count()/total)));
            }
            if(permissions.contains(VIEW_CLASSES)){
                var counts=repository.classes(teacher);classes=counts.classes();schedules=counts.schedules();
            }
            var agenda=permissions.contains(VIEW_SESSIONS)?repository.agenda(today,teacher):List.<AgendaItem>of();
            List<RecentActivity> activities=List.of();
            if(permissions.contains(VIEW_ATTENDANCE_HISTORY)){
                known=time.date(program.knownSince());
                var counts=repository.presences(from,today,now.atZone(time.zone()).format(DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm")),teacher);
                present=counts.values().stream().mapToLong(Long::longValue).sum();
                for(LocalDate date=from;!date.isAfter(today);date=date.plusDays(1)){
                    Long count=counts.get(date);
                    // Sem registro antes do marco conhecido é uma lacuna, não um zero histórico inventado.
                    if(count==null&&!date.isBefore(known))count=0L;
                    daily.add(new DailyPresence(date,count));
                }
                activities=repository.activities(teacher);
            }
            return new DashboardData(institution,actor.name(),personal,today,now,time.zone(),days,permissions,students,classes,schedules,present,
                known,daily,belts,agenda,activities);
        });
        User current=require(stamp);
        if(current.id()!=actor.id()||current.role()!=actor.role()||!Objects.equals(current.studentId(),actor.studentId()))
            throw new SecurityException("As permissões da sua conta mudaram. Reabra o Dashboard para atualizar seu acesso.");
        return result;
    }
}
