package br.com.wadahouse.repository;

import br.com.wadahouse.model.StudentBiometric;
import br.com.wadahouse.service.biometric.TemplateCipher;
import jakarta.annotation.PostConstruct;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Insert-only import: conflicts preserve the original encrypted evidence. */
@Repository
public class BiometricTemplateRepository {
    private final JdbcTemplate jdbc;
    private final TemplateCipher cipher;
    public BiometricTemplateRepository(JdbcTemplate jdbc, TemplateCipher cipher) { this.jdbc=jdbc;this.cipher=cipher; }
    @PostConstruct public void initialize() {
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS biometric_template (
              device_serial TEXT NOT NULL, template_id INTEGER NOT NULL CHECK(template_id>0),
              student_id INTEGER NOT NULL REFERENCES student(id) ON DELETE RESTRICT,
              finger_label TEXT NOT NULL, enrolled_at TEXT NOT NULL, imported_at TEXT NOT NULL,
              compatibility TEXT NOT NULL, sha256 TEXT NOT NULL, encrypted BLOB NOT NULL,
              PRIMARY KEY(device_serial,template_id))
            """);
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS biometric_key_history (
              singleton INTEGER PRIMARY KEY CHECK(singleton=1), evidence INTEGER NOT NULL DEFAULT 0,
              verifier BLOB, verifier_context TEXT)
            """);
        jdbc.update("INSERT OR IGNORE INTO biometric_key_history(singleton,evidence) VALUES(1,0)");
        jdbc.update("UPDATE biometric_key_history SET evidence=1 WHERE EXISTS(SELECT 1 FROM biometric_template)");
        jdbc.execute("""
            CREATE TRIGGER IF NOT EXISTS biometric_key_used AFTER INSERT ON biometric_template
            BEGIN UPDATE biometric_key_history SET evidence=1 WHERE singleton=1; END
            """);
    }
    private String context(String serial,long id,long student,String finger,String date,String compatibility,String hash) {
        return java.util.stream.Stream.of("WADA-AES256-GCM-1",serial,Long.toString(id),Long.toString(student),finger,date,compatibility,hash)
                .map(s->Base64.getEncoder().encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                .collect(java.util.stream.Collectors.joining("."));
    }
    public void checkKey() {
        cipher.checkKey();
        validateVerifier(null);
        jdbc.query("SELECT device_serial,template_id FROM biometric_template LIMIT 1",(org.springframework.jdbc.core.RowCallbackHandler)r->read(r.getString(1),r.getLong(2)));
    }
    public static final String VERIFIER="WADAHOUSE-BIOMETRIC-KEY-1";
    public boolean hasEvidence() { return jdbc.queryForObject("SELECT count(*) FROM biometric_key_history WHERE singleton=1 AND (evidence<>0 OR verifier IS NOT NULL)",Integer.class)>0; }
    public void noteEvidence() { jdbc.update("UPDATE biometric_key_history SET evidence=1 WHERE singleton=1"); }
    public boolean reserveInitialization() {
        return jdbc.update("UPDATE biometric_key_history SET evidence=1 WHERE singleton=1 AND evidence=0 AND verifier IS NULL AND NOT EXISTS(SELECT 1 FROM biometric_template)")==1;
    }
    private void validateVerifier(java.nio.file.Path candidate) {
        jdbc.query("SELECT verifier,verifier_context FROM biometric_key_history WHERE singleton=1 AND verifier IS NOT NULL",(org.springframework.jdbc.core.RowCallbackHandler)r->{
            String plain=candidate==null?cipher.decrypt(r.getBytes(1),r.getString(2)):cipher.decryptWithKey(r.getBytes(1),r.getString(2),candidate);
            if(!VERIFIER.equals(plain))throw new IllegalStateException("A chave não corresponde ao histórico de proteção desta instalação. Recupere a chave original.");
        });
    }
    public int validateCandidate(java.nio.file.Path candidate) {
        byte[] key=cipher.files().load(candidate);Arrays.fill(key,(byte)0);
        validateVerifier(candidate);
        return jdbc.query("SELECT * FROM biometric_template",(r,n)->{
            String plain=cipher.decryptWithKey(r.getBytes("encrypted"),context(r.getString("device_serial"),r.getLong("template_id"),r.getLong("student_id"),r.getString("finger_label"),r.getString("enrolled_at"),r.getString("compatibility"),r.getString("sha256")),candidate);
            if(!TemplateCipher.hash(plain).equals(r.getString("sha256")))throw new IllegalStateException("Não foi possível confirmar a integridade de todos os templates. Preserve o banco e a chave original.");
            return 1;
        }).size();
    }
    public void rememberKey(java.nio.file.Path candidate) {
        validateVerifier(candidate);
        String context="biometric-key-history:"+UUID.randomUUID();
        byte[] verifier=candidate==null?cipher.encrypt(VERIFIER,context):cipher.encryptWithKey(VERIFIER,context,candidate);
        jdbc.update("UPDATE biometric_key_history SET evidence=1,verifier=?,verifier_context=? WHERE singleton=1 AND verifier IS NULL",verifier,context);
    }
    public String compatibility(String serial,long id) { return jdbc.queryForObject("SELECT compatibility FROM biometric_template WHERE device_serial=? AND template_id=?",String.class,serial,id); }
    public Set<Long> ids(String serial) { return new TreeSet<>(jdbc.query("SELECT template_id FROM biometric_template WHERE device_serial=?",(r,n)->r.getLong(1),serial)); }
    public record Reference(String serial,long id,long student,String finger,String enrolledAt,String compatibility) { }
    public List<Reference> references(){
        return jdbc.query("SELECT device_serial,template_id,student_id,finger_label,enrolled_at,compatibility FROM biometric_template ORDER BY device_serial,template_id",
            (r,n)->new Reference(r.getString(1),r.getLong(2),r.getLong(3),r.getString(4),r.getString(5),r.getString(6)));
    }
    public boolean contains(String serial,long id){return jdbc.queryForObject("SELECT count(*) FROM biometric_template WHERE device_serial=? AND template_id=?",Integer.class,serial,id)>0;}
    public Optional<String> read(String serial,long id) {
        return jdbc.query("SELECT * FROM biometric_template WHERE device_serial=? AND template_id=?",(r,n)-> {
            String plain=cipher.decrypt(r.getBytes("encrypted"),context(serial,id,r.getLong("student_id"),r.getString("finger_label"),r.getString("enrolled_at"),r.getString("compatibility"),r.getString("sha256")));
            if(!TemplateCipher.hash(plain).equals(r.getString("sha256")))throw new IllegalStateException("Integridade SHA-256 inválida para ID "+id+". Preserve os dados para diagnóstico.");
            return plain;
        },serial,id).stream().findFirst();
    }
    public void store(StudentBiometric a,String template,String compatibility) {
        checkKey();
        if(template==null || template.isBlank())throw new IllegalStateException("O leitor não devolveu um template válido. Confira o cadastro antes de repetir.");
        var existing=read(a.deviceSerial(),a.templateId());
        if(existing.isPresent()) {
            Integer owners=jdbc.queryForObject("SELECT count(*) FROM biometric_template WHERE device_serial=? AND template_id=? AND student_id=? AND finger_label=?",Integer.class,a.deviceSerial(),a.templateId(),a.studentId(),a.fingerLabel());
            if(!existing.get().equals(template) || owners==null || owners!=1)throw new IllegalStateException("Template ou titular divergente no ID "+a.templateId()+". O registro original foi preservado; confira o diagnóstico.");
            return;
        }
        String hash=TemplateCipher.hash(template), date=a.createdAt().toString();
        byte[] encrypted=cipher.encrypt(template,context(a.deviceSerial(),a.templateId(),a.studentId(),a.fingerLabel(),date,compatibility,hash));
        jdbc.update("INSERT INTO biometric_template VALUES (?,?,?,?,?,?,?,?,?)",a.deviceSerial(),a.templateId(),a.studentId(),a.fingerLabel(),date,java.time.Instant.now().toString(),compatibility,hash,encrypted);
        rememberKey(null);
    }
    public void delete(String serial,long id) { jdbc.update("DELETE FROM biometric_template WHERE device_serial=? AND template_id=?",serial,id); }
}
