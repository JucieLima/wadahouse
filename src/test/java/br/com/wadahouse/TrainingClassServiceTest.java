package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class TrainingClassServiceTest {
    @TempDir Path directory;
    private ConfigurableApplicationContext context;
    private TrainingClassService service;
    private JdbcTemplate jdbc;
    private long teacher,otherTeacher;
    private Student student,otherStudent;
    @BeforeEach void start() {
        context=TestSupport.start(directory); TestSupport.loginDeveloper(context);
        service=context.getBean(TrainingClassService.class);jdbc=context.getBean(JdbcTemplate.class);
        var users=context.getBean(UserRepository.class);
        teacher=users.insert("teacher","Professor Um",TestSupport.HASH,Role.TEACHER,true,null);
        otherTeacher=users.insert("other-teacher","Professora Dois",TestSupport.HASH,Role.TEACHER,true,null);
        jdbc.update("UPDATE app_user SET must_change_password=0 WHERE role='TEACHER'");
        student=context.getBean(StudentService.class).save(new Student(null,"Aluno Um","","",null,null,null,true));
        otherStudent=context.getBean(StudentService.class).save(new Student(null,"Aluno Dois","","",null,null,null,true));
    }
    @AfterEach void stop(){if(context!=null)context.close();}
    private TrainingClass create(String name,Integer capacity) { return service.save(new TrainingClass(null,name,"Descrição","Jiu-Jitsu","Livre",capacity,true,null,null)); }
    private ClassSchedule schedule(long id,String start,String end) { return service.saveSchedule(null,id,DayOfWeek.MONDAY,LocalTime.parse(start),LocalTime.parse(end)); }

    @Test void createsValidatesNormalizesAndUpdatesClasses() {
        var c=create("Adulto Iniciante",20);
        assertThat(c.id()).isPositive();assertThat(c.createdAt()).isNotNull();
        assertThatThrownBy(() -> create("  ÁDULTO   INICIANTE ",10)).hasMessageContaining("Já existe");
        assertThatThrownBy(() -> create(" ",20)).hasMessageContaining("obrigatório");
        assertThatThrownBy(() -> create("Inválida",0)).hasMessageContaining("positiva");
        var updated=service.save(new TrainingClass(c.id(),"Adulto","Texto","No-Gi","Avançado",null,true,null,null));
        assertThat(updated.modality()).isEqualTo("No-Gi");assertThat(updated.capacity()).isNull();assertThat(updated.createdAt()).isEqualTo(c.createdAt());
        assertThat(service.list(new TrainingClassService.Filter("ADULTO","no-gi",null,true))).hasSize(1);
    }

    @Test void deactivationPreservesRelationshipsAndBlocksNewEnrollment() {
        var c=create("Turma",2);var t=service.assignTeacher(c.id(),teacher,true);var s=schedule(c.id(),"18:00","19:00");
        var e=service.enroll(c.id(),student.id(),"");service.setActive(c.id(),false);
        assertThat(service.enrollments(c.id(),false)).hasSize(1);assertThat(service.schedules(c.id(),false)).contains(s);
        assertThat(service.teachers(c.id(),false).getFirst().assignment()).isEqualTo(t);
        assertThat(service.weeklySchedule()).isEmpty();
        assertThatThrownBy(() -> service.enroll(c.id(),otherStudent.id(),"")).hasMessageContaining("inativa");
        service.setActive(c.id(),true);assertThat(service.enrollments(c.id(),true).getFirst().enrollment()).isEqualTo(e);
    }

    @Test void rejectsCapacityReductionBelowActiveEnrollmentAndCountsVacancies() {
        var c=create("Turma",1);service.enroll(c.id(),student.id(),"");
        assertThat(service.details(c.id()).vacancies()).isZero();
        assertThatThrownBy(() -> service.save(new TrainingClass(c.id(),c.name(),"","","",0,true,null,null))).hasMessageContaining("positiva");
        var unlimited=create("Sem limite",null);service.enroll(unlimited.id(),student.id(),"");service.enroll(unlimited.id(),otherStudent.id(),"");
        assertThatThrownBy(() -> service.save(new TrainingClass(unlimited.id(),unlimited.name(),"","","",1,true,null,null))).hasMessageContaining("menor");
        assertThat(service.details(unlimited.id()).vacancies()).isNull();
    }

    @Test void managesTeachersAndPreservesResponsibilityHistory() {
        var c=create("Turma",null);var first=service.assignTeacher(c.id(),teacher,true);
        assertThatThrownBy(() -> service.assignTeacher(c.id(),teacher,false)).hasMessageContaining("já atua");
        var second=service.assignTeacher(c.id(),otherTeacher,false); service.setResponsible(second.id());
        assertThat(service.details(c.id()).responsible()).isEqualTo("Professora Dois");
        assertThat(service.teachers(c.id(),false)).hasSize(2);assertThat(service.teachers(c.id(),true)).hasSize(4);
        assertThat(service.teachers(c.id(),true).stream().filter(t -> t.assignment().id()==first.id()).findFirst().orElseThrow().assignment().active()).isFalse();
        var responsible=service.teachers(c.id(),false).stream().filter(t -> t.assignment().responsible()).findFirst().orElseThrow();
        service.endTeacher(responsible.assignment().id());assertThat(service.details(c.id()).responsible()).isEqualTo("Não definido");
    }

    @Test void refusesNonTeachersAndDisabledAccounts() {
        var c=create("Turma",null);
        assertThatThrownBy(() -> service.assignTeacher(c.id(),context.getBean(UserRepository.class).find("jucie").orElseThrow().id(),true)).hasMessageContaining("perfil");
        jdbc.update("UPDATE app_user SET active=0 WHERE id=?",teacher);
        assertThatThrownBy(() -> service.assignTeacher(c.id(),teacher,true)).hasMessageContaining("ativa");
    }

    @Test void validatesSchedulesAllowsAdjacencyAndKeepsVersions() {
        var c=create("Turma",null);var first=schedule(c.id(),"18:00","19:00");schedule(c.id(),"19:00","20:00");
        assertThatThrownBy(() -> schedule(c.id(),"18:30","19:30")).hasMessageContaining("sobrepõe");
        assertThatThrownBy(() -> schedule(c.id(),"18:00","19:00")).hasMessageContaining("duplica");
        assertThatThrownBy(() -> schedule(c.id(),"20:00","19:00")).hasMessageContaining("início");
        assertThatThrownBy(() -> service.saveSchedule(null,c.id(),null,LocalTime.NOON,LocalTime.of(13,0))).hasMessageContaining("dia");
        assertThatThrownBy(() -> service.saveSchedule(null,c.id(),DayOfWeek.MONDAY,LocalTime.of(17,0,1),LocalTime.of(18,0))).hasMessageContaining("HH:mm");
        var version=service.saveSchedule(first.id(),c.id(),DayOfWeek.WEDNESDAY,LocalTime.of(18,0),LocalTime.of(19,0));
        assertThat(version.supersedesId()).isEqualTo(first.id());assertThat(service.schedules(c.id(),true)).hasSize(3);
        service.endSchedule(version.id());assertThat(service.schedules(c.id(),false)).hasSize(1);
    }

    @Test void failedScheduleEditRollsBackPreviousVersion() {
        var c=create("Turma",null);var first=schedule(c.id(),"18:00","19:00");schedule(c.id(),"19:00","20:00");
        assertThatThrownBy(() -> service.saveSchedule(first.id(),c.id(),DayOfWeek.MONDAY,LocalTime.of(19,30),LocalTime.of(20,30))).isInstanceOf(IllegalArgumentException.class);
        assertThat(service.schedules(c.id(),false)).contains(first);assertThat(service.schedules(c.id(),true)).hasSize(2);
    }

    @Test void confirmsOtherClassConflictsForScheduleTeacherAssignmentAndActivation() {
        var a=create("Turma A",null);var b=create("Turma B",null);
        service.assignTeacher(a.id(),teacher,true);service.assignTeacher(b.id(),teacher,false);schedule(a.id(),"18:00","19:00");
        var conflict=conflict(() -> schedule(b.id(),"18:30","19:30"));
        assertThat(conflict.conflicts().getFirst().sharedTeacher()).isTrue();
        var assignment=service.teachers(b.id(),false).getFirst().assignment();service.endTeacher(assignment.id());
        service.saveSchedule(null,b.id(),DayOfWeek.MONDAY,LocalTime.of(18,30),LocalTime.of(19,30),conflict.scheduleIds());
        var teacherConflict=conflict(() -> service.assignTeacher(b.id(),teacher,true));
        service.assignTeacher(b.id(),teacher,true,teacherConflict.scheduleIds());
        service.setActive(b.id(),false);
        var activation=conflict(() -> service.setActive(b.id(),true));
        assertThat(service.details(b.id()).trainingClass().active()).isFalse();
        service.setActive(b.id(),true,activation.scheduleIds());
        assertThat(service.details(b.id()).trainingClass().active()).isTrue();
    }

    private TrainingClassService.ScheduleConflictException conflict(Runnable work) {
        try {work.run();throw new AssertionError("A sobreposição deveria exigir confirmação.");}
        catch(TrainingClassService.ScheduleConflictException e){return e;}
    }

    @Test void enrollsMultipleClassesPreventsDuplicatesAndKeepsEndedHistory() {
        var a=create("Turma A",1);var b=create("Turma B",2);var e=service.enroll(a.id(),student.id(),"Observação");
        service.enroll(b.id(),student.id(),"");
        assertThatThrownBy(() -> service.enroll(a.id(),student.id(),"")).hasMessageContaining("já possui");
        assertThatThrownBy(() -> service.enroll(a.id(),otherStudent.id(),"")).hasMessageContaining("sem vagas");
        service.endEnrollment(e.id());var again=service.enroll(a.id(),student.id(),"");
        assertThat(again.id()).isNotEqualTo(e.id());assertThat(service.enrollments(a.id(),true)).hasSize(2);
        assertThat(service.enrollments(a.id(),false)).hasSize(1);
        context.getBean(StudentService.class).deactivate(otherStudent.id());
        assertThatThrownBy(() -> service.enroll(b.id(),otherStudent.id(),"")).hasMessageContaining("inativo");
    }

    @Test void transfersAtomicallyAndKeepsHistory() {
        var a=create("Turma A",2);var b=create("Turma B",1);var source=service.enroll(a.id(),student.id(),"Origem");
        var target=service.transfer(source.id(),b.id(),"Transferência");
        assertThat(target.classId()).isEqualTo(b.id());assertThat(target.studentId()).isEqualTo(student.id());
        assertThat(service.enrollments(a.id(),false)).isEmpty();assertThat(service.enrollments(a.id(),true)).hasSize(1);
        assertThat(service.enrollments(a.id(),true).getFirst().enrollment().endedAt()).isNotNull();
        var another=service.enroll(a.id(),otherStudent.id(),"");
        assertThatThrownBy(() -> service.transfer(another.id(),b.id(),"")).hasMessageContaining("sem vagas");
        assertThat(service.enrollments(a.id(),false).getFirst().enrollment().id()).isEqualTo(another.id());
    }

    @Test void transferInsertionFailureRollsBackSourceClosure() {
        var a=create("Turma A",2);var b=create("Turma B",2);var source=service.enroll(a.id(),student.id(),"");
        jdbc.execute("CREATE TRIGGER fail_transfer BEFORE INSERT ON class_enrollment WHEN NEW.class_id="+b.id()+" BEGIN SELECT RAISE(ABORT,'test failure'); END");
        assertThatThrownBy(() -> service.transfer(source.id(),b.id(),"")).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(service.enrollments(a.id(),false).getFirst().enrollment()).isEqualTo(source);
        assertThat(service.enrollments(b.id(),true)).isEmpty();
    }

    @Test void persistsClassesSchedulesTeachersAndEnrollmentsAcrossRestart() {
        var c=create("Turma",3);service.assignTeacher(c.id(),teacher,true);schedule(c.id(),"18:00","19:00");service.enroll(c.id(),student.id(),"");
        context.close();context=TestSupport.start(directory);TestSupport.loginDeveloper(context);service=context.getBean(TrainingClassService.class);
        assertThat(service.details(c.id()).enrolled()).isEqualTo(1);assertThat(service.weeklySchedule()).hasSize(1);
        assertThat(service.teachers(c.id(),false)).hasSize(1);
    }

    @Test void teacherCanReadOnlyCurrentAssignedClassesAndTheirStudents() {
        var a=create("Turma A",null);var b=create("Turma B",null);var assignment=service.assignTeacher(a.id(),teacher,true);
        service.assignTeacher(b.id(),otherTeacher,true);service.enroll(a.id(),student.id(),"");schedule(a.id(),"18:00","19:00");
        context.getBean(AuthenticationService.class).login("teacher",TestSupport.PASSWORD);
        assertThat(service.list(null)).extracting(s -> s.trainingClass().id()).containsExactly(a.id());
        assertThat(service.classesOfTeacher(teacher)).hasSize(1);assertThat(service.weeklySchedule()).hasSize(1);
        assertThat(service.enrollments(a.id(),true)).hasSize(1);
        assertThatThrownBy(() -> service.details(b.id())).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.enrollments(b.id(),true)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.classesOfTeacher(otherTeacher)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(service::studentOptions).isInstanceOf(SecurityException.class);
        TestSupport.loginDeveloper(context);service.endTeacher(assignment.id());context.getBean(AuthenticationService.class).login("teacher",TestSupport.PASSWORD);
        assertThat(service.list(null)).isEmpty();assertThatThrownBy(() -> service.details(a.id())).isInstanceOf(SecurityException.class);
    }

    @ParameterizedTest @EnumSource(value=Role.class,names={"TEACHER","STUDENT"})
    void rejectsUnauthorizedWritesAtServiceBoundary(Role role) {
        var c=create("Turma",null);schedule(c.id(),"18:00","19:00");
        jdbc.update("UPDATE app_user SET role=? WHERE username='jucie'",role.name());
        assertThatThrownBy(() -> create("Negada",2)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.setActive(c.id(),false)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.assignTeacher(c.id(),teacher,true)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.setResponsible(1)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.endTeacher(1)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> schedule(c.id(),"18:00","19:00")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.endSchedule(1)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.enroll(c.id(),student.id(),"")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.endEnrollment(1)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.transfer(1,c.id(),"")).isInstanceOf(SecurityException.class);
        if(role==Role.STUDENT)assertThatThrownBy(() -> service.list(null)).isInstanceOf(SecurityException.class);
    }

    @org.junit.jupiter.api.Tag("concurrency")
    @Test void concurrentEnrollmentsAcrossContextsCannotOverfillOneRemainingVacancy() throws Exception {
        var c=create("Última vaga",1);
        try(var second=TestSupport.start(directory)) {
            TestSupport.loginDeveloper(second);var otherService=second.getBean(TrainingClassService.class);
            var gate=new CountDownLatch(1);
            var one=CompletableFuture.supplyAsync(() -> attempt(gate,() -> service.enroll(c.id(),student.id(),"")));
            var two=CompletableFuture.supplyAsync(() -> attempt(gate,() -> otherService.enroll(c.id(),otherStudent.id(),"")));
            gate.countDown();
            assertThat(List.of(one.get(15,TimeUnit.SECONDS),two.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder("OK","FULL");
            assertThat(service.details(c.id()).enrolled()).isEqualTo(1);
        }
    }

    @Test void supportsDifferentDaysAndWarnsForOtherClassesWithoutSharedTeacher() {
        var a=create("Turma A",null);var b=create("Turma B",null);
        schedule(a.id(),"14:00","15:00");
        service.saveSchedule(null,a.id(),DayOfWeek.TUESDAY,LocalTime.of(19,0),LocalTime.of(20,0));
        service.saveSchedule(null,a.id(),DayOfWeek.WEDNESDAY,LocalTime.of(19,0),LocalTime.of(20,0));
        assertThat(service.currentSchedules(a.id())).hasSize(3);
        var warning=conflict(() -> schedule(b.id(),"14:30","15:30"));
        assertThat(warning.conflicts().getFirst().className()).isEqualTo(a.name());
        assertThat(warning.conflicts().getFirst().sharedTeacher()).isFalse();
        assertThat(service.currentSchedules(b.id())).isEmpty();
        service.saveSchedule(null,b.id(),DayOfWeek.MONDAY,LocalTime.of(14,30),LocalTime.of(15,30),warning.scheduleIds());
        assertThat(service.currentSchedules(b.id())).hasSize(1);
        assertThatThrownBy(() -> service.saveSchedule(null,a.id(),DayOfWeek.MONDAY,LocalTime.of(14,10),LocalTime.of(14,50),warning.scheduleIds()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mesma turma");
    }

    @Test void newConflictAfterConfirmationRequiresAnotherConfirmation() {
        var a=create("Turma A",null);var b=create("Turma B",null);var c=create("Turma C",null);
        schedule(a.id(),"18:00","19:00");
        var first=conflict(() -> schedule(b.id(),"18:30","19:30"));
        var cWarning=conflict(() -> schedule(c.id(),"18:30","19:30"));
        service.saveSchedule(null,c.id(),DayOfWeek.MONDAY,LocalTime.of(18,30),LocalTime.of(19,30),cWarning.scheduleIds());
        var second=conflict(() -> service.saveSchedule(null,b.id(),DayOfWeek.MONDAY,LocalTime.of(18,30),LocalTime.of(19,30),first.scheduleIds()));
        assertThat(second.scheduleIds()).hasSize(2);assertThat(service.currentSchedules(b.id())).isEmpty();
    }

    @Test void batchActionsToggleDeleteAndKeepHistoricalRows() {
        var c=create("Turma",null);var one=schedule(c.id(),"18:00","19:00");var two=schedule(c.id(),"19:00","20:00");
        var ids=Set.of(one.id(),two.id());
        assertThat(service.applyScheduleAction(c.id(),ids,TrainingClassService.ScheduleAction.DEACTIVATE,Set.of())).isEqualTo(2);
        assertThat(service.weeklySchedule()).isEmpty();
        assertThat(service.applyScheduleAction(c.id(),ids,TrainingClassService.ScheduleAction.ACTIVATE,Set.of())).isEqualTo(2);
        assertThat(service.weeklySchedule()).hasSize(2);
        assertThat(service.applyScheduleAction(c.id(),ids,TrainingClassService.ScheduleAction.DELETE,Set.of())).isEqualTo(2);
        assertThat(service.currentSchedules(c.id())).isEmpty();assertThat(service.weeklySchedule()).isEmpty();
        assertThat(service.schedules(c.id(),true)).hasSize(2).allMatch(s -> s.deletedAt()!=null);
        assertThatThrownBy(() -> service.applyScheduleAction(c.id(),Set.of(one.id()),TrainingClassService.ScheduleAction.ACTIVATE,Set.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("excluído");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_schedule_event WHERE action='DELETE'",Integer.class)).isEqualTo(2);
    }

    @Test void batchActivationCannotCreateSameClassOverlapAndRollsBackAllRows() {
        var c=create("Turma",null);var first=schedule(c.id(),"18:00","19:00");var second=schedule(c.id(),"19:00","20:00");
        service.applyScheduleAction(c.id(),Set.of(first.id(),second.id()),TrainingClassService.ScheduleAction.DEACTIVATE,Set.of());
        var edited=service.saveSchedule(second.id(),c.id(),DayOfWeek.MONDAY,LocalTime.of(18,30),LocalTime.of(19,30));
        assertThat(edited.active()).isFalse();
        assertThatThrownBy(() -> service.applyScheduleAction(c.id(),Set.of(first.id(),edited.id()),TrainingClassService.ScheduleAction.ACTIVATE,Set.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mesma turma");
        assertThat(service.currentSchedules(c.id())).hasSize(2).noneMatch(ClassSchedule::active);
    }

    @Test void emptyOrForeignOrStaleSelectionsDoNotMutateSchedules() {
        var a=create("Turma A",null);var b=create("Turma B",null);var slot=schedule(a.id(),"18:00","19:00");
        assertThatThrownBy(() -> service.applyScheduleAction(a.id(),Set.of(),TrainingClassService.ScheduleAction.DELETE,Set.of())).hasMessageContaining("Marque");
        assertThatThrownBy(() -> service.applyScheduleAction(a.id(),Set.of(slot.id()),null,Set.of())).hasMessageContaining("ação");
        assertThatThrownBy(() -> service.applyScheduleAction(b.id(),Set.of(slot.id()),TrainingClassService.ScheduleAction.DELETE,Set.of())).hasMessageContaining("outra turma");
        assertThatThrownBy(() -> service.applyScheduleAction(a.id(),Set.of(slot.id(),99999L),TrainingClassService.ScheduleAction.DELETE,Set.of())).hasMessageContaining("não encontrado");
        assertThat(service.currentSchedules(a.id())).containsExactly(slot);
    }

    @Test void teachersCanManageSchedulesOnlyForTheirAssignedClasses() {
        var a=create("Turma A",null);var b=create("Turma B",null);service.assignTeacher(a.id(),teacher,true);
        context.getBean(AuthenticationService.class).login("teacher",TestSupport.PASSWORD);
        var slot=schedule(a.id(),"18:00","19:00");
        assertThatThrownBy(() -> schedule(b.id(),"18:00","19:00")).isInstanceOf(SecurityException.class);
        service.applyScheduleAction(a.id(),Set.of(slot.id()),TrainingClassService.ScheduleAction.DEACTIVATE,Set.of());
        assertThat(service.currentSchedules(a.id()).getFirst().active()).isFalse();
        assertThatThrownBy(() -> create("Negada",1)).isInstanceOf(SecurityException.class);
    }

    @Test void scheduleMigrationAddsDeletionMetadataWithoutLosingExistingRows() {
        var c=create("Turma",null);var slot=schedule(c.id(),"18:00","19:00");
        jdbc.execute("ALTER TABLE class_schedule DROP COLUMN deleted_at");context.close();
        context=TestSupport.start(directory);TestSupport.loginDeveloper(context);service=context.getBean(TrainingClassService.class);
        assertThat(service.currentSchedules(c.id())).containsExactly(slot);
    }
    private String attempt(CountDownLatch gate,Runnable work) {
        try { gate.await(5,TimeUnit.SECONDS);work.run();return "OK"; }
        catch(IllegalArgumentException e){if(e.getMessage().contains("sem vagas"))return "FULL";throw e;}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
    }
}
