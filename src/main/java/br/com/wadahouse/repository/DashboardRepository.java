package br.com.wadahouse.repository;

import br.com.wadahouse.model.*;
import br.com.wadahouse.model.DashboardData.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Somente SELECTs agregados. Não gera aulas, não migra esquema e não adquire bloqueio de escrita. */
@Repository
public class DashboardRepository {
    private final JdbcTemplate jdbc;
    public DashboardRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record StudentCount(Belt belt,long count) { }
    public record ClassCount(long classes,long schedules) { }

    public List<StudentCount> students(boolean personal,Long studentId){
        return jdbc.query("SELECT belt,count(*) AS total FROM student WHERE active=1 AND (?=0 OR id=?) GROUP BY belt",
            (r,n)->new StudentCount(r.getString("belt")==null?null:Belt.valueOf(r.getString("belt")),r.getLong("total")),personal?1:0,studentId);
    }
    public ClassCount classes(Long teacher){
        return jdbc.queryForObject("""
            SELECT count(DISTINCT c.id) AS classes,count(s.id) AS schedules FROM training_class c
            LEFT JOIN class_schedule s ON s.class_id=c.id AND s.active=1
            WHERE c.active=1 AND (? IS NULL OR EXISTS(SELECT 1 FROM class_teacher t
              WHERE t.class_id=c.id AND t.user_id=? AND t.ended_at IS NULL))
            """,(r,n)->new ClassCount(r.getLong("classes"),r.getLong("schedules")),teacher,teacher);
    }
    public List<AgendaItem> agenda(LocalDate day,Long teacher){
        return jdbc.query("""
            SELECT s.id,s.start_time,s.end_time,s.status,s.session_type,c.name AS class_name,u.name AS teacher,
              count(CASE WHEN a.status='PRESENT' AND s.status<>'CANCELLED' THEN a.id END) AS presences
            FROM training_session s JOIN training_class c ON c.id=s.class_id
            LEFT JOIN app_user u ON u.id=s.teacher_id LEFT JOIN class_attendance a ON a.session_id=s.id
            WHERE s.session_date=? AND (? IS NULL OR EXISTS(SELECT 1 FROM class_teacher t
              WHERE t.class_id=s.class_id AND t.user_id=? AND t.ended_at IS NULL))
            GROUP BY s.id ORDER BY s.start_time,s.end_time,s.id
            """,(r,n)->new AgendaItem(r.getLong("id"),LocalTime.parse(r.getString("start_time")),LocalTime.parse(r.getString("end_time")),
                r.getString("class_name"),r.getString("teacher"),TrainingSession.Status.valueOf(r.getString("status")),
                TrainingSession.Type.valueOf(r.getString("session_type")),r.getLong("presences")),day.toString(),teacher,teacher);
    }
    public Map<LocalDate,Long> presences(LocalDate from,LocalDate to,String localNow,Long teacher){
        var rows=jdbc.query("""
            SELECT s.session_date,count(a.id) AS total FROM class_attendance a
            JOIN training_session s ON s.id=a.session_id
            WHERE a.status='PRESENT' AND s.status IN('IN_PROGRESS','COMPLETED')
              AND s.session_date BETWEEN ? AND ? AND s.session_date || 'T' || s.start_time <= ?
              AND (? IS NULL OR EXISTS(SELECT 1 FROM class_teacher t
                WHERE t.class_id=s.class_id AND t.user_id=? AND t.ended_at IS NULL))
            GROUP BY s.session_date ORDER BY s.session_date
            """,(r,n)->Map.entry(LocalDate.parse(r.getString("session_date")),r.getLong("total")),from.toString(),to.toString(),localNow,teacher,teacher);
        var result=new LinkedHashMap<LocalDate,Long>();rows.forEach(e->result.put(e.getKey(),e.getValue()));return result;
    }
    public List<RecentActivity> activities(Long teacher){
        return jdbc.query("""
            SELECT e.session_id,c.name AS class_name,e.action,e.attendance,e.occurred_at FROM (
              SELECT id,session_id,action,occurred_at,0 AS attendance FROM training_session_event
              UNION ALL SELECT id,session_id,action,occurred_at,1 AS attendance FROM attendance_event
            ) e JOIN training_session s ON s.id=e.session_id JOIN training_class c ON c.id=s.class_id
            WHERE (? IS NULL OR EXISTS(SELECT 1 FROM class_teacher t
              WHERE t.class_id=s.class_id AND t.user_id=? AND t.ended_at IS NULL))
            ORDER BY julianday(e.occurred_at) DESC,e.id DESC,e.attendance DESC LIMIT 6
            """,(r,n)->new RecentActivity(r.getLong("session_id"),r.getString("class_name"),r.getString("action"),r.getBoolean("attendance"),
                Instant.parse(r.getString("occurred_at"))),teacher,teacher);
    }
}
