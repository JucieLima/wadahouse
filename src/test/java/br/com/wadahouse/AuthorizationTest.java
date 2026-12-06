package br.com.wadahouse;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.UserRepository;
import br.com.wadahouse.service.*;
import java.nio.file.Path;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class AuthorizationTest {
    @TempDir Path directory;

    @ParameterizedTest
    @EnumSource(Role.class)
    void enforcesRoleMatrixAndServiceBoundaries(Role role) {
        try (var context = TestSupport.start(directory)) {
            var repository = context.getBean(UserRepository.class);
            long id = repository.insert("role-test", "Pessoa de teste", TestSupport.HASH, role, true, null);
            var jdbc = context.getBean(JdbcTemplate.class);
            // toString() is a translated label; storage and round trips must keep enum codes.
            assertThat(jdbc.queryForObject("SELECT role FROM app_user WHERE id = ?", String.class, id)).isEqualTo(role.name());
            assertThat(repository.findById(id).orElseThrow().role()).isEqualTo(role);
            repository.update(id, "role-test", "Nome atualizado", role, true, null);
            assertThat(jdbc.queryForObject("SELECT role FROM app_user WHERE id = ?", String.class, id)).isEqualTo(role.name());
            assertThat(repository.find("role-test").orElseThrow().role()).isEqualTo(role);
            jdbc.update("UPDATE app_user SET must_change_password = 0 WHERE id = ?", id);
            var auth = context.getBean(AuthenticationService.class);
            var authorization = context.getBean(AuthorizationService.class);
            var students = context.getBean(StudentService.class);
            auth.login("role-test", TestSupport.PASSWORD);
            EnumSet<Permission> expected = switch (role) {
                case DEVELOPER, ADMIN -> EnumSet.allOf(Permission.class);
                case TEACHER -> EnumSet.of(Permission.VIEW_DASHBOARD, Permission.READ_STUDENTS,
                        Permission.VIEW_CLASSES, Permission.MANAGE_CLASS_SCHEDULES, Permission.VIEW_SESSIONS, Permission.RUN_SESSIONS,
                        Permission.RECORD_ATTENDANCE, Permission.VIEW_ATTENDANCE_HISTORY);
                case STUDENT -> EnumSet.of(Permission.VIEW_DASHBOARD, Permission.READ_STUDENTS);
            };
            assertThat(authorization.permissions()).isEqualTo(expected);
            for (Permission permission : Permission.values()) {
                assertThat(authorization.can(permission)).as("%s / %s", role, permission).isEqualTo(expected.contains(permission));
                if (expected.contains(permission)) authorization.require(permission);
                else assertThatThrownBy(() -> authorization.require(permission)).isInstanceOf(SecurityException.class);
            }
            if (role == Role.TEACHER || role == Role.STUDENT) {
                assertThatThrownBy(() -> students.save(new Student(null, "Negado", "", "", null, null, null, true)))
                        .isInstanceOf(SecurityException.class);
                assertThatThrownBy(() -> students.deactivate(1L)).isInstanceOf(SecurityException.class);
                assertThat(students.search("", null)).isEmpty();
            } else {
                assertThat(TestSupport.seedStudents(students)).isEqualTo(5);
            }
            assertThat(authorization.can(null)).isFalse();
            auth.logout();
            assertThat(authorization.can(Permission.VIEW_DASHBOARD)).isFalse();
            assertThatThrownBy(() -> students.search("", null)).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test void rejectsDisabledUsersAndRevalidatesSessionAfterRoleOrStatusChanges() {
        try (var context = TestSupport.start(directory)) {
            TestSupport.loginDeveloper(context);
            var auth = context.getBean(AuthenticationService.class);
            var session = context.getBean(SessionService.class);
            var authorization = context.getBean(AuthorizationService.class);
            var jdbc = context.getBean(JdbcTemplate.class);
            assertThat(authorization.can(Permission.WRITE_STUDENTS)).isTrue();
            jdbc.update("UPDATE app_user SET role = 'STUDENT' WHERE username = 'jucie'");
            assertThat(session.requireUser().role()).isEqualTo(Role.STUDENT);
            assertThat(authorization.can(Permission.WRITE_STUDENTS)).isFalse();
            jdbc.update("UPDATE app_user SET active = 0 WHERE username = 'jucie'");
            assertThatThrownBy(session::requireUser).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> auth.login("jucie", TestSupport.PASSWORD)).isInstanceOf(IllegalArgumentException.class);
            assertThat(authorization.can(Permission.VIEW_DASHBOARD)).isFalse();
        }
    }

    @Test void supportsOptionalStudentLinkWithForeignKeyAndProtectsHashBoundary() {
        try (var context = TestSupport.start(directory)) {
            TestSupport.loginDeveloper(context);
            var student = context.getBean(StudentService.class).save(new Student(null, "Aluno vinculado", "", "", null, null, null, true));
            var users = context.getBean(UserRepository.class);
            long linked = users.insert("linked", "Aluno", TestSupport.HASH, Role.STUDENT, true, student.id());
            assertThat(users.findById(linked).orElseThrow().studentId()).isEqualTo(student.id());
            assertThat(users.find("jucie").orElseThrow().studentId()).isNull();
            assertThatThrownBy(() -> users.insert("missing", "Inválido", TestSupport.HASH, Role.STUDENT, true, 999999L))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> users.insert("plaintext", "Inválido", TestSupport.PASSWORD, Role.STUDENT, true, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
