package br.com.wadahouse.service.backup;

import br.com.wadahouse.config.*;
import br.com.wadahouse.service.biometric.BiometricKeyFiles;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Offline replacement. Root lock files remain in place while components are replaced. */
public final class OfflineRecovery {
    public record Prepared(Path work,BackupArchive.Verified verified,String payloadHash) implements AutoCloseable {
        public void close(){BackupService.cleanup(work);}
    }
    private static final List<String> COMPONENTS=List.of("database","security","uploads");
    public Prepared prepare(Path archive,char[] password)throws IOException {
        Path temp=Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize();
        Path work=temp.resolve(".backup-work-"+UUID.randomUUID());BiometricKeyFiles.createProtected(work,true);
        try{Path plain=work.resolve("payload.zip");BackupCodec.decrypt(archive,plain,password);Path stage=Files.createDirectory(work.resolve("verified"));return new Prepared(work,BackupArchive.validate(plain,stage),BackupArchive.hash(plain));}
        catch(Exception e){BackupService.cleanup(work);if(e instanceof IOException io)throw io;throw new IOException("Não foi possível validar o pacote.",e);}
        finally{Arrays.fill(password,'\0');}
    }
    private static void target(Path root)throws IOException {
        if(!root.isAbsolute()||root.getParent()==null||root.equals(Path.of(System.getProperty("user.home")))||root.getNameCount()<2)throw new IOException("Selecione o diretório de dados do WadaHouse, não uma pasta geral do computador.");
        if(Files.exists(root)&&!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS))throw new IOException("Destino inválido.");
        if(Files.isDirectory(root))try(var children=Files.list(root)){
            if(children.findAny().isPresent()&&!Files.exists(root.resolve("config/installation.properties"))&&!Files.exists(root.resolve("recovery-in-progress.properties")))throw new IOException("Destino não reconhecido como ambiente WadaHouse. Selecione uma pasta nova/vazia ou a instalação existente.");
        }
    }
    public Path restore(Prepared prepared,Path destination,boolean confirmed)throws IOException {
        if(!confirmed)throw new IllegalArgumentException("Confirme a substituição do ambiente após validar o backup.");
        Path root=destination.toAbsolutePath().normalize();target(root);
        if(!BackupArchive.hash(prepared.work().resolve("payload.zip")).equals(prepared.payloadHash()))throw new IOException("Área de recuperação alterada. Valide novamente o backup.");
        // A NEW destination is allocated only after full authentication and database/key validation.
        SecureStorage.ensureRoot(root);Files.createDirectories(root.resolve("config"));
        try(var primary=new InstallationLock(root,"installation.lock");var biometric=new InstallationLock(root.resolve("config"))){
            if(Files.exists(root.resolve("recovery-in-progress.properties")))throw new IOException("Há uma recuperação interrompida. Reverta-a antes de iniciar outra.");
            Path work=BackupService.workspace(root),previous=root.resolve(".recovery-previous-"+UUID.randomUUID());
            BiometricKeyFiles.createProtected(previous,true);
            try{
                copyComponents(root,previous);
                writePreviousManifest(previous);
                Path incoming=Files.createDirectory(work.resolve("incoming"));BackupArchive.validate(prepared.work().resolve("payload.zip"),incoming);
                Properties marker=new Properties();marker.setProperty("previous",previous.getFileName().toString());
                try(var out=Files.newOutputStream(root.resolve("recovery-in-progress.properties"),StandardOpenOption.CREATE_NEW)){marker.store(out,"Interrupted recovery guard; use the recovery assistant");}
                try{
                    replace(root,incoming,work.resolve("retired"));
                    BackupArchive.validateDatabase(root);SecureStorage.checkEnvironment(root);
                    Files.delete(root.resolve("recovery-in-progress.properties"));
                    return previous;
                }catch(Exception failure){
                    try{rollbackLocked(root,previous,work.resolve("rollback-retired"));}catch(Exception rollback){failure.addSuppressed(rollback);}
                    throw new IOException("Restauração não concluída. O ambiente anterior foi preservado em "+previous+". Se houver marcador de recuperação, use Reverter recuperação interrompida antes de iniciar o aplicativo.",failure);
                }
            }finally{BackupService.cleanup(work);}
        }
    }
    private static void copyComponents(Path source,Path destination)throws IOException {
        for(String name:COMPONENTS)if(Files.exists(source.resolve(name)))BackupService.copyTree(source.resolve(name),destination.resolve(name));
        Path config=source.resolve("config");Files.createDirectories(destination.resolve("config"));
        if(Files.isDirectory(config))try(var entries=Files.list(config)){
            for(Path file:entries.toList())if(!file.getFileName().toString().equals("biometric-installation.lock")){
                if(Files.isDirectory(file))BackupService.copyTree(file,destination.resolve("config").resolve(file.getFileName()));
                else{if(Files.isSymbolicLink(file))throw new IOException("Link de configuração não aceito.");Files.copy(file,destination.resolve("config").resolve(file.getFileName()));}
            }
        }
    }
    private static void replace(Path root,Path source,Path retired)throws IOException {
        Files.createDirectories(retired.resolve("config"));
        for(String name:COMPONENTS){
            if(Files.exists(root.resolve(name)))Files.move(root.resolve(name),retired.resolve(name));
            if(Files.exists(source.resolve(name)))Files.move(source.resolve(name),root.resolve(name));
        }
        try(var entries=Files.list(root.resolve("config"))){for(Path file:entries.toList())if(!file.getFileName().toString().equals("biometric-installation.lock"))Files.move(file,retired.resolve("config").resolve(file.getFileName()));}
        if(Files.isDirectory(source.resolve("config")))try(var entries=Files.list(source.resolve("config"))){for(Path file:entries.toList())Files.move(file,root.resolve("config").resolve(file.getFileName()));}
    }
    private static void writePreviousManifest(Path previous)throws IOException {
        var manifest=new Properties();
        try(var entries=Files.walk(previous)){for(Path file:entries.filter(Files::isRegularFile).toList())manifest.setProperty(previous.relativize(file).toString().replace('\\','/'),BackupArchive.hash(file));}
        try(var out=Files.newOutputStream(previous.resolve("previous-state.properties"),StandardOpenOption.CREATE_NEW)){manifest.store(out,"Protected rollback image hashes");}
    }
    private static void verifyPrevious(Path previous)throws IOException {
        var manifest=new Properties();try(var in=Files.newInputStream(previous.resolve("previous-state.properties"))){manifest.load(in);}
        for(String name:manifest.stringPropertyNames()){
            Path file=previous.resolve(name).normalize();if(!file.startsWith(previous)||name.contains("..")||!BackupArchive.hash(file).equals(manifest.getProperty(name)))throw new IOException("Ambiente de retorno adulterado ou incompleto. Preserve os arquivos e solicite suporte.");
        }
    }
    public void rollback(Path destination)throws IOException {
        Path root=destination.toAbsolutePath().normalize();target(root);
        try(var primary=new InstallationLock(root,"installation.lock");var biometric=new InstallationLock(root.resolve("config"))){
            var marker=new Properties();try(var in=Files.newInputStream(root.resolve("recovery-in-progress.properties"))){marker.load(in);}
            String name=marker.getProperty("previous","");if(!name.matches("\\.recovery-previous-[a-f0-9-]{36}"))throw new IOException("Referência de retorno inválida.");
            Path work=BackupService.workspace(root);try{rollbackLocked(root,root.resolve(name),work.resolve("retired"));}finally{BackupService.cleanup(work);}
        }
    }
    private static void rollbackLocked(Path root,Path previous,Path retired)throws IOException {
        verifyPrevious(previous);Path staged=retired.resolveSibling("rollback-source");Files.createDirectories(staged);
        copyComponents(previous,staged);replace(root,staged,retired);
        Files.deleteIfExists(root.resolve("recovery-in-progress.properties"));
    }
}
