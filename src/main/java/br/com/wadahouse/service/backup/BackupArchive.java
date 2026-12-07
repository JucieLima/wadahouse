package br.com.wadahouse.service.backup;

import br.com.wadahouse.repository.*;
import br.com.wadahouse.service.biometric.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.zip.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.sqlite.*;

/** Encrypted archive manifest and offline validation. Never initializes/migrates a database. */
public final class BackupArchive {
    public record Verified(String version,Instant created,int files,long bytes,int templates,Path directory) { }
    public static final long MAX_BYTES=16L*1024*1024*1024;
    private BackupArchive(){}
    public static String version(){
        Properties p=new Properties();try(var in=BackupArchive.class.getResourceAsStream("/META-INF/build-info.properties")){if(in!=null)p.load(in);}catch(IOException e){throw new IllegalStateException("Versão indisponível.",e);}
        return p.getProperty("build.version","0.9.2");
    }
    public static String hash(Path file)throws IOException {
        try(var input=Files.newInputStream(file)){var digest=MessageDigest.getInstance("SHA-256");byte[] bytes=new byte[65536];for(int n;(n=input.read(bytes))!=-1;)digest.update(bytes,0,n);return HexFormat.of().formatHex(digest.digest());}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    static boolean allowed(String name){
        return name.equals("database/wadahouse.db")||name.equals("security/biometric.key")||Set.of("config/appearance.properties","config/installation.properties","config/biometric-device.properties").contains(name)||name.startsWith("uploads/");
    }
    static Path safe(Path root,String name)throws IOException {
        if(name.isBlank()||name.contains("\\")||name.contains(":")||name.startsWith("/")||Arrays.asList(name.split("/",-1)).stream().anyMatch(s->s.isBlank()||s.equals("..")||s.equals("."))||!allowed(name))throw new IOException("Componente de backup inválido.");
        Path resolved=root.resolve(name).normalize();if(!resolved.startsWith(root))throw new IOException("Caminho fora da recuperação.");return resolved;
    }
    public static void write(Path directory,Path payload)throws IOException {
        var manifest=new Properties();manifest.setProperty("format","1");manifest.setProperty("application",version());manifest.setProperty("created",Instant.now().toString());
        var files=new ArrayList<Path>();
        try(var entries=Files.walk(directory)){entries.filter(Files::isRegularFile).forEach(files::add);}
        if(files.size()>10000)throw new IOException("Quantidade de arquivos acima do limite do formato.");
        files.sort(Comparator.comparing(Path::toString));long total=0;int index=0;
        try(var zip=new ZipOutputStream(Files.newOutputStream(payload,StandardOpenOption.CREATE_NEW))){
            for(var file:files){
                String name=directory.relativize(file).toString().replace('\\','/');safe(directory,name);
                if(Files.isSymbolicLink(file)||!file.toRealPath().equals(file.toAbsolutePath().normalize()))throw new IOException("Links não são aceitos no backup.");
                long size=Files.size(file);total+=size;if(total>MAX_BYTES)throw new IOException("Backup acima do limite de 16 GiB.");
                String prefix="file."+(index++)+".";manifest.setProperty(prefix+"name",name);manifest.setProperty(prefix+"size",Long.toString(size));manifest.setProperty(prefix+"sha256",hash(file));
                zip.putNextEntry(new ZipEntry(name));Files.copy(file,zip);zip.closeEntry();
            }
            manifest.setProperty("count",Integer.toString(index));zip.putNextEntry(new ZipEntry("manifest.properties"));manifest.store(zip,"Authenticated inside WADABAK2 envelope");zip.closeEntry();
        }
    }
    public static Verified validate(Path payload,Path stage)throws IOException {
        try(var zip=new ZipFile(payload.toFile())){
            var m=zip.getEntry("manifest.properties");if(m==null||m.getSize()<0||m.getSize()>4*1024*1024)throw new IOException("Manifesto ausente ou inválido.");
            var manifest=new Properties();try(var input=zip.getInputStream(m)){manifest.load(input);}
            if(!"1".equals(manifest.getProperty("format")))throw new IOException("Formato incompatível.");
            String app=manifest.getProperty("application","");if(!app.matches("\\d+\\.\\d+\\.\\d+")||compare(app,version())>0)throw new IOException("Backup exige uma versão mais recente do WadaHouse. Não será feito downgrade.");
            int count=Integer.parseInt(manifest.getProperty("count","-1"));if(count<3||count>10000||zip.size()!=count+1)throw new IOException("Inventário do pacote incompleto.");
            long total=0;var names=new HashSet<String>();
            for(int i=0;i<count;i++){
                String prefix="file."+i+".",name=manifest.getProperty(prefix+"name","");Path file=safe(stage,name);
                if(!names.add(name))throw new IOException("Componente repetido.");
                long size=Long.parseLong(manifest.getProperty(prefix+"size","-1"));var entry=zip.getEntry(name);
                if(size<0||(total+=size)>MAX_BYTES||entry==null||entry.isDirectory()||entry.getSize()!=size)throw new IOException("Tamanho de componente inválido.");
                Files.createDirectories(file.getParent());
                try(var in=zip.getInputStream(entry);var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)){
                    byte[] buffer=new byte[65536];long written=0;for(int n;(n=in.read(buffer))!=-1;){if((written+=n)>size)throw new IOException("Componente excedeu o tamanho autenticado.");out.write(buffer,0,n);}if(written!=size)throw new IOException("Componente incompleto.");
                }
                if(!hash(file).equals(manifest.getProperty(prefix+"sha256")))throw new IOException("Integridade SHA-256 não confirmada.");
            }
            if(!names.containsAll(Set.of("database/wadahouse.db","security/biometric.key","config/installation.properties")))throw new IOException("Banco, chave ou identidade de instalação ausentes.");
            int verified=validateDatabase(stage);
            return new Verified(app,Instant.parse(manifest.getProperty("created")),count,total,verified,stage);
        }catch(IOException e){throw e;}catch(Exception e){throw new IOException("Backup inválido ou incompatível. Nenhum ambiente foi substituído.",e);}
    }
    private static int compare(String a,String b){String[] x=a.split("\\."),y=b.split("\\.");for(int i=0;i<3;i++){int n=Integer.compare(Integer.parseInt(x[i]),Integer.parseInt(y[i]));if(n!=0)return n;}return 0;}
    public static int validateDatabase(Path stage)throws IOException {
        try{
            Path db=stage.resolve("database/wadahouse.db"),key=stage.resolve("security/biometric.key");
            var files=new BiometricKeyFiles(stage.resolve("config"),key,()->"");
            // Extraction inherits a protected staging directory; assign the key exclusively to this account.
            var acl=Files.getFileAttributeView(key,java.nio.file.attribute.AclFileAttributeView.class);
            if(acl!=null){var owner=Files.getOwner(stage);Files.setOwner(key,owner);acl.setAcl(List.of(java.nio.file.attribute.AclEntry.newBuilder().setType(java.nio.file.attribute.AclEntryType.ALLOW).setPrincipal(owner).setPermissions(java.nio.file.attribute.AclEntryPermission.values()).build()));}
            else Files.setPosixFilePermissions(key,java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            var config=new SQLiteConfig();config.setReadOnly(true);var source=new SQLiteDataSource(config);source.setUrl("jdbc:sqlite:"+db);
            try(var connection=source.getConnection();var statement=connection.createStatement()){
                try(var r=statement.executeQuery("PRAGMA quick_check")){if(!r.next()||!"ok".equals(r.getString(1))||r.next())throw new IOException("Integridade SQLite não confirmada.");}
                try(var r=statement.executeQuery("PRAGMA foreign_key_check")){if(r.next())throw new IOException("Há vínculos inconsistentes no banco.");}
            }
            var jdbc=new JdbcTemplate(source);var marker=new Properties();try(var in=Files.newInputStream(stage.resolve("config/installation.properties"))){marker.load(in);}
            String identity=jdbc.queryForObject("SELECT value FROM app_setting WHERE key='installation.id'",String.class);
            if(!"COMPLETE".equals(marker.getProperty("state"))||identity==null||!identity.equals(marker.getProperty("id")))throw new IOException("Banco e marcador de instalação não correspondem.");
            if(jdbc.queryForObject("SELECT count(*) FROM student_biometrics b LEFT JOIN student s ON s.id=b.student_id WHERE s.id IS NULL",Integer.class)!=0)throw new IOException("Titularidade inconsistente.");
            if(jdbc.queryForObject("SELECT count(*) FROM student_biometrics b LEFT JOIN biometric_template t ON t.device_serial=b.device_serial AND t.template_id=b.template_id WHERE t.template_id IS NULL",Integer.class)!=0)throw new IOException("Há vínculos sem template local. Importe o conteúdo com conferência de titularidade antes de confirmar um backup biométrico completo.");
            if(jdbc.queryForObject("SELECT count(*) FROM biometric_template t JOIN student_biometrics b ON b.device_serial=t.device_serial AND b.template_id=t.template_id WHERE t.student_id<>b.student_id OR t.finger_label<>b.finger_label",Integer.class)!=0)throw new IOException("Vínculos biométricos divergentes.");
            var templates=new BiometricTemplateRepository(jdbc,new TemplateCipher(files));
            int validated=templates.validateCandidate(key);
            for(var ref:templates.references()){
                byte[] plain=null;
                try{String content=templates.read(ref.serial(),ref.id()).orElseThrow();if(content.length()>1024*1024)throw new IOException("Template excede o limite permitido.");plain=Base64.getDecoder().decode(content);if(plain.length==0)throw new IOException("Template vazio.");}
                finally{if(plain!=null)Arrays.fill(plain,(byte)0);}
            }
            return validated;
        }catch(IOException e){throw e;}catch(Exception e){throw new IOException("Não foi possível validar banco, chave, autenticação dos templates ou vínculos. Preserve o backup e confira a senha.",e);}
    }
}
