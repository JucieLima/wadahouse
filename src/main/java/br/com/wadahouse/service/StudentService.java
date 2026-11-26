package br.com.wadahouse.service;

import br.com.wadahouse.model.Belt;
import br.com.wadahouse.model.Student;
import br.com.wadahouse.model.Permission;
import br.com.wadahouse.repository.StudentRepository;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentService {
    private final StudentRepository students;
    private final AuthorizationService authorization;

    public StudentService(StudentRepository students, AuthorizationService authorization) {
        this.students = students;
        this.authorization = authorization;
    }

    public List<Student> search(String term, Boolean active) {
        authorization.require(Permission.READ_STUDENTS);
        var user = authorization.currentUser();
        if (user.role() == br.com.wadahouse.model.Role.STUDENT) {
            if (user.studentId() == null) return List.of();
            return students.find(user.studentId()).filter(student ->
                    (active == null || student.active() == active)
                    && searchText(student).contains(normalize(clean(term)))).stream().toList();
        }
        return students.search(normalize(clean(term)), active);
    }

    @Transactional
    public Student save(Student input) {
        authorization.require(Permission.WRITE_STUDENTS);
        Student student = validate(input);
        if (student.id() == null) {
            long id = students.insert(student, searchText(student));
            return students.find(id).orElseThrow();
        }
        if (students.update(student, searchText(student)) == 0) {
            throw new IllegalArgumentException("Aluno não encontrado. Atualize a listagem.");
        }
        return students.find(student.id()).orElseThrow();
    }

    @Transactional
    public void deactivate(long id) {
        authorization.require(Permission.WRITE_STUDENTS);
        if (students.deactivate(id) == 0) {
            throw new IllegalArgumentException("Aluno não encontrado. Atualize a listagem.");
        }
    }

    /** Identificadores técnicos estáveis mantêm a geração idempotente, mesmo após edição. */
    @Transactional
    public int generateDemoData() {
        authorization.require(Permission.GENERATE_DEMO);
        List<Student> demo = List.of(
                demo("Marina Costa", "marina.costa@example.com", "(85) 99999-0201", "1995-03-12", Belt.BLUE, true),
                demo("Rafael Almeida", "rafael.almeida@example.com", "(85) 99999-0202", "1988-07-25", Belt.PURPLE, true),
                demo("Beatriz Souza", "beatriz.souza@example.com", "(85) 99999-0203", "2001-11-04", Belt.WHITE, true),
                demo("André Martins", "andre.martins@example.com", "(85) 99999-0204", "1990-01-20", Belt.BROWN, false),
                demo("Luísa Oliveira", "luisa.oliveira@example.com", "(85) 99999-0205", "2012-09-18", Belt.YELLOW, true));
        int inserted = 0;
        for (int index = 0; index < demo.size(); index++) {
            Student student = validate(demo.get(index));
            inserted += students.insertDemo("students-demo-v1-" + index, student, searchText(student));
        }
        return inserted;
    }

    private Student validate(Student input) {
        if (input == null) throw new IllegalArgumentException("Informe os dados do aluno.");
        String name = clean(input.fullName());
        String email = clean(input.email());
        String phone = clean(input.phone());
        if (name.isBlank()) throw new IllegalArgumentException("Nome completo é obrigatório.");
        if (name.length() > 150) throw new IllegalArgumentException("Nome completo deve ter até 150 caracteres.");
        if (email.length() > 254 || (!email.isEmpty() && !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))) {
            throw new IllegalArgumentException("Informe um e-mail válido ou deixe o campo vazio.");
        }
        if (!phone.isEmpty() && (phone.length() > 30 || !phone.matches("[+()0-9 .-]+")
                || phone.replaceAll("\\D", "").length() < 7 || phone.replaceAll("\\D", "").length() > 15)) {
            throw new IllegalArgumentException("Informe um telefone válido, com 7 a 15 dígitos, ou deixe o campo vazio.");
        }
        LocalDate today = LocalDate.now();
        if (input.birthDate() != null && input.birthDate().isAfter(today)) {
            throw new IllegalArgumentException("Data de nascimento não pode estar no futuro.");
        }
        if (input.enrollmentDate() != null && input.enrollmentDate().isAfter(today)) {
            throw new IllegalArgumentException("Data de matrícula não pode estar no futuro.");
        }
        if (input.birthDate() != null && input.enrollmentDate() != null
                && input.enrollmentDate().isBefore(input.birthDate())) {
            throw new IllegalArgumentException("Data de matrícula não pode ser anterior ao nascimento.");
        }
        return new Student(input.id(), name, phone, email, input.birthDate(), input.belt(),
                input.enrollmentDate(), input.active());
    }

    private static Student demo(String name, String email, String phone, String birth, Belt belt, boolean active) {
        return new Student(null, name, phone, email, LocalDate.parse(birth), belt, LocalDate.of(2024, 1, 15), active);
    }

    private static String clean(String value) { return value == null ? "" : value.strip(); }
    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
    private static String searchText(Student student) {
        return normalize(student.fullName() + " " + student.phone() + " " + student.email());
    }
}
