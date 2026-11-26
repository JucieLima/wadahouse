package br.com.wadahouse;

import br.com.wadahouse.config.SpringConfiguration;
import br.com.wadahouse.model.Belt;
import br.com.wadahouse.model.Student;
import br.com.wadahouse.service.StudentService;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class StudentServiceTest {
    @TempDir Path directory;
    private ConfigurableApplicationContext context;
    private StudentService service;

    @BeforeEach void open() {
        context = TestSupport.start(directory);
        TestSupport.loginDeveloper(context);
        service = context.getBean(StudentService.class);
    }

    @AfterEach void close() { context.close(); }

    @Test void createsListsEditsSearchesAndInactivatesWithoutDeleting() {
        Student saved = service.save(student(null, "  André Lima  ", "andre@example.com", true));
        assertThat(saved.id()).isPositive();
        assertThat(saved.fullName()).isEqualTo("André Lima");
        assertThat(service.search("ANDRE", null)).containsExactly(saved);
        assertThat(service.search("example.com", true)).containsExactly(saved);
        assertThat(service.search("99999", null)).containsExactly(saved);
        assertThat(service.search("inexistente", null)).isEmpty();
        assertThat(service.search("' OR 1=1 --", null)).isEmpty();
        assertThat(service.search("%", null)).isEmpty();
        Student edited = service.save(student(saved.id(), "André Souza", "souza@example.com", true));
        assertThat(edited.id()).isEqualTo(saved.id());
        assertThat(service.search("souza", null)).containsExactly(edited);
        assertThat(service.search("lima", null)).isEmpty();
        service.deactivate(saved.id());
        assertThat(service.search("", true)).isEmpty();
        assertThat(service.search("", false)).singleElement().satisfies(student -> {
            assertThat(student.id()).isEqualTo(saved.id());
            assertThat(student.active()).isFalse();
        });
        service.deactivate(saved.id());
        service.save(student(saved.id(), "André Souza", "souza@example.com", true));
        assertThat(service.search("", true)).hasSize(1);
    }

    @Test void validatesNameContactAndDatesWithoutWritingInvalidRecords() {
        assertThatThrownBy(() -> service.save(student(null, "  ", "", true))).hasMessageContaining("obrigatório");
        assertThatThrownBy(() -> service.save(student(null, "a".repeat(151), "", true))).hasMessageContaining("150");
        assertThatThrownBy(() -> service.save(student(null, "Ana", "inválido", true))).hasMessageContaining("e-mail");
        assertThatThrownBy(() -> service.save(new Student(null, "Ana", "abc", "", null, null, null, true)))
                .hasMessageContaining("telefone");
        assertThatThrownBy(() -> service.save(new Student(null, "Ana", "", "", LocalDate.now().plusDays(1), null, null, true)))
                .hasMessageContaining("nascimento");
        assertThatThrownBy(() -> service.save(new Student(null, "Ana", "", "", null, null, LocalDate.now().plusDays(1), true)))
                .hasMessageContaining("matrícula");
        assertThatThrownBy(() -> service.save(new Student(null, "Ana", "", "", LocalDate.of(2000, 1, 1), null,
                LocalDate.of(1999, 1, 1), true))).hasMessageContaining("anterior");
        assertThat(service.search("", null)).isEmpty();
        Student minimal = service.save(new Student(null, "Nome único", null, null, null, null, null, false));
        assertThat(minimal.phone()).isEmpty();
        assertThat(minimal.belt()).isNull();
        assertThat(service.search("", false)).containsExactly(minimal);
    }

    @Test void doesNotCreateRecordsWhenEditingOrInactivatingMissingId() {
        assertThatThrownBy(() -> service.save(student(999L, "Não existe", "", true)))
                .hasMessageContaining("não encontrado");
        assertThatThrownBy(() -> service.deactivate(999L)).hasMessageContaining("não encontrado");
        assertThat(service.search("", null)).isEmpty();
    }

    @Test void demoIsIdempotentAndPreservesEditedAndInactiveRecords() {
        service.save(student(null, "Aluno manual", "manual@example.com", true));
        assertThat(service.generateDemoData()).isEqualTo(5);
        Student original = service.search("marina", null).getFirst();
        service.save(student(original.id(), "Marina editada", "editada@example.com", false));
        assertThat(service.generateDemoData()).isZero();
        assertThat(service.search("", null)).hasSize(6);
        assertThat(service.search("editada", false)).singleElement()
                .extracting(Student::fullName).isEqualTo("Marina editada");
        assertThat(service.search("manual", null)).hasSize(1);
    }

    @Test void persistsStudentsAcrossApplicationRestartAndKeepsExistingUser() {
        Student saved = service.save(student(null, "Persistente", "persistente@example.com", true));
        context.close();
        open();
        assertThat(service.search("persistente", null)).containsExactly(saved);
        assertThat(context.getBean(JdbcTemplate.class).queryForObject(
                "SELECT count(*) FROM app_user WHERE username = 'jucie'", Integer.class)).isEqualTo(1);
    }

    private Student student(Long id, String name, String email, boolean active) {
        return new Student(id, name, "(85) 99999-0301", email, LocalDate.of(1995, 3, 12),
                Belt.BLUE, LocalDate.of(2024, 1, 15), active);
    }
}
