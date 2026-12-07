package br.com.wadahouse.service.backup;

import br.com.wadahouse.config.*;
import br.com.wadahouse.model.Permission;
import br.com.wadahouse.service.*;
import br.com.wadahouse.service.biometric.*;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.springframework.stereotype.Service;

/** Consistent SQLite snapshot + protected files, encrypted before publication. No reader operations. */
@Service
public final class BackupService {
    public record Entry(String file,Instant created,long bytes,String version,String sha256,String status) { }
    private final StoragePaths paths;
    private final DataSource source;
    private final TemplateCipher cipher;
    private final AuthorizationService authorization;
    private final SessionService session;
    private final AtomicBoolean busy=new AtomicBoolean();
    public BackupService(StoragePaths paths,DataSource source,TemplateCipher cipher,AuthorizationService authorization,SessionService session){
        this.paths=paths;this.source=source;this.cipher=cipher;this.authorization=authorization;this.session=session;
    }
    public Path root(){return paths.root();}
    private void require(long stamp){if(!session.isCurrent(stamp))throw new SecurityException("A sessão mudou. Reabra Backup e recuperação.");authorization.require(Permission.MANAGE_ACADEMY_SETTINGS);}
    public Entry create(long stamp,Path destination,char[] password){require(stamp);return createInternal(destination,password,()->require(stamp));}
    Entry createAutomatic(Path destination,char[] password){return createInternal(destination,password,()->{});}
    private Entry createInternal(Path destination,char[] password,Runnable authorized){
        if(!busy.compareAndSet(false,true))throw new IllegalStateException("Já existe um backup ou verificação em andamento. Aguarde.");
        Path work=null,pending=null;
        try{
            if(destination==null||!Files.isDirectory(destination))throw new IllegalArgumentException("Selecione um diretório de destino existente.");
            Path target=destination.toRealPath().resolve("WadaHouse-"+Instant.now().toString().replace(':','-')+"-"+UUID.randomUUID()+".wbackup");
            if(target.startsWith(paths.root().resolve("security"))||target.startsWith(paths.root().resolve("database")))throw new IllegalArgumentException("Escolha um destino separado do banco e da chave.");
            work=workspace(paths.root());Path snapshot=Files.createDirectory(work.resolve("snapshot"));
            try(var freeze=StorageGate.snapshot()){
                Path database=snapshot.resolve("database/wadahouse.db");Files.createDirectories(database.getParent());
                try(var connection=source.getConnection()){
                    int result=connection.unwrap(org.sqlite.SQLiteConnection.class).getDatabase().backup("main",database.toString(),null);
                    if(result!=0)throw new IOException("O snapshot SQLite não foi confirmado.");
                }
                // The backup API captures WAL commits. Normalize only the standalone snapshot so no
                // transient WAL/SHM files are required or included in the portable package.
                try(var normalized=java.sql.DriverManager.getConnection("jdbc:sqlite:"+database);var statement=normalized.createStatement()){
                    try(var mode=statement.executeQuery("PRAGMA journal_mode=DELETE")){if(!mode.next()||!"delete".equalsIgnoreCase(mode.getString(1)))throw new IOException("Snapshot SQLite não consolidado.");}
                }
                for(String name:List.of("appearance.properties","installation.properties","biometric-device.properties")){
                    Path file=paths.config().resolve(name);if(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)){Files.createDirectories(snapshot.resolve("config"));Files.copy(file,snapshot.resolve("config").resolve(name));}
                }
                Path key=cipher.files().activePath();byte[] checked=cipher.files().load(key);Arrays.fill(checked,(byte)0);
                Files.createDirectories(snapshot.resolve("security"));Files.copy(key,snapshot.resolve("security/biometric.key"));
                Path uploads=paths.root().resolve("uploads");if(Files.exists(uploads))copyTree(uploads,snapshot.resolve("uploads"));
            }
            // Validate what was actually captured, including AES-GCM authentication of every template.
            BackupArchive.validateDatabase(snapshot);
            Path payload=work.resolve("payload.zip");BackupArchive.write(snapshot,payload);
            pending=target.resolveSibling(target.getFileName()+".partial");BackupCodec.encrypt(payload,pending,password);
            Path check=work.resolve("checked.zip");BackupCodec.decrypt(pending,check,password);
            Path validated=Files.createDirectory(work.resolve("checked"));BackupArchive.validate(check,validated);
            authorized.run();try{Files.move(pending,target,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException unsupported){Files.move(pending,target);}pending=null;
            var entry=new Entry(target.toString(),Instant.now(),Files.size(target),BackupArchive.version(),BackupArchive.hash(target),"Íntegro — autenticado e conferido");
            append(entry);return entry;
        }catch(IllegalArgumentException|SecurityException e){throw e;}
        catch(Exception e){throw new IllegalStateException("Não foi possível concluir o backup. "+(e instanceof IOException?e.getMessage()+" ":"")+"Nenhuma cópia anterior foi removida. Confira destino, espaço, senha, chave e integridade dos dados.",e);}
        finally{if(password!=null)Arrays.fill(password,'\0');if(pending!=null)try{Files.deleteIfExists(pending);}catch(IOException ignored){}if(work!=null)cleanup(work);busy.set(false);}
    }
    public BackupArchive.Verified verify(long stamp,Path archive,char[] password){
        require(stamp);if(!busy.compareAndSet(false,true))throw new IllegalStateException("Aguarde a operação de backup atual.");Path work=null;
        try{work=workspace(paths.root());Path payload=work.resolve("verified.zip");BackupCodec.decrypt(archive,payload,password);Path stage=Files.createDirectory(work.resolve("stage"));var v=BackupArchive.validate(payload,stage);require(stamp);return new BackupArchive.Verified(v.version(),v.created(),v.files(),v.bytes(),v.templates(),null);}
        catch(IOException e){throw new IllegalArgumentException(e.getMessage(),e);}
        finally{Arrays.fill(password,'\0');if(work!=null)cleanup(work);busy.set(false);}
    }
    public void export(long stamp,Entry entry,Path destination){
        require(stamp);try{Path original=Path.of(entry.file());if(!BackupArchive.hash(original).equals(entry.sha256()))throw new IOException("A cópia mudou desde a conferência. Verifique-a antes de exportar.");Files.copy(original,destination);require(stamp);if(!BackupArchive.hash(destination).equals(entry.sha256()))throw new IOException("Cópia externa não confirmada.");}
        catch(IOException e){throw new IllegalStateException("Não foi possível exportar o backup. O arquivo original foi preservado.",e);}
    }
    private Path historyFile(){return paths.config().resolve("backup-history.properties");}
    private synchronized void append(Entry entry)throws IOException {
        var p=readHistory();String prefix="entry."+UUID.randomUUID()+".";p.setProperty(prefix+"file",entry.file());p.setProperty(prefix+"created",entry.created().toString());p.setProperty(prefix+"bytes",Long.toString(entry.bytes()));p.setProperty(prefix+"version",entry.version());p.setProperty(prefix+"sha256",entry.sha256());p.setProperty(prefix+"status",entry.status());
        Path temp=Files.createTempFile(paths.config(),"backup-history-",".tmp");try(var out=Files.newOutputStream(temp)){p.store(out,"Backup metadata; no secrets");}Files.move(temp,historyFile(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }
    private Properties readHistory()throws IOException {var p=new Properties();if(Files.exists(historyFile()))try(var in=Files.newInputStream(historyFile())){p.load(in);}return p;}
    public List<Entry> history(long stamp){
        require(stamp);var result=new ArrayList<Entry>();
        for(var entry:entries()){
            String status="Arquivo ausente";
            try{if(Files.isRegularFile(Path.of(entry.file())))status=BackupArchive.hash(Path.of(entry.file())).equals(entry.sha256())?"SHA-256 inalterado desde a autenticação de criação":"Arquivo alterado: valide o pacote";}catch(java.io.IOException e){status="Arquivo inacessível";}
            result.add(new Entry(entry.file(),entry.created(),entry.bytes(),entry.version(),entry.sha256(),status));
        }
        require(stamp);return result;
    }
    synchronized List<Entry> entries(){
        try{var p=readHistory();return p.stringPropertyNames().stream().filter(k->k.endsWith(".file")).map(k->{String prefix=k.substring(0,k.length()-4);return new Entry(p.getProperty(k),Instant.parse(p.getProperty(prefix+"created")),Long.parseLong(p.getProperty(prefix+"bytes")),p.getProperty(prefix+"version"),p.getProperty(prefix+"sha256"),p.getProperty(prefix+"status"));}).sorted(Comparator.comparing(Entry::created).reversed()).toList();}
        catch(Exception e){throw new IllegalStateException("Histórico de backups indisponível; preserve os arquivos e confira as cópias existentes.",e);}
    }
    public static Path workspace(Path root)throws IOException {
        Path parent=root.resolve("backups");Files.createDirectories(parent);Path work=parent.resolve(".backup-work-"+UUID.randomUUID());BiometricKeyFiles.createProtected(work,true);return work;
    }
    static void copyTree(Path source,Path target)throws IOException {
        Path real=source.toRealPath();
        Files.walkFileTree(source,new SimpleFileVisitor<>(){
            private void safe(Path p)throws IOException {if(Files.isSymbolicLink(p)||!p.toRealPath().startsWith(real)||!p.toRealPath().equals(p.toAbsolutePath().normalize()))throw new IOException("Links externos não são aceitos na recuperação.");}
            @Override public FileVisitResult preVisitDirectory(Path p,java.nio.file.attribute.BasicFileAttributes attributes)throws IOException {safe(p);Files.createDirectories(target.resolve(source.relativize(p)));return FileVisitResult.CONTINUE;}
            @Override public FileVisitResult visitFile(Path p,java.nio.file.attribute.BasicFileAttributes attributes)throws IOException {safe(p);Files.copy(p,target.resolve(source.relativize(p)));return FileVisitResult.CONTINUE;}
        });
    }
    public static void cleanup(Path work){
        if(!work.getFileName().toString().startsWith(".backup-work-"))throw new IllegalArgumentException("Área temporária não reconhecida.");
        try(var entries=Files.walk(work)){for(var p:entries.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
        catch(IOException failure){org.slf4j.LoggerFactory.getLogger(BackupService.class).warn("Área temporária protegida não removida; solicite limpeza assistida. Nenhum conteúdo registrado.");}
    }
}
