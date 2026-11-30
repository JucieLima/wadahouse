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
    }
    private String context(String serial,long id,long student,String finger,String date,String compatibility,String hash) {
        return java.util.stream.Stream.of("WADA-AES256-GCM-1",serial,Long.toString(id),Long.toString(student),finger,date,compatibility,hash)
                .map(s->Base64.getEncoder().encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                .collect(java.util.stream.Collectors.joining("."));
    }
    public void checkKey() {
        cipher.checkKey();
        jdbc.query("SELECT device_serial,template_id FROM biometric_template LIMIT 1",(org.springframework.jdbc.core.RowCallbackHandler)r->read(r.getString(1),r.getLong(2)));
    }
    public String compatibility(String serial,long id) { return jdbc.queryForObject("SELECT compatibility FROM biometric_template WHERE device_serial=? AND template_id=?",String.class,serial,id); }
    public Set<Long> ids(String serial) { return new TreeSet<>(jdbc.query("SELECT template_id FROM biometric_template WHERE device_serial=?",(r,n)->r.getLong(1),serial)); }
    public Optional<String> read(String serial,long id) {
        return jdbc.query("SELECT * FROM biometric_template WHERE device_serial=? AND template_id=?",(r,n)-> {
            String plain=cipher.decrypt(r.getBytes("encrypted"),context(serial,id,r.getLong("student_id"),r.getString("finger_label"),r.getString("enrolled_at"),r.getString("compatibility"),r.getString("sha256")));
            if(!TemplateCipher.hash(plain).equals(r.getString("sha256")))throw new IllegalStateException("Integridade SHA-256 inválida para ID "+id+". Preserve os dados para diagnóstico.");
            return plain;
        },serial,id).stream().findFirst();
    }
    public void store(StudentBiometric a,String template,String compatibility) {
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
    }
    public void delete(String serial,long id) { jdbc.update("DELETE FROM biometric_template WHERE device_serial=? AND template_id=?",serial,id); }
}
