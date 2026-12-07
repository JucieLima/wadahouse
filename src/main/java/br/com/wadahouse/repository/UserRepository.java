package br.com.wadahouse.repository;

import br.com.wadahouse.model.*;
import jakarta.annotation.PostConstruct;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class UserRepository {
    private static final String USER_SELECT="SELECT u.*, CASE WHEN u.role='STUDENT' THEN COALESCE(s.full_name,u.name) ELSE u.name END AS effective_name FROM app_user u LEFT JOIN student s ON s.id=u.student_id";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    // A dependência garante que a tabela referenciada já exista na migração.
    public UserRepository(JdbcTemplate jdbc, StudentRepository students, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        transactions = new TransactionTemplate(manager);
    }

    @PostConstruct
    void initialize() {
        transactions.executeWithoutResult(status -> {
            jdbc.execute("""
                    CREATE TABLE IF NOT EXISTS app_user (
                        id INTEGER PRIMARY KEY, username TEXT NOT NULL UNIQUE,
                        name TEXT NOT NULL, password_hash TEXT NOT NULL,
                        must_change_password INTEGER NOT NULL DEFAULT 1,
                        email TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL,
                        birth_date TEXT NOT NULL, belt TEXT NOT NULL, degrees INTEGER NOT NULL,
                        weight_kg REAL NOT NULL, emergency_contact TEXT NOT NULL,
                        failed_attempts INTEGER NOT NULL DEFAULT 0, locked_until INTEGER NOT NULL DEFAULT 0,
                        role TEXT NOT NULL DEFAULT 'STUDENT' CHECK(role IN ('DEVELOPER','ADMIN','TEACHER','STUDENT')),
                        active INTEGER NOT NULL DEFAULT 1 CHECK(active IN (0,1)),
                        student_id INTEGER REFERENCES student(id) ON DELETE SET NULL
                    )
                    """);
            var columns = jdbc.query("PRAGMA table_info(app_user)", (rs, row) -> rs.getString("name"));
            if (!columns.contains("role")) jdbc.execute("ALTER TABLE app_user ADD COLUMN role TEXT NOT NULL DEFAULT 'STUDENT' CHECK(role IN ('DEVELOPER','ADMIN','TEACHER','STUDENT'))");
            if (!columns.contains("active")) jdbc.execute("ALTER TABLE app_user ADD COLUMN active INTEGER NOT NULL DEFAULT 1 CHECK(active IN (0,1))");
            if (!columns.contains("student_id")) jdbc.execute("ALTER TABLE app_user ADD COLUMN student_id INTEGER REFERENCES student(id) ON DELETE SET NULL");
            jdbc.execute("CREATE TABLE IF NOT EXISTS app_setting (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
        });
    }

    public Optional<User> find(String username) {
        return jdbc.query(USER_SELECT+" WHERE u.username = ?", this::map, username).stream().findFirst();
    }

    public Optional<User> findById(long id) {
        return jdbc.query(USER_SELECT+" WHERE u.id = ?", this::map, id).stream().findFirst();
    }

    private User map(ResultSet rs, int row) throws SQLException {
        var profile = new UserProfile(rs.getLong("id"), rs.getString("username"), rs.getString("effective_name"),
                rs.getString("email"), rs.getString("phone"), rs.getString("address"),
                rs.getString("birth_date"), rs.getString("belt"), rs.getInt("degrees"),
                rs.getDouble("weight_kg"), rs.getString("emergency_contact"), rs.getBoolean("must_change_password"));
        long student = rs.getLong("student_id");
        Long studentId = rs.wasNull() ? null : student;
        return new User(profile.id(), profile.username(), Role.valueOf(rs.getString("role")),
                rs.getBoolean("active"), studentId, profile);
    }

    /** Só recebe hash, nunca senha em texto. Autorização de casos de uso fica no serviço. */
    public long insert(String username, String name, String hash, Role role, boolean active, Long studentId) {
        if (hash == null || !hash.matches("\\$2[aby]\\$(12|13|14|15|16)\\$[./A-Za-z0-9]{53}")) {
            throw new IllegalArgumentException("Somente hashes BCrypt podem ser persistidos como senha.");
        }
        return jdbc.queryForObject("""
                INSERT INTO app_user (username, name, password_hash, role, active, student_id,
                    email, phone, address, birth_date, belt, degrees, weight_kg, emergency_contact)
                VALUES (?, ?, ?, ?, ?, ?, '', '', '', '', '', 0, 0, '') RETURNING id
                """, Long.class, username, name, hash, role.name(), active, studentId);
    }

    public java.util.List<User> list() {
        return jdbc.query(USER_SELECT+" ORDER BY effective_name COLLATE NOCASE, u.id", this::map);
    }

    /** Called in the student save transaction; profile revision triggers stay effective. */
    public void synchronizeStudentName(long studentId,String name){
        jdbc.update("UPDATE app_user SET name=? WHERE student_id=? AND role='STUDENT' AND name<>?",name,studentId,name);
    }

    public void update(long id, String username, String name, Role role, boolean active, Long studentId) {
        jdbc.update("UPDATE app_user SET username = ?, name = ?, role = ?, active = ?, student_id = ? WHERE id = ?",
                username, name, role.name(), active, studentId, id);
    }

    public boolean claimDeveloperProvisioning() {
        return jdbc.update("INSERT INTO app_setting (key, value) VALUES ('developer_provisioned', 'true') ON CONFLICT(key) DO NOTHING") == 1;
    }

    public boolean isDeveloperProvisioned() {
        return jdbc.queryForObject("SELECT count(*) FROM app_setting WHERE key = 'developer_provisioned'", Integer.class) > 0;
    }

    public boolean hasUsers() {
        return jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM app_user)", Boolean.class);
    }

    public String passwordHash(long id) {
        return jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id = ?", String.class, id);
    }

    public boolean isLocked(long id, long now) {
        return jdbc.queryForObject("SELECT locked_until FROM app_user WHERE id = ?", Long.class, id) > now;
    }

    public void recordFailure(long id, long now) {
        jdbc.update("""
                UPDATE app_user SET failed_attempts = CASE WHEN failed_attempts >= 4 THEN 0 ELSE failed_attempts + 1 END,
                    locked_until = CASE WHEN failed_attempts >= 4 THEN ? ELSE locked_until END WHERE id = ?
                """, now + 60_000, id);
    }

    public void clearFailures(long id) {
        jdbc.update("UPDATE app_user SET failed_attempts = 0, locked_until = 0 WHERE id = ?", id);
    }

    public void changePassword(long id, String hash) {
        if (hash == null || !hash.matches("\\$2[aby]\\$(12|13|14|15|16)\\$[./A-Za-z0-9]{53}")) {
            throw new IllegalArgumentException("Somente hashes BCrypt seguros podem ser persistidos como senha.");
        }
        jdbc.update("UPDATE app_user SET password_hash = ?, must_change_password = 0 WHERE id = ?", hash, id);
    }
}
