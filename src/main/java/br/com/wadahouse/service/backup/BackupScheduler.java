package br.com.wadahouse.service.backup;

import br.com.wadahouse.config.*;
import br.com.wadahouse.model.Permission;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.BiometricKeyFiles;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Simple in-process scheduler: overdue work runs while the application is open, without login dependence. */
@Service
public final class BackupScheduler {
    public record Settings(boolean enabled,String directory,int hours,int retention,String message){ }
    private final StoragePaths paths;private final BackupService backups;private final SessionService session;private final AuthorizationService auth;
    private final Clock clock;
    private final AtomicBoolean running=new AtomicBoolean();private volatile Instant retryAfter=Instant.EPOCH;
    @org.springframework.beans.factory.annotation.Autowired public BackupScheduler(StoragePaths paths,BackupService backups,SessionService session,AuthorizationService auth){this(paths,backups,session,auth,Clock.systemUTC());}
    BackupScheduler(StoragePaths paths,BackupService backups,SessionService session,AuthorizationService auth,Clock clock){this.paths=paths;this.backups=backups;this.session=session;this.auth=auth;this.clock=clock;}
    private void require(long stamp){if(!session.isCurrent(stamp))throw new SecurityException("A sessão mudou.");auth.require(Permission.MANAGE_ACADEMY_SETTINGS);}
    private Path file(){return paths.config().resolve("backup-schedule.properties");}
    private Path secret(){return paths.config().resolve("automatic-backup.secret");}
    private Properties properties()throws java.io.IOException {var p=new Properties();if(Files.exists(file()))try(var in=Files.newInputStream(file())){p.load(in);}return p;}
    private Settings read(){try{var p=properties();return new Settings(Boolean.parseBoolean(p.getProperty("enabled","false")),p.getProperty("directory",paths.root().resolve("backups").toString()),Integer.parseInt(p.getProperty("hours","24")),Integer.parseInt(p.getProperty("retention","7")),p.getProperty("message","Nenhum agendamento executado. A execução automática depende de o WadaHouse estar aberto."));}catch(Exception e){throw new IllegalStateException("Configuração de backups inválida. Reconfigure o agendamento; as cópias existentes foram preservadas.",e);}}
    public Settings settings(long stamp){require(stamp);return read();}
    public synchronized void save(long stamp,boolean enabled,Path directory,int hours,int retention,char[] password){
        require(stamp);if(hours<1||hours>720||retention<1||retention>365)throw new IllegalArgumentException("Use periodicidade de 1 a 720 horas e retenção de 1 a 365 cópias.");
        if(directory==null||enabled&&!Files.isDirectory(directory))throw new IllegalArgumentException("Selecione um diretório existente para os backups.");
        byte[] plain=null,protectedValue=null;
        try(var gate=StorageGate.read()){
            if(enabled&&password.length>0){if(password.length<12)throw new IllegalArgumentException("Use uma senha de backup com pelo menos 12 caracteres.");var encoded=StandardCharsets.UTF_8.encode(CharBuffer.wrap(password));plain=new byte[encoded.remaining()];encoded.get(plain);protectedValue=WindowsSecret.protect(plain);}
            if(enabled&&protectedValue==null&&!Files.exists(secret()))throw new IllegalArgumentException("Informe a senha de recuperação para habilitar o backup automático.");
            var p=properties();p.setProperty("enabled",Boolean.toString(enabled));p.setProperty("directory",(Files.exists(directory)?directory.toRealPath():directory.toAbsolutePath().normalize()).toString());p.setProperty("hours",Integer.toString(hours));p.setProperty("retention",Integer.toString(retention));
            if(protectedValue!=null){Path temp=paths.config().resolve(".automatic-secret-"+UUID.randomUUID());BiometricKeyFiles.createProtected(temp,false);try{Files.write(temp,protectedValue);Files.move(temp,secret(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}}
            write(p);retryAfter=Instant.EPOCH;
        }catch(java.io.IOException e){throw new IllegalStateException("Não foi possível salvar o agendamento. Confira o diretório e suas permissões.",e);}
        finally{Arrays.fill(password,'\0');if(plain!=null)Arrays.fill(plain,(byte)0);if(protectedValue!=null)Arrays.fill(protectedValue,(byte)0);}
    }
    private void write(Properties p)throws java.io.IOException {Path temp=Files.createTempFile(paths.config(),"backup-schedule-",".tmp");try{try(var out=Files.newOutputStream(temp)){p.store(out,"Backup schedule; password is DPAPI protected separately");}Files.move(temp,file(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}}
    @Scheduled(fixedDelay=60000,initialDelay=60000)
    public void tick(){
        if(!running.compareAndSet(false,true))return;
        char[] password=null;byte[] plain=null;
        try{
            var setting=read();if(!setting.enabled()||clock.instant().isBefore(retryAfter))return;
            var history=backups.entries();Instant last=Instant.EPOCH;
            for(var entry:history)if(Files.isRegularFile(Path.of(entry.file()))&&BackupArchive.hash(Path.of(entry.file())).equals(entry.sha256())){last=entry.created();break;}
            if(clock.instant().isBefore(last.plus(Duration.ofHours(setting.hours()))))return;
            plain=WindowsSecret.unprotect(Files.readAllBytes(secret()));CharBuffer decoded=StandardCharsets.UTF_8.decode(ByteBuffer.wrap(plain));password=new char[decoded.remaining()];decoded.get(password);
            var result=backups.createAutomatic(Path.of(setting.directory()),password);password=null;
            record("Backup automático concluído em "+result.created()+". Última cópia válida preservada.");
            try{retain(Path.of(setting.directory()),setting.retention());}catch(java.io.IOException retentionFailure){record("Backup automático concluído, mas a retenção não pôde ser aplicada. Nenhuma cópia válida necessária foi removida.");}
        }catch(Exception failure){retryAfter=clock.instant().plusSeconds(300);try{record("Backup automático não concluído. Confira destino, espaço e senha de recuperação. Nova tentativa em cinco minutos enquanto o aplicativo estiver aberto.");}catch(Exception ignored){}org.slf4j.LoggerFactory.getLogger(getClass()).warn("Backup automático indisponível: {}. Conteúdo e segredos omitidos.",failure.getClass().getSimpleName());}
        finally{if(password!=null)Arrays.fill(password,'\0');if(plain!=null)Arrays.fill(plain,(byte)0);running.set(false);}
    }
    private synchronized void record(String message)throws java.io.IOException {try(var gate=StorageGate.read()){var p=properties();p.setProperty("message",message);write(p);}}
    void retain(Path directory,int count)throws java.io.IOException {
        Path real=directory.toRealPath();var valid=new ArrayList<BackupService.Entry>();
        for(var entry:backups.entries()){
            Path file=Path.of(entry.file());if(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toRealPath().getParent().equals(real)&&file.getFileName().toString().matches("WadaHouse-.*\\.wbackup")&&BackupArchive.hash(file).equals(entry.sha256()))valid.add(entry);
        }
        // Only authenticated-at-creation, unchanged, application-owned copies; never the last valid copy.
        for(int i=Math.max(1,count);i<valid.size();i++)Files.deleteIfExists(Path.of(valid.get(i).file()));
    }
}
