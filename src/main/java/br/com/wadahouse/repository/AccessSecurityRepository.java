package br.com.wadahouse.repository;

import jakarta.annotation.PostConstruct;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Additive migration; credentials never enter audit payloads. */
@Repository
public class AccessSecurityRepository {
    private final JdbcTemplate jdbc;
    public AccessSecurityRepository(JdbcTemplate jdbc,UserRepository users){this.jdbc=jdbc;}
    @PostConstruct void initialize(){
        jdbc.execute("CREATE TABLE IF NOT EXISTS access_recovery(user_id INTEGER PRIMARY KEY REFERENCES app_user(id), hash TEXT NOT NULL, revision INTEGER NOT NULL DEFAULT 1)");
        jdbc.execute("CREATE TABLE IF NOT EXISTS access_throttle(id INTEGER PRIMARY KEY CHECK(id=1), failures INTEGER NOT NULL DEFAULT 0, retry_after INTEGER NOT NULL DEFAULT 0)");
        jdbc.update("INSERT OR IGNORE INTO access_throttle(id) VALUES(1)");
        jdbc.execute("CREATE TABLE IF NOT EXISTS security_event(id INTEGER PRIMARY KEY, occurred_at TEXT NOT NULL, event_type TEXT NOT NULL, target_user INTEGER, actor_user INTEGER, outcome TEXT NOT NULL)");
    }
    public void audit(String type,Long target,Long actor,String outcome){
        jdbc.update("INSERT INTO security_event(occurred_at,event_type,target_user,actor_user,outcome) VALUES(?,?,?,?,?)",java.time.Instant.now().toString(),type,target,actor,outcome);
    }
}
