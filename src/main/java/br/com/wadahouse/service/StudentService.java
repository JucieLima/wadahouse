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
    @org.springframework.beans.factory.annotation.Autowired private br.com.wadahouse.repository.UserRepository users;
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
        users.synchronizeStudentName(student.id(),student.fullName());
        return students.find(student.id()).orElseThrow();
    }

    @Transactional
    public void deactivate(long id) {
        authorization.require(Permission.WRITE_STUDENTS);
        if (students.deactivate(id) == 0) {
            throw new IllegalArgumentException("Aluno não encontrado. Atualize a listagem.");
        }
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


    private static String clean(String value) { return value == null ? "" : value.strip(); }
    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
    private static String searchText(Student student) {
        return normalize(student.fullName() + " " + student.phone() + " " + student.email());
    }
}
