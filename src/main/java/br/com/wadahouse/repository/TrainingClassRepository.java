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
public class TrainingClassRepository {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public TrainingClassRepository(JdbcTemplate jdbc, StudentRepository students, UserRepository users,
                                   PlatformTransactionManager manager) {
        this.jdbc = jdbc; transactions = new TransactionTemplate(manager);
    }

    @PostConstruct void initialize() {
        transactions.executeWithoutResult(tx -> {
            jdbc.execute("""
                    CREATE TABLE IF NOT EXISTS training_class (
                        id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL CHECK(length(trim(name)) BETWEEN 1 AND 150),
                        name_key TEXT NOT NULL UNIQUE, description TEXT NOT NULL DEFAULT '', modality TEXT NOT NULL DEFAULT '',
                        level TEXT NOT NULL DEFAULT '', capacity INTEGER CHECK(capacity IS NULL OR capacity > 0),
                        active INTEGER NOT NULL CHECK(active IN (0,1)), created_at TEXT NOT NULL, updated_at TEXT NOT NULL)
                    """);
            jdbc.execute("""
                    CREATE TABLE IF NOT EXISTS class_teacher (
                        id INTEGER PRIMARY KEY AUTOINCREMENT, class_id INTEGER NOT NULL REFERENCES training_class(id) ON DELETE RESTRICT,
                        user_id INTEGER NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
                        responsible INTEGER NOT NULL CHECK(responsible IN (0,1)), assigned_at TEXT NOT NULL, ended_at TEXT,
                        CHECK(ended_at IS NULL OR julianday(ended_at) >= julianday(assigned_at)))
                    """);
            jdbc.execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_class_teacher_active ON class_teacher(class_id,user_id) WHERE ended_at IS NULL");
            jdbc.execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_class_responsible ON class_teacher(class_id) WHERE ended_at IS NULL AND responsible = 1");
            jdbc.execute("CREATE INDEX IF NOT EXISTS idx_class_teacher_user ON class_teacher(user_id,class_id,ended_at)");
            jdbc.execute("""
                    CREATE TABLE IF NOT EXISTS class_schedule (
                        id INTEGER PRIMARY KEY AUTOINCREMENT, class_id INTEGER NOT NULL REFERENCES training_class(id) ON DELETE RESTRICT,
                        day_of_week INTEGER NOT NULL CHECK(day_of_week BETWEEN 1 AND 7),
                        start_time TEXT NOT NULL CHECK(length(start_time)=5 AND start_time GLOB '[0-2][0-9]:[0-5][0-9]' AND start_time < '24:00'),
                        end_time TEXT NOT NULL CHECK(length(end_time)=5 AND end_time GLOB '[0-2][0-9]:[0-5][0-9]' AND end_time < '24:00'),
                        active INTEGER NOT NULL CHECK(active IN (0,1)), created_at TEXT NOT NULL, ended_at TEXT,
                        supersedes_id INTEGER REFERENCES class_schedule(id) ON DELETE RESTRICT,
                        CHECK(start_time < end_time), CHECK((active=1 AND ended_at IS NULL) OR (active=0 AND ended_at IS NOT NULL)))
                    """);
            jdbc.execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_class_schedule_active ON class_schedule(class_id,day_of_week,start_time,end_time) WHERE active=1");
            if(!jdbc.query("PRAGMA table_info(class_schedule)",(r,n) -> r.getString("name")).contains("deleted_at"))
                jdbc.execute("ALTER TABLE class_schedule ADD COLUMN deleted_at TEXT");
            jdbc.execute("""
                    CREATE TABLE IF NOT EXISTS class_schedule_event (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        schedule_id INTEGER NOT NULL REFERENCES class_schedule(id) ON DELETE RESTRICT,
                        actor_id INTEGER REFERENCES app_user(id) ON DELETE SET NULL,
                        action TEXT NOT NULL, occurred_at TEXT NOT NULL)
                    """);
            jdbc.execute("CREATE INDEX IF NOT EXISTS idx_schedule_week ON class_schedule(active,day_of_week,start_time,class_id)");
            jdbc.execute("""
                    CREATE TABLE IF NOT EXISTS class_enrollment (
                        id INTEGER PRIMARY KEY AUTOINCREMENT, class_id INTEGER NOT NULL REFERENCES training_class(id) ON DELETE RESTRICT,
                        student_id INTEGER NOT NULL REFERENCES student(id) ON DELETE RESTRICT,
                        enrolled_at TEXT NOT NULL, ended_at TEXT, status TEXT NOT NULL CHECK(status IN ('ACTIVE','ENDED')),
                        notes TEXT NOT NULL DEFAULT '', CHECK(ended_at IS NULL OR julianday(ended_at) >= julianday(enrolled_at)),
                        CHECK((status='ACTIVE' AND ended_at IS NULL) OR (status='ENDED' AND ended_at IS NOT NULL)))
                    """);
            jdbc.execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_class_enrollment_active ON class_enrollment(class_id,student_id) WHERE status='ACTIVE'");
            jdbc.execute("CREATE INDEX IF NOT EXISTS idx_enrollment_student ON class_enrollment(student_id,class_id,status)");
            jdbc.execute("CREATE TABLE IF NOT EXISTS academic_write_lock (id INTEGER PRIMARY KEY CHECK(id=1), revision INTEGER NOT NULL)");
            jdbc.update("INSERT INTO academic_write_lock(id,revision) VALUES(1,0) ON CONFLICT(id) DO NOTHING");
        });
    }

    /** Must be the first database operation inside an academic write transaction. */
    public void lockWrites() { jdbc.update("UPDATE academic_write_lock SET revision=revision+1 WHERE id=1"); }

    public List<TrainingClass> classes() { return jdbc.query("SELECT * FROM training_class ORDER BY name COLLATE NOCASE,id", this::mapClass); }
    public Optional<TrainingClass> find(long id) { return jdbc.query("SELECT * FROM training_class WHERE id=?", this::mapClass,id).stream().findFirst(); }
    public boolean nameExists(String key, Long exceptId) {
        return jdbc.queryForObject("SELECT count(*) FROM training_class WHERE name_key=? AND (? IS NULL OR id<>?)",Integer.class,key,exceptId,exceptId)>0;
    }
    public long insert(TrainingClass c, String key) {
        String now=Instant.now().toString();
        return jdbc.queryForObject("""
                INSERT INTO training_class(name,name_key,description,modality,level,capacity,active,created_at,updated_at)
                VALUES(?,?,?,?,?,?,?,?,?) RETURNING id
                """,Long.class,c.name(),key,c.description(),c.modality(),c.level(),c.capacity(),c.active(),now,now);
    }
    public void update(TrainingClass c, String key) {
        jdbc.update("UPDATE training_class SET name=?,name_key=?,description=?,modality=?,level=?,capacity=?,active=?,updated_at=? WHERE id=?",
                c.name(),key,c.description(),c.modality(),c.level(),c.capacity(),c.active(),Instant.now().toString(),c.id());
    }

    public List<ClassTeacher> teachers(long classId) { return jdbc.query("SELECT * FROM class_teacher WHERE class_id=? ORDER BY id",this::mapTeacher,classId); }
    public Optional<ClassTeacher> teacher(long id) { return jdbc.query("SELECT * FROM class_teacher WHERE id=?",this::mapTeacher,id).stream().findFirst(); }
    public boolean teaches(long classId, long userId) {
        return jdbc.queryForObject("SELECT count(*) FROM class_teacher WHERE class_id=? AND user_id=? AND ended_at IS NULL",Integer.class,classId,userId)>0;
    }
    public boolean sharedTeacher(long first, long second) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM class_teacher a JOIN class_teacher b ON a.user_id=b.user_id
                WHERE a.class_id=? AND b.class_id=? AND a.ended_at IS NULL AND b.ended_at IS NULL
                """,Integer.class,first,second)>0;
    }
    public long addTeacher(long classId, long userId, boolean responsible) {
        return jdbc.queryForObject("INSERT INTO class_teacher(class_id,user_id,responsible,assigned_at) VALUES(?,?,?,?) RETURNING id",
                Long.class,classId,userId,responsible,Instant.now().toString());
    }
    public void endTeacher(long id) { jdbc.update("UPDATE class_teacher SET ended_at=? WHERE id=? AND ended_at IS NULL",Instant.now().toString(),id); }

    public List<ClassSchedule> schedules(long classId) { return jdbc.query("SELECT * FROM class_schedule WHERE class_id=? ORDER BY day_of_week,start_time,id",this::mapSchedule,classId); }
    public List<ClassSchedule> activeSchedules() { return jdbc.query("SELECT * FROM class_schedule WHERE active=1 ORDER BY day_of_week,start_time,id",this::mapSchedule); }
    public Optional<ClassSchedule> schedule(long id) { return jdbc.query("SELECT * FROM class_schedule WHERE id=?",this::mapSchedule,id).stream().findFirst(); }
    public boolean currentSchedule(long id) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM class_schedule s WHERE s.id=? AND s.deleted_at IS NULL
                AND NOT EXISTS(SELECT 1 FROM class_schedule v WHERE v.supersedes_id=s.id)
                """,Integer.class,id)>0;
    }
    public long addSchedule(long classId, DayOfWeek day, LocalTime start, LocalTime end, Long supersedes) {
        return addSchedule(classId,day,start,end,supersedes,true);
    }
    public long addSchedule(long classId, DayOfWeek day, LocalTime start, LocalTime end, Long supersedes, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO class_schedule(class_id,day_of_week,start_time,end_time,active,created_at,supersedes_id,ended_at)
                VALUES(?,?,?,?,?,?,?,?) RETURNING id
                """,Long.class,classId,day.getValue(),start.toString(),end.toString(),active,Instant.now().toString(),supersedes,active?null:Instant.now().toString());
    }
    public void endSchedule(long id) { jdbc.update("UPDATE class_schedule SET active=0,ended_at=? WHERE id=? AND active=1",Instant.now().toString(),id); }
    public void scheduleActive(long id,boolean active) {
        jdbc.update("UPDATE class_schedule SET active=?,ended_at=? WHERE id=?",active,active?null:Instant.now().toString(),id);
    }
    public void deleteSchedule(long id) {
        jdbc.update("UPDATE class_schedule SET active=0,ended_at=coalesce(ended_at,?),deleted_at=? WHERE id=?",
                Instant.now().toString(),Instant.now().toString(),id);
    }
    public void scheduleEvent(long id,long actor,String action) {
        jdbc.update("INSERT INTO class_schedule_event(schedule_id,actor_id,action,occurred_at) VALUES(?,?,?,?)",id,actor,action,Instant.now().toString());
    }

    public List<ClassEnrollment> enrollments(long classId) { return jdbc.query("SELECT * FROM class_enrollment WHERE class_id=? ORDER BY id DESC",this::mapEnrollment,classId); }
    public Optional<ClassEnrollment> enrollment(long id) { return jdbc.query("SELECT * FROM class_enrollment WHERE id=?",this::mapEnrollment,id).stream().findFirst(); }
    public int enrollmentCount(long classId) { return jdbc.queryForObject("SELECT count(*) FROM class_enrollment WHERE class_id=? AND status='ACTIVE'",Integer.class,classId); }
    public boolean enrolled(long classId,long studentId) {
        return jdbc.queryForObject("SELECT count(*) FROM class_enrollment WHERE class_id=? AND student_id=? AND status='ACTIVE'",Integer.class,classId,studentId)>0;
    }
    public long addEnrollment(long classId,long studentId,String notes) {
        return jdbc.queryForObject("INSERT INTO class_enrollment(class_id,student_id,enrolled_at,status,notes) VALUES(?,?,?,'ACTIVE',?) RETURNING id",
                Long.class,classId,studentId,Instant.now().toString(),notes);
    }
    public void endEnrollment(long id) { jdbc.update("UPDATE class_enrollment SET status='ENDED',ended_at=? WHERE id=? AND status='ACTIVE'",Instant.now().toString(),id); }

    private TrainingClass mapClass(ResultSet r,int row) throws SQLException {
        return new TrainingClass(r.getLong("id"),r.getString("name"),r.getString("description"),r.getString("modality"),r.getString("level"),
                integer(r,"capacity"),r.getBoolean("active"),Instant.parse(r.getString("created_at")),Instant.parse(r.getString("updated_at")));
    }
    private ClassTeacher mapTeacher(ResultSet r,int row) throws SQLException {
        return new ClassTeacher(r.getLong("id"),r.getLong("class_id"),r.getLong("user_id"),r.getBoolean("responsible"),Instant.parse(r.getString("assigned_at")),instant(r,"ended_at"));
    }
    private ClassSchedule mapSchedule(ResultSet r,int row) throws SQLException {
        return new ClassSchedule(r.getLong("id"),r.getLong("class_id"),DayOfWeek.of(r.getInt("day_of_week")),LocalTime.parse(r.getString("start_time")),
                LocalTime.parse(r.getString("end_time")),r.getBoolean("active"),Instant.parse(r.getString("created_at")),instant(r,"ended_at"),longValue(r,"supersedes_id"),instant(r,"deleted_at"));
    }
    private ClassEnrollment mapEnrollment(ResultSet r,int row) throws SQLException {
        return new ClassEnrollment(r.getLong("id"),r.getLong("class_id"),r.getLong("student_id"),Instant.parse(r.getString("enrolled_at")),instant(r,"ended_at"),r.getString("notes"));
    }
    private static Instant instant(ResultSet r,String field) throws SQLException { String value=r.getString(field); return value==null?null:Instant.parse(value); }
    private static Integer integer(ResultSet r,String field) throws SQLException { int value=r.getInt(field); return r.wasNull()?null:Integer.valueOf(value); }
    private static Long longValue(ResultSet r,String field) throws SQLException { long value=r.getLong(field); return r.wasNull()?null:Long.valueOf(value); }
}
