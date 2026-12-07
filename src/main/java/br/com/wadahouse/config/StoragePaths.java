package br.com.wadahouse.config;

import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.sql.DriverManager;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Resolves storage before SQLite can create a file. Never repairs or replaces a missing database. */
@Component
public final class StoragePaths implements AutoCloseable {
    private final Path root,config,database,marker;
    private final boolean production;
    private InstallationLock installationLock,biometricLock;
    private final Properties installation=new Properties();
    public StoragePaths(Environment env) {
        production=env.matchesProfiles("production");
        String override=env.getProperty("wadahouse.data-dir","");
        if(production&&!override.isBlank()&&!Path.of(override).isAbsolute())throw new IllegalStateException("Informe um diretório de dados absoluto para produção.");
        if(production && override.isBlank()) {
            String programData=System.getenv("ProgramData");
            if(programData==null||programData.isBlank())throw new IllegalStateException("ProgramData indisponível. Informe um diretório de dados absoluto para homologação.");
            root=Path.of(programData,"WadaHouse").toAbsolutePath().normalize();
        }else root=DataDirectory.resolve(override);
        config=production?root.resolve("config"):root;
        database=production?root.resolve("database/wadahouse.db"):root.resolve("wadahouse.db");
        marker=config.resolve("installation.properties");
        try {
            if(production){SecureStorage.ensureRoot(root);SecureStorage.checkEnvironment(root);}
            Files.createDirectories(config);Files.createDirectories(database.getParent());
            if(production)installationLock=new InstallationLock(root,"installation.lock");
            if(env.getProperty("wadahouse.biometric.enabled",Boolean.class,false))biometricLock=new InstallationLock(config);
            if(Files.exists(root.resolve("recovery-in-progress.properties")))throw new IOException("Recuperação interrompida. Use o assistente para reverter antes de abrir o banco.");
            if(production){
                preflight();
                for(String directory:List.of("uploads","backups","logs"))Files.createDirectories(root.resolve(directory));
            }
        }catch(Exception e){closeQuietly();throw new IllegalStateException("Não foi possível abrir os dados da instalação. Confira permissões, outra instância aberta e a presença do banco original. Preserve os arquivos e solicite recuperação; não apague o marcador de instalação.",e);}
    }
    private void preflight() throws Exception {
        boolean exists=Files.exists(database,LinkOption.NOFOLLOW_LINKS);
        if(Files.exists(root.resolve("wadahouse.db")))throw new IOException("Banco no formato de desenvolvimento: use o ambiente original; não há migração silenciosa de diretórios.");
        if(Files.exists(marker)){
            try(var input=Files.newInputStream(marker)){installation.load(input);}
            if(installation.getProperty("id","").isBlank()||!Set.of("PENDING","COMMITTING","COMPLETE").contains(installation.getProperty("state")))throw new IOException("Marcador divergente.");
            if(!exists){
                // PENDING is written before allocating SQLite, and is advanced before any credential/key write.
                if(!"PENDING".equals(markerState())||Files.exists(root.resolve("security")))throw new IOException("Banco anteriormente utilizado ausente.");
                Files.createFile(database);exists=true;
            }
        }
        if(exists){
            if(!Files.isRegularFile(database,LinkOption.NOFOLLOW_LINKS))throw new IOException("Banco inválido.");
            if(Files.size(database)==0){if("PENDING".equals(markerState()))return;throw new IOException("Banco inválido.");}
            var checkConfig=new org.sqlite.SQLiteConfig();checkConfig.setReadOnly(true);
            try(var c=DriverManager.getConnection("jdbc:sqlite:"+database,checkConfig.toProperties());var s=c.createStatement()){
                try(var r=s.executeQuery("PRAGMA quick_check")){if(!r.next()||!"ok".equals(r.getString(1)))throw new IOException("Banco corrompido.");}
                try(var r=s.executeQuery("SELECT username,password_hash FROM app_user LIMIT 1")){/* Validate legacy schema before migrations. */}
                catch(java.sql.SQLException e){if(!"PENDING".equals(markerState())||!e.getMessage().contains("no such table: app_user"))throw e;}
            }
        }else{
            // Existing key/config evidence is never interpreted as a clean installation.
            try(var entries=Files.list(config)){if(entries.anyMatch(p->!p.getFileName().toString().equals("biometric-installation.lock")))throw new IOException("Configuração anterior sem banco.");}
            if(Files.exists(root.resolve("security")))throw new IOException("Segurança anterior sem banco.");
            installation.setProperty("id",UUID.randomUUID().toString());installation.setProperty("state","PENDING");writeMarker();
            Files.createFile(database);
        }
    }
    public synchronized void writeMarker() throws IOException {
        Path temp=Files.createTempFile(config,"installation-",".tmp");
        try{
            try(var out=Files.newOutputStream(temp)){installation.store(out,"WadaHouse installation identity - no secrets");}
            try{Files.move(temp,marker,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,marker,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temp);}
    }
    public synchronized void mark(String id,String state){
        installation.setProperty("id",id);installation.setProperty("state",state);
        try{writeMarker();}catch(IOException e){throw new IllegalStateException("Não foi possível confirmar o marcador da instalação. Os dados foram preservados; reinicie para retomar a confirmação.");}
    }
    public String installationId(){return installation.getProperty("id","");}
    public String markerState(){return installation.getProperty("state","");}
    public boolean production(){return production;}
    public Path root(){return root;}
    public Path config(){return config;}
    public Path database(){return database;}
    public Path key(){return root.resolve("security/biometric.key");}
    @jakarta.annotation.PreDestroy @Override public void close() throws IOException {try{if(biometricLock!=null)biometricLock.close();}finally{if(installationLock!=null)installationLock.close();}}
    private void closeQuietly(){try{close();}catch(IOException ignored){}}
}
