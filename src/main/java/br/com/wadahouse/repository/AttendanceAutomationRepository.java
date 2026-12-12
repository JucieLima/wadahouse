package br.com.wadahouse.repository;

import jakarta.annotation.PostConstruct;
import br.com.wadahouse.model.TrainingSession;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Additive, idempotent migration. No biometric images or templates are stored. */
@Repository
public class AttendanceAutomationRepository {
    private final JdbcTemplate jdbc;
    public AttendanceAutomationRepository(JdbcTemplate jdbc, TrainingSessionRepository dependency) { this.jdbc=jdbc; }
    @PostConstruct void initialize() {
        jdbc.execute("CREATE TABLE IF NOT EXISTS attendance_automation_settings(id INTEGER PRIMARY KEY CHECK(id=1), tolerance INTEGER NOT NULL CHECK(tolerance BETWEEN 1 AND 100))");
        jdbc.update("INSERT INTO attendance_automation_settings VALUES(1,50) ON CONFLICT DO NOTHING");
        jdbc.execute("CREATE TABLE IF NOT EXISTS session_collection_policy(session_id INTEGER NOT NULL REFERENCES training_session(id), slot TEXT NOT NULL, tolerance INTEGER NOT NULL CHECK(tolerance BETWEEN 1 AND 100), PRIMARY KEY(session_id,slot))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS attendance_notice(notice_key TEXT PRIMARY KEY, session_id INTEGER REFERENCES training_session(id), message TEXT NOT NULL, opened_at TEXT NOT NULL, resolved INTEGER NOT NULL DEFAULT 0)");
        jdbc.execute("CREATE TABLE IF NOT EXISTS biometric_pending(id INTEGER PRIMARY KEY, student_id INTEGER NOT NULL REFERENCES student(id), serial TEXT NOT NULL, template_id INTEGER NOT NULL, identified_at TEXT NOT NULL, resolved_session INTEGER REFERENCES training_session(id), resolved_by INTEGER REFERENCES app_user(id), justification TEXT)");
        jdbc.execute("CREATE TABLE IF NOT EXISTS biometric_pending_candidate(pending_id INTEGER NOT NULL REFERENCES biometric_pending(id), session_id INTEGER NOT NULL REFERENCES training_session(id), PRIMARY KEY(pending_id,session_id))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS biometric_availability(id INTEGER PRIMARY KEY, boot TEXT NOT NULL, from_at TEXT NOT NULL, through_at TEXT NOT NULL, healthy INTEGER NOT NULL, detail TEXT NOT NULL)");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_availability_boot ON biometric_availability(boot,from_at)");
        jdbc.execute("CREATE TABLE IF NOT EXISTS attendance_automation_event(id INTEGER PRIMARY KEY, session_id INTEGER NOT NULL REFERENCES training_session(id), action TEXT NOT NULL, occurred_at TEXT NOT NULL, detail TEXT NOT NULL)");
    }
    public int collectionTolerance(TrainingSession lesson){
        String slot=lesson.date()+"T"+lesson.start()+"/"+lesson.end();
        jdbc.update("INSERT INTO session_collection_policy(session_id,slot,tolerance) SELECT ?,?,tolerance FROM attendance_automation_settings WHERE id=1 ON CONFLICT DO NOTHING",lesson.id(),slot);
        return jdbc.queryForObject("SELECT tolerance FROM session_collection_policy WHERE session_id=? AND slot=?",Integer.class,lesson.id(),slot);
    }
    public int tolerance(){return jdbc.queryForObject("SELECT tolerance FROM attendance_automation_settings WHERE id=1",Integer.class);}
    public void tolerance(int value){jdbc.update("UPDATE attendance_automation_settings SET tolerance=? WHERE id=1",value);}
    public record Notice(String key,Long sessionId,String message) { @Override public String toString(){return message;} }
    public void notice(String key,Long lesson,String message,Instant now){jdbc.update("INSERT INTO attendance_notice(notice_key,session_id,message,opened_at) VALUES(?,?,?,?) ON CONFLICT(notice_key) DO UPDATE SET message=excluded.message,resolved=0",key,lesson,message,now.toString());}
    public List<Notice> notices(){return jdbc.query("SELECT * FROM attendance_notice WHERE resolved=0 ORDER BY opened_at,notice_key",(r,n)->new Notice(r.getString("notice_key"),r.getObject("session_id")==null?null:r.getLong("session_id"),r.getString("message")));}
    public void resolve(String key){jdbc.update("UPDATE attendance_notice SET resolved=1 WHERE notice_key=?",key);}
    public void resolveSession(long session){jdbc.update("UPDATE attendance_notice SET resolved=1 WHERE session_id=? AND notice_key NOT LIKE 'pending:%'",session);}
    public record Pending(long id,long studentId,Instant identifiedAt,List<Long> candidates) { }
    public List<Long> candidates(long id){return jdbc.query("SELECT session_id FROM biometric_pending_candidate WHERE pending_id=? ORDER BY session_id",(r,n)->r.getLong(1),id);}
    public List<Pending> pending(){return jdbc.query("SELECT * FROM biometric_pending WHERE resolved_session IS NULL ORDER BY id",(r,n)->new Pending(r.getLong("id"),r.getLong("student_id"),Instant.parse(r.getString("identified_at")),candidates(r.getLong("id"))));}
    public long pend(long student,String studentName,String serial,long template,Instant at,List<Long> candidates){
        // Repeated reads of the same unresolved candidate set reuse one durable occurrence.
        for(var p:pending())if(p.studentId()==student && new HashSet<>(p.candidates()).equals(new HashSet<>(candidates)))return p.id();
        long id=jdbc.queryForObject("INSERT INTO biometric_pending(student_id,serial,template_id,identified_at) VALUES(?,?,?,?) RETURNING id",Long.class,student,serial,template,at.toString());
        for(long lesson:candidates)jdbc.update("INSERT INTO biometric_pending_candidate VALUES(?,?)",id,lesson);
        notice("pending:"+id,null,"Identificação de "+studentName+" aguardando atribuição de presença.",at);return id;
    }
    public boolean blocks(long session){return jdbc.queryForObject("SELECT count(*) FROM biometric_pending p JOIN biometric_pending_candidate c ON c.pending_id=p.id WHERE p.resolved_session IS NULL AND c.session_id=?",Integer.class,session)>0;}
    public void assign(long id,long lesson,long actor,String reason){if(jdbc.update("UPDATE biometric_pending SET resolved_session=?,resolved_by=?,justification=? WHERE id=? AND resolved_session IS NULL",lesson,actor,reason,id)!=1)throw new IllegalStateException("Identificação já resolvida. Atualize a lista.");resolve("pending:"+id);}
    public void availability(String boot,Instant from,Instant through,boolean healthy,String detail){if(healthy && jdbc.update("UPDATE biometric_availability SET through_at=?,detail=? WHERE boot=? AND from_at=? AND healthy=1",through.toString(),detail,boot,from.toString())>0)return;jdbc.update("INSERT INTO biometric_availability(boot,from_at,through_at,healthy,detail) VALUES(?,?,?,?,?)",boot,from.toString(),through.toString(),healthy,detail);}
    public record Interval(Instant from,Instant through,boolean healthy) { }
    public List<Interval> intervals(String boot){return jdbc.query("SELECT * FROM biometric_availability WHERE boot=? ORDER BY from_at",(r,n)->new Interval(Instant.parse(r.getString("from_at")),Instant.parse(r.getString("through_at")),r.getBoolean("healthy")),boot);}
    public void event(long session,String action,Instant at,String detail){jdbc.update("INSERT INTO attendance_automation_event(session_id,action,occurred_at,detail) VALUES(?,?,?,?)",session,action,at.toString(),detail);}
    public boolean collectionSettled(long session,String window){return jdbc.queryForObject("SELECT count(*) FROM attendance_automation_event WHERE session_id=? AND action='SYSTEM_COLLECTION_SETTLED' AND detail=?",Integer.class,session,window)>0;}

}
