package br.com.wadahouse.repository;

import br.com.wadahouse.model.Belt;
import br.com.wadahouse.model.Student;
import jakarta.annotation.PostConstruct;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StudentRepository {
    private final JdbcTemplate jdbc;

    public StudentRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @PostConstruct
    void initialize() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS student (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    full_name TEXT NOT NULL CHECK(length(trim(full_name)) > 0),
                    phone TEXT NOT NULL DEFAULT '', email TEXT NOT NULL DEFAULT '',
                    birth_date TEXT, belt TEXT, enrollment_date TEXT,
                    active INTEGER NOT NULL CHECK(active IN (0, 1)),
                    search_text TEXT NOT NULL,
                    demo_key TEXT UNIQUE
                )
                """);
    }

    public List<Student> search(String term, Boolean active) {
        return jdbc.query("""
                SELECT * FROM student WHERE instr(search_text, ?) > 0
                    AND (? IS NULL OR active = ?) ORDER BY full_name COLLATE NOCASE, id
                """, this::map, term, active, active);
    }

    public Optional<Student> find(long id) {
        return jdbc.query("SELECT * FROM student WHERE id = ?", this::map, id).stream().findFirst();
    }

    public long insert(Student student, String searchText) {
        return jdbc.queryForObject("""
                INSERT INTO student (full_name, phone, email, birth_date, belt, enrollment_date, active, search_text)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, student.fullName(), student.phone(), student.email(), date(student.birthDate()),
                belt(student.belt()), date(student.enrollmentDate()), student.active(), searchText);
    }

    public int update(Student student, String searchText) {
        return jdbc.update("""
                UPDATE student SET full_name = ?, phone = ?, email = ?, birth_date = ?, belt = ?,
                    enrollment_date = ?, active = ?, search_text = ? WHERE id = ?
                """, student.fullName(), student.phone(), student.email(), date(student.birthDate()),
                belt(student.belt()), date(student.enrollmentDate()), student.active(), searchText, student.id());
    }

    public int deactivate(long id) {
        return jdbc.update("UPDATE student SET active = 0 WHERE id = ?", id);
    }

    public int insertDemo(String key, Student student, String searchText) {
        return jdbc.update("""
                INSERT INTO student (demo_key, full_name, phone, email, birth_date, belt, enrollment_date, active, search_text)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(demo_key) DO NOTHING
                """, key, student.fullName(), student.phone(), student.email(), date(student.birthDate()),
                belt(student.belt()), date(student.enrollmentDate()), student.active(), searchText);
    }

    private Student map(ResultSet rs, int row) throws SQLException {
        String belt = rs.getString("belt");
        return new Student(rs.getLong("id"), rs.getString("full_name"), rs.getString("phone"),
                rs.getString("email"), parseDate(rs.getString("birth_date")),
                belt == null ? null : Belt.valueOf(belt), parseDate(rs.getString("enrollment_date")),
                rs.getBoolean("active"));
    }

    private static LocalDate parseDate(String value) { return value == null ? null : LocalDate.parse(value); }
    private static String date(LocalDate value) { return value == null ? null : value.toString(); }
    private static String belt(Belt value) { return value == null ? null : value.name(); }
}
