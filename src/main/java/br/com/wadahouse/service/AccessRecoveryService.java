package br.com.wadahouse.service;

import br.com.wadahouse.model.*;
import br.com.wadahouse.repository.*;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Offline recovery. Database CAS consumes a code exactly once, including across processes. */
@Service
public final class AccessRecoveryService {
    public static final class Code {
        private String text;
        private final String hash;
        private final long expires=System.currentTimeMillis()+900_000;
        private Code(String text,String hash){this.text=text;this.hash=hash;}
        public String text(){if(text==null)throw new IllegalStateException("Gere um novo código.");return text;}
        String hash(){if(text==null||System.currentTimeMillis()>expires)throw new IllegalStateException("O código expirou. Gere outro antes de continuar.");return hash;}
        public boolean available(){return text!=null&&System.currentTimeMillis()<=expires;}
        public void clear(){text=null;}
        @Override public String toString(){return "[código de recuperação protegido]";}
    }
    public static final class Permit {
        private final long userId,revision,expires=System.currentTimeMillis()+300_000;
        private final String hash;
        private boolean cancelled;
        private Permit(long id,long revision,String hash){userId=id;this.revision=revision;this.hash=hash;}
        public void cancel(){cancelled=true;}
        @Override public String toString(){return "[autorização restrita de recuperação]";}
    }
    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final PasswordService passwords;
    private final SessionService session;
    private final AuthorizationService auth;
    private final AccessSecurityRepository audit;
    private final TransactionTemplate tx;
    private final String dummy;
    public AccessRecoveryService(JdbcTemplate jdbc,UserRepository users,PasswordService passwords,SessionService session,
            AuthorizationService auth,AccessSecurityRepository audit,PlatformTransactionManager manager){
        this.jdbc=jdbc;this.users=users;this.passwords=passwords;this.session=session;this.auth=auth;this.audit=audit;tx=new TransactionTemplate(manager);
        dummy=passwords.hashRecoverySecret(UUID.randomUUID().toString());
    }
    public Code prepareCode(){
        String alphabet="23456789ABCDEFGHJKLMNPQRSTUVWXYZ"; // 32 symbols, 160 random bits.
        var random=new SecureRandom();var value=new StringBuilder();
        for(int i=0;i<32;i++){if(i>0&&i%4==0)value.append('-');value.append(alphabet.charAt(random.nextInt(32)));}
        String text=value.toString();return new Code(text,passwords.hashRecoverySecret(normalize(text)));
    }
    @org.springframework.beans.factory.annotation.Autowired private AcademicTime academicTime;
    public java.time.ZoneId academyZone(){return academicTime.zone();}
    public String academyName(){return jdbc.queryForObject("SELECT name FROM academy_settings WHERE id=1",String.class);}
    public long sessionStamp(){return session.currentGeneration();}
    private static String normalize(String value){return value==null?"":value.toUpperCase(Locale.ROOT).replaceAll("[\\s-]","");}
    public boolean hasCode(long stamp){synchronized(session){require(stamp);return hasCodeFor(session.requireUser().id());}}
    private boolean hasCodeFor(long id){return jdbc.queryForObject("SELECT count(*) FROM access_recovery WHERE user_id=?",Integer.class,id)>0;}
    private void require(long stamp){if(!session.isCurrent(stamp))throw new SecurityException("Sua sessão mudou. Entre novamente.");}
    private User confirm(long stamp,String secret){
        require(stamp);User user=session.requireUser();
        if(users.isLocked(user.id(),System.currentTimeMillis()))throw new IllegalArgumentException("Muitas tentativas. Aguarde um minuto.");
        if(!passwords.matches(secret,users.passwordHash(user.id()))){users.recordFailure(user.id(),System.currentTimeMillis());throw new IllegalArgumentException("A senha atual não confere.");}
        if(user.passwordChangeRequired())throw new SecurityException("Atualize sua senha antes de configurar a recuperação.");
        return user;
    }
    public void replace(long stamp,String existing,Code code,boolean stored){
        if(!stored)throw new IllegalArgumentException("Confirme que guardou o código de recuperação.");
        String hash=code.hash();
        synchronized(session){User user=confirm(stamp,existing);tx.executeWithoutResult(s->{
            saveCode(user.id(),hash);audit.audit("RECOVERY_REPLACED",user.id(),user.id(),"SUCCESS");
        });}
    }
    public Code prepareForAccount(long stamp,String existing){synchronized(session){confirm(stamp,existing);return prepareCode();}}
    void saveCode(long id,String hash){jdbc.update("INSERT INTO access_recovery(user_id,hash) VALUES(?,?) ON CONFLICT(user_id) DO UPDATE SET hash=excluded.hash,revision=access_recovery.revision+1",id,hash);}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("Usuário ou código inválidos, ou tentativa temporariamente indisponível. Confira os dados e aguarde antes de tentar novamente. Sem o código, procure outro administrador ou o suporte técnico.");}
    public Permit validate(String username,String input){
        if(input!=null&&input.length()>256)input="";
        final String code=normalize(input);
        Permit permit=tx.execute(s->{
            // Reserve the throttle write before reading: attempts survive restarts and cannot race.
            jdbc.update("UPDATE access_throttle SET failures=failures WHERE id=1");
            long until=jdbc.queryForObject("SELECT retry_after FROM access_throttle WHERE id=1",Long.class);
            if(until>System.currentTimeMillis()){audit.audit("RECOVERY_ATTEMPT",null,null,"THROTTLED");return null;}
            var user=users.find(username==null?"":username.strip().toLowerCase(Locale.ROOT));
            var rows=user.isEmpty()?List.<Map<String,Object>>of():jdbc.queryForList("SELECT hash,revision FROM access_recovery WHERE user_id=?",user.get().id());
            String hash=rows.isEmpty()?dummy:(String)rows.getFirst().get("hash");
            boolean valid=passwords.matches(code,hash);
            if(!valid||user.isEmpty()||!user.get().active()||rows.isEmpty()){
                int count=jdbc.queryForObject("SELECT failures FROM access_throttle WHERE id=1",Integer.class)+1;
                long delay=count<5?0:Math.min(300_000L,1000L << Math.min(9,count-5));
                jdbc.update("UPDATE access_throttle SET failures=?,retry_after=? WHERE id=1",Math.min(count,100),System.currentTimeMillis()+delay);
                audit.audit("RECOVERY_ATTEMPT",user.map(User::id).orElse(null),null,"DENIED");return null;
            }
            return new Permit(user.get().id(),((Number)rows.getFirst().get("revision")).longValue(),hash);
        });
        if(permit==null)throw invalid();return permit;
    }
    public void recover(Permit permit,String replacement,String confirmation,Code next,boolean stored){
        if(permit==null||permit.cancelled||permit.expires<System.currentTimeMillis())throw invalid();
        if(!stored)throw new IllegalArgumentException("Guarde o novo código e confirme o armazenamento antes de redefinir a senha.");
        passwords.validateNew(replacement,users.findById(permit.userId).orElseThrow(AccessRecoveryService::invalid).username());if(!Objects.equals(replacement,confirmation))throw new IllegalArgumentException("A confirmação da nova senha não confere.");
        String hash=passwords.hash(replacement),nextHash=next.hash();
        tx.executeWithoutResult(s->{
            int changed=jdbc.update("UPDATE access_recovery SET hash=?,revision=revision+1 WHERE user_id=? AND revision=? AND hash=? AND EXISTS(SELECT 1 FROM app_user WHERE id=? AND active=1)",nextHash,permit.userId,permit.revision,permit.hash,permit.userId);
            if(changed!=1)throw invalid();
            users.changePassword(permit.userId,hash);users.clearFailures(permit.userId);
            jdbc.update("UPDATE access_throttle SET failures=0,retry_after=0 WHERE id=1");
            audit.audit("PASSWORD_RECOVERED",permit.userId,null,"SUCCESS");
        });permit.cancel();
    }
    public void resetByAdministrator(long stamp,long target,String current,String temporary,String confirmation){
        passwords.validateAdministrative(temporary);if(!Objects.equals(temporary,confirmation))throw new IllegalArgumentException("A confirmação da senha temporária não confere.");
        synchronized(session){User actor=confirm(stamp,current);auth.require(Permission.MANAGE_USERS);
            User affected=users.findById(target).orElseThrow(AccessRecoveryService::invalid);
            if(target==actor.id()||affected.role()==Role.DEVELOPER)throw new SecurityException("Use Minha conta para sua senha. Contas de desenvolvedor não podem ser redefinidas por esta operação.");
            passwords.validateNew(temporary,affected.username());
            String hash=passwords.hash(temporary);
            tx.executeWithoutResult(s->{users.changePassword(target,hash);users.clearFailures(target);jdbc.update("UPDATE app_user SET must_change_password=1 WHERE id=?",target);
                jdbc.update("DELETE FROM access_recovery WHERE user_id=?",target);audit.audit("ADMIN_PASSWORD_RESET",target,actor.id(),"SUCCESS");});
        }
    }
}
