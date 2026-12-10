package br.com.wadahouse.repository;

import br.com.wadahouse.model.*;
import jakarta.annotation.PostConstruct;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class TrainingSessionRepository {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    public TrainingSessionRepository(JdbcTemplate jdbc,AcademicProgramRepository dependency,PlatformTransactionManager manager) {
        this.jdbc=jdbc;transactions=new TransactionTemplate(manager);
    }
    @PostConstruct void initialize() {transactions.executeWithoutResult(tx -> {
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS training_session(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                class_id INTEGER NOT NULL REFERENCES training_class(id) ON DELETE RESTRICT,
                schedule_id INTEGER REFERENCES class_schedule(id) ON DELETE RESTRICT,
                lineage_id INTEGER REFERENCES class_schedule(id) ON DELETE RESTRICT, origin_date TEXT,
                session_date TEXT NOT NULL,start_time TEXT NOT NULL,end_time TEXT NOT NULL,
                status TEXT NOT NULL CHECK(status IN('SCHEDULED','IN_PROGRESS','COMPLETED','CANCELLED')),
                session_type TEXT NOT NULL CHECK(session_type IN('REGULAR','EXTRAORDINARY','REPLACEMENT')),
                teacher_id INTEGER NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
                replaces_id INTEGER REFERENCES training_session(id) ON DELETE RESTRICT,
                notes TEXT NOT NULL,revision INTEGER NOT NULL DEFAULT 0,
                created_at TEXT NOT NULL,updated_at TEXT NOT NULL,created_by INTEGER NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
                CHECK(start_time<end_time),
                CHECK(length(start_time)=5 AND start_time GLOB '[0-2][0-9]:[0-5][0-9]' AND start_time<'24:00'),
                CHECK(length(end_time)=5 AND end_time GLOB '[0-2][0-9]:[0-5][0-9]' AND end_time<'24:00'),
                CHECK((session_type='REGULAR' AND schedule_id IS NOT NULL AND lineage_id IS NOT NULL AND origin_date IS NOT NULL)
                   OR (session_type<>'REGULAR' AND schedule_id IS NULL AND lineage_id IS NULL AND origin_date IS NULL)),
                CHECK(session_type='REPLACEMENT' OR replaces_id IS NULL), UNIQUE(lineage_id,origin_date))
            """);
        if(jdbc.queryForList("PRAGMA table_info(training_session)").stream().noneMatch(c -> "changes".equals(c.get("name"))))
            jdbc.execute("ALTER TABLE training_session ADD COLUMN changes TEXT NOT NULL DEFAULT ''");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_session_calendar ON training_session(session_date,class_id,teacher_id,status)");
        jdbc.execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_session_slot ON training_session(class_id,session_date,start_time,end_time) WHERE status<>'CANCELLED'");
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS class_attendance(
                id INTEGER PRIMARY KEY AUTOINCREMENT,session_id INTEGER NOT NULL REFERENCES training_session(id) ON DELETE RESTRICT,
                student_id INTEGER NOT NULL REFERENCES student(id) ON DELETE RESTRICT,
                status TEXT NOT NULL CHECK(status IN('PRESENT','ABSENT')), source TEXT NOT NULL CHECK(source IN('MANUAL','BIOMETRIC')),
                recorded_at TEXT NOT NULL,recorded_by INTEGER NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
                justification TEXT NOT NULL CHECK(length(trim(justification))>0),exceptional INTEGER NOT NULL CHECK(exceptional IN(0,1)),
                revision INTEGER NOT NULL DEFAULT 0,updated_at TEXT NOT NULL,UNIQUE(session_id,student_id))
            """);
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_attendance_student ON class_attendance(student_id,session_id,status,source)");
        for(String table:List.of("training_session_event","attendance_event"))jdbc.execute("CREATE TABLE IF NOT EXISTS "+table+"(id INTEGER PRIMARY KEY AUTOINCREMENT,session_id INTEGER NOT NULL REFERENCES training_session(id) ON DELETE RESTRICT,student_id INTEGER REFERENCES student(id) ON DELETE RESTRICT,actor_id INTEGER NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,action TEXT NOT NULL,previous_value TEXT NOT NULL,new_value TEXT NOT NULL,justification TEXT NOT NULL,occurred_at TEXT NOT NULL)");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_attendance_events ON attendance_event(session_id,student_id,id)");
    });}
    public List<TrainingSession> sessions(LocalDate from,LocalDate to) { return jdbc.query("SELECT * FROM training_session WHERE session_date BETWEEN ? AND ? ORDER BY session_date,start_time,id",this::mapSession,from.toString(),to.toString()); }
    public List<TrainingSession> taughtBy(long teacher){return jdbc.query("SELECT * FROM training_session WHERE teacher_id=? ORDER BY session_date,start_time,id",this::mapSession,teacher);}
    public List<TrainingSession> runningSessions() {return jdbc.query("SELECT * FROM training_session WHERE status='IN_PROGRESS' ORDER BY session_date,start_time,id",this::mapSession);}
    public List<TrainingSession> openSessions() {return jdbc.query("SELECT * FROM training_session WHERE status IN('SCHEDULED','IN_PROGRESS') ORDER BY session_date,start_time,id",this::mapSession);}
    public Optional<TrainingSession> find(long id) {return jdbc.query("SELECT * FROM training_session WHERE id=?",this::mapSession,id).stream().findFirst();}
    public boolean generated(long lineage,LocalDate date) {return jdbc.queryForObject("SELECT count(*) FROM training_session WHERE lineage_id=? AND origin_date=?",Integer.class,lineage,date.toString())>0;}
    public long replacements(long id) {return jdbc.queryForObject("SELECT count(*) FROM training_session WHERE replaces_id=? AND status<>'CANCELLED'",Long.class,id);}
    public long insert(long classId,Long scheduleId,Long lineage,LocalDate origin,LocalDate date,LocalTime start,LocalTime end,
                       TrainingSession.Type type,long teacher,Long replaces,String notes,long actor) {
        String now=Instant.now().toString();
        return jdbc.queryForObject("""
            INSERT INTO training_session(class_id,schedule_id,lineage_id,origin_date,session_date,start_time,end_time,status,session_type,teacher_id,replaces_id,notes,created_at,updated_at,created_by)
            VALUES(?,?,?,?,?,?,?,'SCHEDULED',?,?,?,?,?,?,?) RETURNING id
            """,Long.class,classId,scheduleId,lineage,origin==null?null:origin.toString(),date.toString(),start.toString(),end.toString(),type.name(),teacher,replaces,notes,now,now,actor);
    }
    public String changes(long id) {return jdbc.queryForObject("SELECT changes FROM training_session WHERE id=?",String.class,id);}
    public void details(long id,long teacher,String notes,String changes) {
        jdbc.update("UPDATE training_session SET teacher_id=?,notes=?,changes=?,revision=revision+1,updated_at=? WHERE id=?",teacher,notes,changes,Instant.now().toString(),id);
    }
    public void annotateAttendance(long id,String reason) {
        jdbc.update("UPDATE class_attendance SET justification=?,revision=revision+1,updated_at=? WHERE id=?",reason,Instant.now().toString(),id);
    }
    public void move(long id,LocalDate date,LocalTime start,LocalTime end,long teacher,String notes) {
        jdbc.update("UPDATE training_session SET session_date=?,start_time=?,end_time=?,teacher_id=?,notes=?,revision=revision+1,updated_at=? WHERE id=?",date.toString(),start.toString(),end.toString(),teacher,notes,Instant.now().toString(),id);
    }
    public void status(long id,TrainingSession.Status status) {jdbc.update("UPDATE training_session SET status=?,revision=revision+1,updated_at=? WHERE id=?",status.name(),Instant.now().toString(),id);}
    public void touch(long id) {jdbc.update("UPDATE training_session SET revision=revision+1,updated_at=? WHERE id=?",Instant.now().toString(),id);}
    private record EnrollmentPeriod(long student,Instant from,Instant through) { }
    public List<Long> enrolledAt(long classId,Instant instant) {
        // Instant preserves submillisecond boundaries; SQLite julianday rounds these values.
        return jdbc.query("SELECT student_id,enrolled_at,ended_at FROM class_enrollment WHERE class_id=?",(r,n)->
                new EnrollmentPeriod(r.getLong("student_id"),Instant.parse(r.getString("enrolled_at")),r.getString("ended_at")==null?null:Instant.parse(r.getString("ended_at"))),classId)
                .stream().filter(e->!e.from().isAfter(instant) && (e.through()==null || e.through().isAfter(instant)))
                .map(EnrollmentPeriod::student).distinct().toList();
    }
    public Set<Long> studentsOfTeacher(long teacherId) {
        return new HashSet<>(jdbc.query("SELECT e.student_id FROM class_enrollment e JOIN class_teacher t ON t.class_id=e.class_id WHERE t.user_id=? AND t.ended_at IS NULL UNION SELECT a.student_id FROM class_attendance a JOIN training_session s ON s.id=a.session_id JOIN class_teacher t ON t.class_id=s.class_id WHERE t.user_id=? AND t.ended_at IS NULL",(r,n) -> r.getLong(1),teacherId,teacherId));
    }
    public List<ClassAttendance> attendance(long sessionId) {return jdbc.query("SELECT * FROM class_attendance WHERE session_id=? ORDER BY student_id,id",this::mapAttendance,sessionId);}
    public Optional<ClassAttendance> attendanceById(long id) {return jdbc.query("SELECT * FROM class_attendance WHERE id=?",this::mapAttendance,id).stream().findFirst();}
    public Optional<ClassAttendance> attendance(long sessionId,long student) {return jdbc.query("SELECT * FROM class_attendance WHERE session_id=? AND student_id=?",this::mapAttendance,sessionId,student).stream().findFirst();}
    public long insertAttendance(long sessionId,long student,ClassAttendance.Status status,ClassAttendance.Source source,String reason,boolean exceptional,long actor) {
        String now=Instant.now().toString();
        return jdbc.queryForObject("INSERT INTO class_attendance(session_id,student_id,status,source,recorded_at,recorded_by,justification,exceptional,updated_at) VALUES(?,?,?,?,?,?,?,?,?) RETURNING id",Long.class,sessionId,student,status.name(),source.name(),now,actor,reason,exceptional,now);
    }
    public void correctAttendance(long id,ClassAttendance.Status status,String reason,long actor) {
        jdbc.update("UPDATE class_attendance SET status=?,source='MANUAL',recorded_by=?,justification=?,revision=revision+1,updated_at=? WHERE id=?",status.name(),actor,reason,Instant.now().toString(),id);
    }
    public void event(long sessionId,Long student,long actor,String action,String previous,String next,String reason) {
        String table=student==null?"training_session_event":"attendance_event";
        jdbc.update("INSERT INTO "+table+"(session_id,student_id,actor_id,action,previous_value,new_value,justification,occurred_at) VALUES(?,?,?,?,?,?,?,?)",sessionId,student,actor,action,previous,next,reason,Instant.now().toString());
    }
    public List<AcademicEvent> events(long sessionId) {
        return jdbc.query("SELECT * FROM training_session_event WHERE session_id=? UNION ALL SELECT * FROM attendance_event WHERE session_id=? ORDER BY occurred_at,id",(r,n) -> new AcademicEvent(r.getLong("id"),r.getLong("session_id"),nullableLong(r,"student_id"),r.getLong("actor_id"),r.getString("action"),r.getString("previous_value"),r.getString("new_value"),r.getString("justification"),Instant.parse(r.getString("occurred_at"))),sessionId,sessionId);
    }
    private TrainingSession mapSession(ResultSet r,int row) throws SQLException {
        return new TrainingSession(r.getLong("id"),r.getLong("class_id"),nullableLong(r,"schedule_id"),nullableLong(r,"lineage_id"),r.getString("origin_date")==null?null:LocalDate.parse(r.getString("origin_date")),LocalDate.parse(r.getString("session_date")),LocalTime.parse(r.getString("start_time")),LocalTime.parse(r.getString("end_time")),TrainingSession.Status.valueOf(r.getString("status")),TrainingSession.Type.valueOf(r.getString("session_type")),r.getLong("teacher_id"),nullableLong(r,"replaces_id"),r.getString("notes"),r.getLong("revision"),Instant.parse(r.getString("created_at")),Instant.parse(r.getString("updated_at")),r.getLong("created_by"));
    }
    private ClassAttendance mapAttendance(ResultSet r,int row) throws SQLException {
        return new ClassAttendance(r.getLong("id"),r.getLong("session_id"),r.getLong("student_id"),ClassAttendance.Status.valueOf(r.getString("status")),ClassAttendance.Source.valueOf(r.getString("source")),Instant.parse(r.getString("recorded_at")),r.getLong("recorded_by"),r.getString("justification"),r.getBoolean("exceptional"),r.getLong("revision"),Instant.parse(r.getString("updated_at")));
    }
    private static Long nullableLong(ResultSet r,String name) throws SQLException {long value=r.getLong(name);return r.wasNull()?null:value;}
}
