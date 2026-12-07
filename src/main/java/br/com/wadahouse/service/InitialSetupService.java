package br.com.wadahouse.service;

import br.com.wadahouse.config.StoragePaths;
import br.com.wadahouse.model.Role;
import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.biometric.BiometricKeyFiles;
import java.nio.file.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The only unauthenticated provisioning capability. Guarded by installation identity and DB state. */
@Service
public final class InitialSetupService {
    public enum State { NEW, READY, RECOVERY_REQUIRED }
    public static final class Validation extends IllegalArgumentException {
        private final String field;
        Validation(String field,String message){super(message);this.field=field;}
        public String field(){return field;}
    }
    public static final class Request {
        final String academy,city,state,username,name,email,password,confirmation,theme;
        public Request(String academy,String city,String state,String username,String name,String email,String password,String confirmation,String theme){
            this.academy=academy;this.city=city;this.state=state;this.username=username;this.name=name;this.email=email;this.password=password;this.confirmation=confirmation;this.theme=theme;
        }
        @Override public String toString(){return "[configuração inicial sem exposição de credenciais]";}
    }
    private final StoragePaths paths;
    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final PasswordService passwords;
    private final AccessRecoveryService recovery;
    private final AccessSecurityRepository audit;
    private final BiometricKeyFiles keys;
    private final BiometricTemplateRepository templates;
    private final TransactionTemplate tx;
    public InitialSetupService(StoragePaths paths,JdbcTemplate jdbc,UserRepository users,PasswordService passwords,AccessRecoveryService recovery,
            AccessSecurityRepository audit,BiometricKeyFiles keys,BiometricTemplateRepository templates,PlatformTransactionManager manager){
        this.paths=paths;this.jdbc=jdbc;this.users=users;this.passwords=passwords;this.recovery=recovery;this.audit=audit;this.keys=keys;this.templates=templates;tx=new TransactionTemplate(manager);
    }
    private String setting(String key){return jdbc.query("SELECT value FROM app_setting WHERE key=?",(r,n)->r.getString(1),key).stream().findFirst().orElse("");}
    private void put(String key,String value){jdbc.update("INSERT INTO app_setting(key,value) VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value",key,value);}
    public synchronized State state(){
        String completed=setting("setup.complete"),id=setting("installation.id");
        if(paths.production()){
            if(!id.isEmpty()&&!paths.installationId().isEmpty()&&!id.equals(paths.installationId()))throw new IllegalStateException("O banco não corresponde ao marcador desta instalação. Preserve os arquivos e solicite recuperação.");
            if("COMPLETE".equals(paths.markerState())&&!"true".equals(completed))throw new IllegalStateException("O estado da instalação diverge do banco. O assistente está bloqueado; solicite recuperação.");
        }
        if("true".equals(completed)){
            if(paths.production()&&!"COMPLETE".equals(paths.markerState()))paths.mark(id,"COMPLETE");
            return administratorAvailable()?State.READY:State.RECOVERY_REQUIRED;
        }
        if(users.hasUsers()||users.isDeveloperProvisioned()){
            // A valid legacy installation is adopted, never bootstrapped again.
            if(paths.production()){
                if(!paths.markerState().isBlank())throw new IllegalStateException("Configuração incompleta com contas existentes. Solicite recuperação autorizada.");
                String adopted=id.isBlank()?UUID.randomUUID().toString():id;
                tx.executeWithoutResult(s->{put("installation.id",adopted);put("setup.complete","true");});paths.mark(adopted,"COMPLETE");
                return administratorAvailable()?State.READY:State.RECOVERY_REQUIRED;
            }
            return State.READY;
        }
        if(paths.production()&&paths.installationId().isBlank())throw new IllegalStateException("O banco existente não comprova uma instalação nova. Solicite recuperação; o assistente não será aberto.");
        // Operational evidence rules out a fresh database even if all users were lost.
        if(jdbc.queryForObject("SELECT (SELECT count(*) FROM student)+(SELECT count(*) FROM biometric_template)+(SELECT revision FROM academy_settings WHERE id=1)",Long.class)>0)
            return State.RECOVERY_REQUIRED;
        return State.NEW;
    }
    private boolean administratorAvailable(){return jdbc.queryForObject("SELECT count(*) FROM app_user WHERE active=1 AND role IN ('ADMIN','DEVELOPER') AND password_hash LIKE '$2%'",Integer.class)>0;}
    public void validate(Request r){
        String academy=clean(r.academy),city=clean(r.city),uf=clean(r.state).toUpperCase(Locale.ROOT),name=clean(r.name),username=clean(r.username).toLowerCase(Locale.ROOT),email=clean(r.email);
        if(academy.isBlank()||academy.length()>150)throw new Validation("academy","Informe o nome da academia, com até 150 caracteres.");
        if(city.length()>100)throw new Validation("city","Use até 100 caracteres para a cidade.");
        if(!uf.isEmpty()&&!Arrays.asList("AC","AL","AP","AM","BA","CE","DF","ES","GO","MA","MT","MS","MG","PA","PB","PR","PE","PI","RJ","RN","RS","RO","RR","SC","SP","SE","TO").contains(uf))throw new Validation("state","Selecione um estado válido.");
        if(name.isBlank()||name.length()>150)throw new Validation("name","Informe o nome completo, com até 150 caracteres.");
        if(!username.matches("[a-z0-9][a-z0-9._-]{2,63}"))throw new Validation("username","Usuário deve ter de 3 a 64 caracteres: letras, números, ponto, hífen ou sublinhado.");
        if(!email.isEmpty()&&(email.length()>254||!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")))throw new Validation("email","Confira o e-mail informado ou deixe o campo vazio.");
        if(r.theme==null||!Set.of("KIMURA_WADA","ORIGINAL").contains(r.theme))throw new Validation("theme","Selecione uma identidade visual.");
        try{passwords.validateNew(r.password,username);}catch(IllegalArgumentException e){throw new Validation("password",e.getMessage());}
        if(!Objects.equals(r.password,r.confirmation))throw new Validation("confirmation","A confirmação da senha não confere.");
    }
    public synchronized void finish(Request r,AccessRecoveryService.Code code,boolean stored){
        if(!stored)throw new IllegalArgumentException("Confirme que guardou o código de recuperação antes de concluir.");
        if(state()!=State.NEW)throw new SecurityException("A configuração inicial não está disponível nesta instalação.");
        validate(r);
        String academy=clean(r.academy),city=clean(r.city),uf=clean(r.state).toUpperCase(Locale.ROOT),name=clean(r.name),username=clean(r.username).toLowerCase(Locale.ROOT),email=clean(r.email);
        String passwordHash=passwords.hash(r.password),codeHash=code.hash();
        String installation=paths.installationId().isBlank()?UUID.randomUUID().toString():paths.installationId();
        if(paths.production()&&!keys.activePath().equals(paths.key()))throw new IllegalStateException("Uma instalação nova exige uma chave exclusiva no diretório security desta instalação. Não reutilize a configuração de chave do desenvolvimento.");
        // Persist before touching the key or credentials: a lost DB can no longer look unallocated.
        if(paths.production())paths.mark(installation,"COMMITTING");
        // External files precede the transaction. On retry, validate and reuse, never replace them.
        try{
            if(!Files.exists(keys.activePath())){
                if(templates.hasEvidence()||keys.fileEvidence())throw new IllegalStateException("Há evidências de uma chave anterior. Localize a original antes de continuar.");
                keys.createNew();
            }
            templates.validateCandidate(keys.activePath());
        }catch(RuntimeException failure){audit.audit("SETUP_CRYPTO_INITIALIZATION",null,null,"FAILED");throw failure;}
        tx.executeWithoutResult(s->{
            put("setup.write-lock",UUID.randomUUID().toString());
            if(state()!=State.NEW)throw new SecurityException("A instalação já foi configurada.");
            long admin=users.insert(username,name,passwordHash,Role.ADMIN,true,null);
            users.changePassword(admin,passwordHash);jdbc.update("UPDATE app_user SET email=? WHERE id=?",email,admin);
            recovery.saveCode(admin,codeHash);templates.rememberKey(keys.activePath());
            jdbc.update("UPDATE academy_settings SET name=?,city=?,state=?,revision=revision+1,updated_at=? WHERE id=1",academy,city,uf,java.time.Instant.now().toString());
            put("installation.id",installation);put("setup.theme",r.theme);put("setup.complete","true");
            audit.audit("INITIAL_ADMIN_CREATED",admin,null,"SUCCESS");audit.audit("RECOVERY_CREATED",admin,admin,"SUCCESS");audit.audit("SETUP_COMPLETED",admin,admin,"SUCCESS");
        });
        if(paths.production())paths.mark(installation,"COMPLETE");
        syncTheme();
    }
    /** Repairs only the presentation file from the committed DB value after interrupted setup. */
    public void syncTheme(){
        String theme=setting("setup.theme");if(theme.isBlank())return;
        try{new br.com.wadahouse.view.AppearancePreferences(paths.config()).save(br.com.wadahouse.view.VisualTheme.valueOf(theme));
            jdbc.update("DELETE FROM app_setting WHERE key='setup.theme'");
        }catch(Exception e){throw new IllegalStateException("Os dados foram salvos. Reinicie para concluir a preferência visual; não refaça o cadastro.");}
    }
    private static String clean(String value){return value==null?"":value.strip();}
    public Path dataRoot(){return paths.root();}
}
