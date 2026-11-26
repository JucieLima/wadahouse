package br.com.wadahouse.repository;
import jakarta.annotation.PostConstruct;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
/** Known activation history starts at migration; never infers unknown historical validity. */
@Repository
public class AcademicProgramRepository {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    public AcademicProgramRepository(JdbcTemplate jdbc,TrainingClassRepository dependency,PlatformTransactionManager manager) {this.jdbc=jdbc;tx=new TransactionTemplate(manager);}
    @PostConstruct void initialize() {tx.executeWithoutResult(status -> {
        jdbc.execute("CREATE TABLE IF NOT EXISTS academic_calendar_epoch(id INTEGER PRIMARY KEY CHECK(id=1),known_since TEXT NOT NULL)");
        jdbc.execute("CREATE TABLE IF NOT EXISTS academic_program_event(id INTEGER PRIMARY KEY AUTOINCREMENT,kind TEXT NOT NULL CHECK(kind IN ('CLASS','SCHEDULE')),entity_id INTEGER NOT NULL,active INTEGER NOT NULL CHECK(active IN(0,1)),occurred_at TEXT NOT NULL)");
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_program_validity ON academic_program_event(kind,entity_id,occurred_at,id)");
        if(jdbc.queryForObject("SELECT count(*) FROM academic_calendar_epoch",Integer.class)==0) {
            String now=Instant.now().toString();
            jdbc.update("INSERT INTO academic_calendar_epoch VALUES(1,?)",now);
            jdbc.update("INSERT INTO academic_program_event(kind,entity_id,active,occurred_at) SELECT 'CLASS',id,active,? FROM training_class",now);
            jdbc.update("INSERT INTO academic_program_event(kind,entity_id,active,occurred_at) SELECT 'SCHEDULE',id,active,? FROM class_schedule",now);
        }
        jdbc.execute("CREATE TRIGGER IF NOT EXISTS calendar_class_insert AFTER INSERT ON training_class BEGIN INSERT INTO academic_program_event(kind,entity_id,active,occurred_at) VALUES('CLASS',NEW.id,NEW.active,NEW.created_at); END");
        jdbc.execute("CREATE TRIGGER IF NOT EXISTS calendar_class_update AFTER UPDATE OF active ON training_class WHEN OLD.active<>NEW.active BEGIN INSERT INTO academic_program_event(kind,entity_id,active,occurred_at) VALUES('CLASS',NEW.id,NEW.active,strftime('%Y-%m-%dT%H:%M:%fZ','now')); END");
        jdbc.execute("CREATE TRIGGER IF NOT EXISTS calendar_schedule_insert AFTER INSERT ON class_schedule BEGIN INSERT INTO academic_program_event(kind,entity_id,active,occurred_at) VALUES('SCHEDULE',NEW.id,NEW.active,NEW.created_at); END");
        jdbc.execute("CREATE TRIGGER IF NOT EXISTS calendar_schedule_update AFTER UPDATE OF active ON class_schedule WHEN OLD.active<>NEW.active BEGIN INSERT INTO academic_program_event(kind,entity_id,active,occurred_at) VALUES('SCHEDULE',NEW.id,NEW.active,strftime('%Y-%m-%dT%H:%M:%fZ','now')); END");
    });}
    public Instant knownSince() {return Instant.parse(jdbc.queryForObject("SELECT known_since FROM academic_calendar_epoch WHERE id=1",String.class));}
    public boolean activeAt(String kind,long id,Instant time) {
        return jdbc.query("SELECT active,occurred_at,id FROM academic_program_event WHERE kind=? AND entity_id=? ORDER BY julianday(occurred_at) DESC,id DESC",(r,n) -> new State(r.getBoolean(1),Instant.parse(r.getString(2))),kind,id)
            .stream().filter(e -> !e.at().isAfter(time)).findFirst().map(State::active).orElse(false);
    }
    private record State(boolean active,Instant at) { }
}
