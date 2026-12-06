package br.com.wadahouse;
import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;
class AdministratorTeachingTest {
 @TempDir Path directory;
 @Test void administratorTeachesAndRoleTransitionsKeepAssignmentsAndHistory(){
  try(var c=TestSupport.start(directory)){
   TestSupport.loginDeveloper(c);var users=c.getBean(UserManagementService.class);var classes=c.getBean(TrainingClassService.class);var lessons=c.getBean(TrainingSessionService.class);var repository=c.getBean(UserRepository.class);var jdbc=c.getBean(JdbcTemplate.class);
   var admin=users.save(null,"admin.docente","Administrador docente",Role.ADMIN,true,null,TestSupport.PASSWORD);
   users.save(null,"admin.reserva","Administrador reserva",Role.ADMIN,true,null,TestSupport.PASSWORD);
   var teacher=users.save(null,"docente","Professor",Role.TEACHER,true,null,TestSupport.PASSWORD);
   var student=users.save(null,"aluno.teste","Aluno",Role.STUDENT,true,null,TestSupport.PASSWORD);
   var inactive=users.save(null,"docente.inativo","Inativo",Role.TEACHER,false,null,TestSupport.PASSWORD);
   assertThat(classes.teacherOptions()).extracting(User::id).contains(admin.id(),teacher.id()).doesNotContain(student.id(),inactive.id(),repository.find("jucie").orElseThrow().id());
   assertThat(lessons.teacherOptions()).extracting(User::id).contains(admin.id(),teacher.id()).doesNotContain(student.id(),inactive.id());
   var group=classes.save(new TrainingClass(null,"Turma docente","","Jiu-Jitsu","Livre",null,true,null,null));classes.assignTeacher(group.id(),admin.id(),true);
   long binding=classes.teachers(group.id(),false).getFirst().assignment().id();
   users.save(admin.id(),admin.username(),admin.name(),Role.TEACHER,true,null,null);assertThat(classes.teachers(group.id(),false).getFirst().assignment().id()).isEqualTo(binding);
   users.save(admin.id(),admin.username(),admin.name(),Role.ADMIN,true,null,null);assertThat(classes.classesOfTeacher(admin.id())).extracting(s->s.trainingClass().id()).contains(group.id());
   var time=c.getBean(AcademicTime.class);var lesson=lessons.create(new TrainingSessionService.Draft(group.id(),time.today(),LocalTime.of(0,0),LocalTime.of(0,1),admin.id(),TrainingSession.Type.EXTRAORDINARY,null,"Aula do administrador",false),Set.of());
   jdbc.update("UPDATE app_user SET must_change_password=0 WHERE id=?",admin.id());c.getBean(AuthenticationService.class).login(admin.username(),TestSupport.PASSWORD);
   var running=lessons.start(lesson.id(),lesson.revision());assertThat(running.teacherId()).isEqualTo(admin.id());
   assertThat(c.getBean(AuthorizationService.class).can(Permission.RECORD_ATTENDANCE)).isTrue();
   TestSupport.loginDeveloper(c);assertThatThrownBy(()->users.save(admin.id(),admin.username(),admin.name(),Role.STUDENT,true,null,null)).hasMessageContaining("vínculos docentes");
   users.save(admin.id(),admin.username(),admin.name(),Role.ADMIN,false,null,null);assertThat(classes.teacherOptions()).extracting(User::id).doesNotContain(admin.id());assertThat(classes.teachers(group.id(),true)).anyMatch(t->t.assignment().id()==binding);
  }
 }
}
