package br.com.wadahouse.repository;

import br.com.wadahouse.model.StudentBiometric;
import jakarta.annotation.PostConstruct;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StudentBiometricRepository {
    private final JdbcTemplate jdbc;

    public StudentBiometricRepository(JdbcTemplate jdbc, StudentRepository students, UserRepository users) {
        this.jdbc = jdbc;
    }

    @PostConstruct void initialize() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS student_biometrics (
                    id TEXT PRIMARY KEY,
                    student_id INTEGER NOT NULL REFERENCES student(id) ON DELETE RESTRICT,
                    device_serial TEXT NOT NULL CHECK(length(trim(device_serial)) > 0),
                    template_id INTEGER NOT NULL CHECK(template_id > 0),
                    finger_label TEXT NOT NULL DEFAULT '' CHECK(length(finger_label) <= 60),
                    created_at TEXT NOT NULL,
                    UNIQUE(device_serial, template_id))
                """);
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_student_biometrics_student ON student_biometrics(student_id)");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS biometric_deletion (
                    id TEXT PRIMARY KEY, device_serial TEXT NOT NULL, template_id INTEGER NOT NULL CHECK(template_id > 0),
                    association_id TEXT, actor_id INTEGER REFERENCES app_user(id) ON DELETE SET NULL,
                    state TEXT NOT NULL CHECK(state IN ('REQUESTED','DEVICE_DELETED','COMPLETED','REVIEW_REQUIRED')),
                    detail_code TEXT NOT NULL DEFAULT '', created_at TEXT NOT NULL, updated_at TEXT NOT NULL)
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS biometric_operation (
                    id TEXT PRIMARY KEY,
                    student_id INTEGER REFERENCES student(id) ON DELETE SET NULL,
                    actor_id INTEGER REFERENCES app_user(id) ON DELETE SET NULL,
                    device_serial TEXT NOT NULL,
                    template_id INTEGER NOT NULL CHECK(template_id > 0),
                    action TEXT NOT NULL CHECK(action IN ('ENROLL','LINK','UNLINK')),
                    state TEXT NOT NULL CHECK(state IN ('RESERVED','CAPTURE_REQUESTED','LINKED',
                        'REVIEW_REQUIRED','ABORTED','COMPLETED','RESOLVED')),
                    detail_code TEXT NOT NULL DEFAULT '',
                    created_at TEXT NOT NULL, updated_at TEXT NOT NULL)
                """);
        // An enrollment ID is never reused automatically, including after a crash or a failed capture.
        jdbc.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS idx_biometric_enrollment_reservation
                ON biometric_operation(device_serial, template_id) WHERE action = 'ENROLL'
                """);
    }

    public List<StudentBiometric> forStudent(long studentId) {
        return jdbc.query("SELECT * FROM student_biometrics WHERE student_id = ? ORDER BY created_at, id", this::map, studentId);
    }

    public Optional<StudentBiometric> find(String id) {
        return jdbc.query("SELECT * FROM student_biometrics WHERE id = ?", this::map, id).stream().findFirst();
    }

    public List<StudentBiometric> forDevice(String serial) {
        return jdbc.query("SELECT * FROM student_biometrics WHERE device_serial = ?", this::map, serial);
    }
    public List<StudentBiometric> all(){return jdbc.query("SELECT * FROM student_biometrics ORDER BY device_serial,template_id",this::map);}
    public String origin(String serial,long id){
        return jdbc.query("SELECT action,detail_code FROM biometric_operation WHERE device_serial=? AND template_id=? AND action IN ('ENROLL','LINK') ORDER BY CASE action WHEN 'ENROLL' THEN 0 ELSE 1 END,created_at LIMIT 1",(r,n)->r.getString(1).equals("ENROLL")?(r.getString(2).contains("MANAGED")?"Cadastro gerenciado — histórico local":"Cadastro legado — histórico local"):"Vínculo de ID existente; data original da captura não disponível",serial,id).stream().findFirst().orElse("Origem da captura não disponível no histórico local");
    }

    public void requestDeletion(String id, String serial, long templateId, String associationId, long actorId) {
        String now = Instant.now().toString();
        jdbc.update("""
                INSERT INTO biometric_deletion(id, device_serial, template_id, association_id, actor_id, state, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'REQUESTED', ?, ?)
                """, id, serial, templateId, associationId, actorId, now, now);
    }

    public void deletionState(String id, String state, String code) {
        jdbc.update("UPDATE biometric_deletion SET state = ?, detail_code = ?, updated_at = ? WHERE id = ?",
                state, code, Instant.now().toString(), id);
    }

    /** Closes earlier attempts for the same template after a later attempt confirmed the device state.
     * The latest operation keeps its own outcome; older rows preserve the reconciliation reason. */
    public int completePendingDeletions(String serial, long templateId, String code) {
        return jdbc.update("""
                UPDATE biometric_deletion SET state = 'COMPLETED', detail_code = ?, updated_at = ?
                WHERE device_serial = ? AND template_id = ? AND state <> 'COMPLETED'
                """, code, Instant.now().toString(), serial, templateId);
    }

    public record DeletionPending(String operationId, long templateId, String state, String detailCode) { }

    public List<DeletionPending> pendingDeletions(String serial) {
        return jdbc.query("""
                SELECT * FROM biometric_deletion WHERE device_serial = ? AND state <> 'COMPLETED' ORDER BY created_at
                """, (rs, row) -> new DeletionPending(rs.getString("id"), rs.getLong("template_id"),
                rs.getString("state"), rs.getString("detail_code")), serial);
    }

    public Optional<StudentBiometric> find(String serial, long templateId) {
        return jdbc.query("SELECT * FROM student_biometrics WHERE device_serial = ? AND template_id = ?",
                this::map, serial, templateId).stream().findFirst();
    }

    public Set<Long> usedIds(String serial) {
        return new HashSet<>(jdbc.query("""
                SELECT template_id FROM student_biometrics WHERE device_serial = ?
                UNION SELECT template_id FROM biometric_operation WHERE device_serial = ? AND action = 'ENROLL'
                """, (rs, row) -> rs.getLong(1), serial, serial));
    }

    public Set<Long> associatedIds(String serial) {
        return new HashSet<>(jdbc.query("SELECT template_id FROM student_biometrics WHERE device_serial = ?",
                (rs, row) -> rs.getLong(1), serial));
    }

    public void insert(StudentBiometric association) {
        jdbc.update("""
                INSERT INTO student_biometrics(id, student_id, device_serial, template_id, finger_label, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, association.id(), association.studentId(), association.deviceSerial(), association.templateId(),
                association.fingerLabel(), association.createdAt().toString());
    }

    public void delete(String id) { jdbc.update("DELETE FROM student_biometrics WHERE id = ?", id); }

    public void operation(String id, long studentId, long actorId, String serial, long templateId, String action, String state) {
        String now = Instant.now().toString();
        jdbc.update("""
                INSERT INTO biometric_operation(id, student_id, actor_id, device_serial, template_id,
                    action, state, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, studentId, actorId, serial, templateId, action, state, now, now);
    }

    public void state(String operationId, String state, String code) {
        jdbc.update("UPDATE biometric_operation SET state = ?, detail_code = ?, updated_at = ? WHERE id = ?",
                state, code, Instant.now().toString(), operationId);
    }

    public void resolve(String serial, long templateId) {
        jdbc.update("""
                UPDATE biometric_operation SET state = 'RESOLVED', updated_at = ?
                WHERE device_serial = ? AND template_id = ? AND action = 'ENROLL'
                    AND state IN ('RESERVED','CAPTURE_REQUESTED','REVIEW_REQUIRED')
                """, Instant.now().toString(), serial, templateId);
    }

    public record Pending(String operationId, Long studentId, String serial, long templateId, String state, String detailCode) { }

    public List<Pending> pending() {
        return jdbc.query("""
                SELECT * FROM biometric_operation WHERE state IN ('RESERVED','CAPTURE_REQUESTED','REVIEW_REQUIRED')
                ORDER BY created_at
                """, (rs, row) -> new Pending(rs.getString("id"), rs.getObject("student_id", Long.class),
                rs.getString("device_serial"), rs.getLong("template_id"), rs.getString("state"), rs.getString("detail_code")));
    }

    private StudentBiometric map(ResultSet rs, int row) throws SQLException {
        return new StudentBiometric(rs.getString("id"), rs.getLong("student_id"), rs.getString("device_serial"),
                rs.getLong("template_id"), rs.getString("finger_label"), Instant.parse(rs.getString("created_at")));
    }
}
