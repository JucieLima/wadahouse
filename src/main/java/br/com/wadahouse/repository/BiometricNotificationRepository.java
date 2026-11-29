package br.com.wadahouse.repository;

import jakarta.annotation.PostConstruct;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Presentation inbox, deliberately independent of templates, attendance and immutable audit. */
@Repository
public class BiometricNotificationRepository {
    public record Notification(long id,Instant at,String type,String description,String details) { }
    private final JdbcTemplate jdbc;
    public BiometricNotificationRepository(JdbcTemplate jdbc,StudentBiometricRepository dependency){this.jdbc=jdbc;}
    @PostConstruct void initialize(){jdbc.execute("CREATE TABLE IF NOT EXISTS biometric_notification(id INTEGER PRIMARY KEY AUTOINCREMENT,occurred_at TEXT NOT NULL,type TEXT NOT NULL,description TEXT NOT NULL,details TEXT NOT NULL,source_key TEXT UNIQUE,dismissed INTEGER NOT NULL DEFAULT 0)");}
    public void add(String type,String summary,String details,String key){jdbc.update("INSERT INTO biometric_notification(occurred_at,type,description,details,source_key) VALUES(?,?,?,?,?) ON CONFLICT(source_key) DO NOTHING",Instant.now().toString(),type,summary,details,key);}
    public void importPending(){
        for(String table:List.of("biometric_operation","biometric_deletion")){
            String condition=table.equals("biometric_operation")?"state IN ('RESERVED','CAPTURE_REQUESTED','REVIEW_REQUIRED')":"state<>'COMPLETED'";
            var rows=jdbc.queryForList("SELECT * FROM "+table+" WHERE "+condition);
            for(var row:rows){
                String type=table.equals("biometric_operation")?"Cadastro pendente":"Exclusão pendente";
                String details="Operação: "+row.get("id")+"\nLeitor: "+row.get("device_serial")+"\nTemplate ID: "+row.get("template_id")+"\nOperador ID: "+row.get("actor_id")+"\nSituação: "+row.get("state")+"\nCódigo: "+row.get("detail_code")+"\nAluno ID: "+row.get("student_id")+"\nCriada em: "+row.get("created_at")+"\nAtualizada em: "+row.get("updated_at")+"\nConfira o leitor e os vínculos antes de repetir a operação.";
                jdbc.update("INSERT INTO biometric_notification(occurred_at,type,description,details,source_key) VALUES(?,?,?,?,?) ON CONFLICT(source_key) DO UPDATE SET details=excluded.details",row.get("created_at"),type,"Operação biométrica requer conferência",details,table+":"+row.get("id"));
            }
        }
    }
    public List<Notification> list(){return jdbc.query("SELECT * FROM biometric_notification WHERE dismissed=0 ORDER BY id DESC",(r,n)->new Notification(r.getLong("id"),Instant.parse(r.getString("occurred_at")),r.getString("type"),r.getString("description"),r.getString("details")));}
    public void dismiss(long id){jdbc.update("UPDATE biometric_notification SET dismissed=1 WHERE id=?",id);}
    public void clear(long throughId){jdbc.update("UPDATE biometric_notification SET dismissed=1 WHERE id<=?",throughId);}
}
