package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import java.time.*;
import java.util.*;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/** Dados sintéticos exclusivamente em SQLite temporário; nenhuma geração operacional pelo painel. */
final class DashboardFixture {
    final ConfigurableApplicationContext context;
    final JdbcTemplate jdbc;
    final TrainingSessionRepository lessons;
    final LocalDate today;
    final AcademicTime clock;
    final long developer,teacher,otherTeacher,group,other,inactive,ownStudent;
    final long scheduled,cancelled,replacement,moved;
    DashboardFixture(ConfigurableApplicationContext context){
        this.context=context;TestSupport.loginDeveloper(context);jdbc=context.getBean(JdbcTemplate.class);
        lessons=context.getBean(TrainingSessionRepository.class);today=context.getBean(AcademicTime.class).today();
        Instant fixed=today.atTime(23,0).atZone(ZoneId.of("America/Fortaleza")).toInstant();
        clock=new AcademicTime("America/Fortaleza"){@Override public Instant now(){return fixed;}};
        var users=context.getBean(UserRepository.class);developer=context.getBean(AuthenticationService.class).requireUser().id();
        teacher=users.insert("dashboard-teacher","Professor do painel",TestSupport.HASH,Role.TEACHER,true,null);
        otherTeacher=users.insert("dashboard-other","Outro professor",TestSupport.HASH,Role.TEACHER,true,null);
        jdbc.update("UPDATE app_user SET must_change_password=0 WHERE role='TEACHER'");
        var classes=context.getBean(TrainingClassService.class);
        group=classes.save(new TrainingClass(null,"Turma do painel","","Jiu-Jitsu","Livre",null,true,null,null)).id();
        other=classes.save(new TrainingClass(null,"Outra turma do painel","","Jiu-Jitsu","Livre",null,true,null,null)).id();
        inactive=classes.save(new TrainingClass(null,"Turma inativa do painel","","Jiu-Jitsu","Livre",null,true,null,null)).id();
        classes.assignTeacher(group,teacher,true);classes.assignTeacher(other,otherTeacher,true);classes.assignTeacher(inactive,otherTeacher,true);
        classes.setActive(inactive,false);
        var repo=context.getBean(TrainingClassRepository.class);
        long recurring=repo.addSchedule(group,today.getDayOfWeek(),LocalTime.of(7,0),LocalTime.of(8,0),null);
        repo.addSchedule(group,today.getDayOfWeek(),LocalTime.of(9,0),LocalTime.of(10,0),null);
        long ended=repo.addSchedule(group,today.getDayOfWeek(),LocalTime.of(19,0),LocalTime.of(20,0),null);repo.endSchedule(ended);
        repo.addSchedule(other,today.getDayOfWeek(),LocalTime.of(11,0),LocalTime.of(12,0),null);
        repo.addSchedule(inactive,today.getDayOfWeek(),LocalTime.of(18,0),LocalTime.of(19,0),null);
        var students=context.getBean(StudentRepository.class);long first=0;
        for(Belt belt:Belt.values()){
            long id=students.insert(new Student(null,"Aluno "+belt.name(),"","",null,belt,null,true),"aluno");if(first==0)first=id;
        }
        ownStudent=first;
        long unknown=students.insert(new Student(null,"Aluno sem faixa","","",null,null,null,true),"aluno");
        students.insert(new Student(null,"Aluno inativo","","",null,Belt.BLACK,null,false),"aluno");
        repo.addEnrollment(group,ownStudent,"");repo.addEnrollment(other,ownStudent,"");
        // O marco é estabelecido explicitamente para os testes; triggers existentes são preservados.
        jdbc.update("UPDATE academic_calendar_epoch SET known_since=?",clock.at(today.minusDays(4),LocalTime.MIDNIGHT).toString());
        jdbc.update("UPDATE academy_settings SET name='Academia dos testes do painel',attendance_target='88' WHERE id=1");
        scheduled=lessons.insert(group,recurring,recurring,today,today,LocalTime.of(7,0),LocalTime.of(8,0),TrainingSession.Type.REGULAR,teacher,null,"Fixture regular",developer);
        event(scheduled,"GENERATED");
        long completed=lesson(group,today,9,TrainingSession.Status.COMPLETED,teacher,null);present(completed,ownStudent);present(completed,unknown);
        lessons.insertAttendance(completed,2L,ClassAttendance.Status.ABSENT,ClassAttendance.Source.MANUAL,"Ausência explícita de teste",false,developer);
        long running=lesson(other,today,11,TrainingSession.Status.IN_PROGRESS,otherTeacher,null);present(running,ownStudent);
        cancelled=lesson(group,today,13,TrainingSession.Status.CANCELLED,teacher,null);
        // Registro contraditório sintético comprova que o agregado nunca conta aula cancelada.
        present(cancelled,ownStudent);
        replacement=lesson(group,today,15,TrainingSession.Status.SCHEDULED,teacher,cancelled);
        moved=lessons.insert(group,recurring,recurring,today.minusDays(1),today,LocalTime.of(17,0),LocalTime.of(18,0),TrainingSession.Type.REGULAR,teacher,null,"Reagendada na fixture",developer);event(moved,"RESCHEDULED");
        lesson(inactive,today,18,TrainingSession.Status.COMPLETED,otherTeacher,null);
        present(lesson(group,today.minusDays(1),18,TrainingSession.Status.COMPLETED,teacher,null),ownStudent);
        present(lesson(group,today.minusDays(10),18,TrainingSession.Status.COMPLETED,teacher,null),ownStudent);
        present(lesson(group,today.plusDays(1),10,TrainingSession.Status.COMPLETED,teacher,null),ownStudent);
    }
    private long lesson(long classId,LocalDate day,int hour,TrainingSession.Status status,long teacher,Long original){
        long id=lessons.insert(classId,null,null,null,day,LocalTime.of(hour,0),LocalTime.of(hour+1,0),original==null?TrainingSession.Type.EXTRAORDINARY:TrainingSession.Type.REPLACEMENT,teacher,original,"Aula sintética",developer);
        lessons.status(id,status);event(id,status==TrainingSession.Status.CANCELLED?"CANCELLED":"CREATED");return id;
    }
    private void present(long lesson,long student){lessons.insertAttendance(lesson,student,ClassAttendance.Status.PRESENT,ClassAttendance.Source.MANUAL,"Conferência sintética",false,developer);}
    private void event(long id,String action){lessons.event(id,null,developer,action,"","","Evento sintético");}
    DashboardService service(DashboardRepository repository){return new DashboardService(context.getBean(SessionService.class),context.getBean(AuthorizationService.class),repository,
        context.getBean(AcademySettingsService.class),context.getBean(AcademicProgramRepository.class),clock,context.getBean(PlatformTransactionManager.class));}
    DashboardService service(){return service(context.getBean(DashboardRepository.class));}
}
