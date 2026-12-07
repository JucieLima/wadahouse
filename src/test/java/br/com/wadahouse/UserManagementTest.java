package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.service.*;
import br.com.wadahouse.repository.UserRepository;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class UserManagementTest {
    @TempDir Path directory;

    @Test void linkedNameComesFromAcademicRecordAndRenameIsTransactional(){
        try(var context=TestSupport.start(directory)){
            TestSupport.loginDeveloper(context);
            var students=context.getBean(StudentService.class);var accounts=context.getBean(UserManagementService.class);
            var academic=students.save(new Student(null,"Nome acadêmico","","",null,null,null,true));
            var other=students.save(new Student(null,"Outro aluno","","",null,null,null,true));
            var account=accounts.save(null,"vinculo.nome","Nome adulterado",Role.STUDENT,true,academic.id(),TestSupport.PASSWORD);
            assertThat(account.name()).isEqualTo(academic.fullName());
            var repo=context.getBean(UserRepository.class);var jdbc=context.getBean(JdbcTemplate.class);
            long revision=jdbc.queryForObject("SELECT profile_revision FROM app_user WHERE id=?",Long.class,account.id());
            students.save(new Student(academic.id(),"Nome acadêmico alterado","","",null,null,null,true));
            assertThat(repo.findById(account.id()).orElseThrow().name()).isEqualTo("Nome acadêmico alterado");
            assertThat(jdbc.queryForObject("SELECT name FROM app_user WHERE id=?",String.class,account.id())).isEqualTo("Nome acadêmico alterado");
            assertThat(jdbc.queryForObject("SELECT profile_revision FROM app_user WHERE id=?",Long.class,account.id())).isGreaterThan(revision);
            assertThat(repo.findById(account.id()).orElseThrow().username()).isEqualTo("vinculo.nome");
            assertThatThrownBy(()->students.save(new Student(academic.id(),"","","",null,null,null,true))).isInstanceOf(IllegalArgumentException.class);
            assertThat(repo.findById(account.id()).orElseThrow().name()).isEqualTo("Nome acadêmico alterado");
            jdbc.execute("CREATE TRIGGER fail_name_sync BEFORE UPDATE OF name ON app_user BEGIN SELECT RAISE(ABORT,'falha de teste'); END");
            assertThatThrownBy(()->students.save(new Student(academic.id(),"Renomeação sem confirmação","","",null,null,null,true))).isInstanceOf(RuntimeException.class);
            assertThat(students.search("Nome acadêmico alterado",null)).hasSize(1);
            assertThat(students.search("Renomeação sem confirmação",null)).isEmpty();
            jdbc.execute("DROP TRIGGER fail_name_sync");
            assertThat(accounts.save(account.id(),account.username(),"Ignorado",Role.STUDENT,true,other.id(),null).name()).isEqualTo(other.fullName());
            assertThat(accounts.save(account.id(),account.username(),"Nome livre",Role.STUDENT,true,null,null).name()).isEqualTo("Nome livre");
        }
    }

    @Test void managesAccountsAndEnforcesTargetAndActorPolicy() {
        try (var context = TestSupport.start(directory)) {
            TestSupport.loginDeveloper(context);
            var service = context.getBean(UserManagementService.class);
            var auth = context.getBean(AuthenticationService.class);
            var jdbc = context.getBean(JdbcTemplate.class);
            var repo = context.getBean(UserRepository.class);
            var admin = service.save(null, "admin", "Admin", Role.ADMIN, true, null, TestSupport.PASSWORD);
            auth.login("admin", TestSupport.PASSWORD);
            assertThatThrownBy(service::list).isInstanceOf(SecurityException.class);
            auth.changePassword(TestSupport.PASSWORD, "Nova senha admin 42!", "Nova senha admin 42!");
            for (Role role : new Role[]{Role.ADMIN, Role.TEACHER, Role.STUDENT}) {
                var user = service.save(null, "account-" + role.name().toLowerCase(), "Conta", role, true, null, TestSupport.PASSWORD);
                assertThat(user.passwordChangeRequired()).isTrue();
                assertThat(service.save(user.id(), user.username(), "Editada", role, false, null, null).active()).isFalse();
                assertThatThrownBy(() -> auth.login(user.username(), TestSupport.PASSWORD)).isInstanceOf(IllegalArgumentException.class);
                auth.login("admin", "Nova senha admin 42!");
                assertThat(service.save(user.id(), user.username(), "Editada", role, true, null, null).active()).isTrue();
            }
            assertThat(service.list()).noneMatch(u -> u.role() == Role.DEVELOPER);
            assertThatThrownBy(() -> service.save(null, "dev", "Dev", Role.DEVELOPER, true, null, TestSupport.PASSWORD)).isInstanceOf(SecurityException.class);
            long developer = repo.find("jucie").orElseThrow().id();
            assertThatThrownBy(() -> service.save(developer, "jucie", "Dev", Role.ADMIN, false, null, null)).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> service.save(admin.id(), "admin", "Admin", Role.ADMIN, false, null, null)).isInstanceOf(IllegalArgumentException.class);
            for (Role role : new Role[]{Role.TEACHER, Role.STUDENT}) {
                jdbc.update("UPDATE app_user SET must_change_password = 0 WHERE username = ?", "account-" + role.name().toLowerCase());
                auth.login("account-" + role.name().toLowerCase(), TestSupport.PASSWORD);
                assertThatThrownBy(service::list).isInstanceOf(SecurityException.class);
                assertThatThrownBy(() -> service.save(null, "forbidden", "X", Role.ADMIN, true, null, TestSupport.PASSWORD)).isInstanceOf(SecurityException.class);
            }
        }
    }

    @Test void studentQueriesOnlyLinkedRecordAndTeacherCannotWrite() {
        try (var context = TestSupport.start(directory)) {
            TestSupport.loginDeveloper(context);
            var students = context.getBean(StudentService.class);
            TestSupport.seedStudents(students);
            var own = students.search("", null).getFirst();
            var users = context.getBean(UserManagementService.class);
            var student = users.save(null, "student", "Student", Role.STUDENT, true, own.id(), TestSupport.PASSWORD);
            var teacher = users.save(null, "teacher", "Teacher", Role.TEACHER, true, null, TestSupport.PASSWORD);
            context.getBean(JdbcTemplate.class).update("UPDATE app_user SET must_change_password = 0");
            var auth = context.getBean(AuthenticationService.class);
            auth.login("student", TestSupport.PASSWORD);
            assertThat(students.search("", null)).containsExactly(own);
            assertThat(students.search("no match", null)).isEmpty();
            assertThatThrownBy(() -> students.deactivate(own.id())).isInstanceOf(SecurityException.class);
            context.getBean(JdbcTemplate.class).update("UPDATE app_user SET student_id = NULL WHERE id = ?", student.id());
            assertThat(students.search("", null)).isEmpty();
            auth.login("teacher", TestSupport.PASSWORD);
            assertThat(students.search("", null)).hasSize(5);
            assertThatThrownBy(() -> students.save(own)).isInstanceOf(SecurityException.class);
            TestSupport.loginDeveloper(context);
            users.save(teacher.id(), "teacher", "Teacher", Role.TEACHER, false, null, null);
            assertThatThrownBy(() -> auth.login("teacher", TestSupport.PASSWORD)).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
