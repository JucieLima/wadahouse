package br.com.wadahouse.service.biometric;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.Supplier;

/** Filesystem boundary shared by the application and standalone diagnostics. No key content in errors. */
public final class BiometricKeyFiles {
    public enum State { AVAILABLE, MISSING, INVALID, INSECURE_PERMISSIONS }
    public static final class KeyFailure extends IllegalStateException {
        private final State state;
        public KeyFailure(State state) {
            super(switch(state) {
                case MISSING -> "Chave biométrica indisponível: arquivo ausente. Localize a chave original em Configurações; não gere uma substituta para dados existentes.";
                case INSECURE_PERMISSIONS -> "Chave biométrica indisponível: permissões inadequadas. Restrinja o arquivo à conta responsável antes de utilizá-lo.";
                default -> "Chave biométrica indisponível: arquivo inválido ou inacessível. Localize uma cópia íntegra da chave original.";
            });this.state=state;
        }
        public State state() { return state; }
    }
    private final Path dataDirectory,defaultPath;
    private final Supplier<String> configured;
    public BiometricKeyFiles(Path directory) { this(directory,defaultPath(),()->System.getProperty("wadahouse.biometric.key-file",System.getenv("WADAHOUSE_BIOMETRIC_KEY_FILE"))); }
    public BiometricKeyFiles(Path directory,Path defaultPath,Supplier<String> configured) {
        this.dataDirectory=directory.toAbsolutePath().normalize();this.defaultPath=defaultPath.toAbsolutePath().normalize();this.configured=configured;
    }
    public static Path defaultPath() {
        String local=System.getenv("LOCALAPPDATA");
        return (local==null||local.isBlank()?Path.of(System.getProperty("user.home"),"AppData","Local"):Path.of(local)).resolve("WadaHouseSecrets/biometric.key");
    }
    public boolean externallyConfigured() { String value=configured.get();return value!=null&&!value.isBlank(); }
    public Path selectionFile() { return dataDirectory.resolve("biometric-key-location.properties"); }
    public Path defaultLocation() { return defaultPath; }
    public Path activePath() {
        try {
            if(externallyConfigured())return Path.of(configured.get()).toAbsolutePath().normalize();
            if(Files.exists(selectionFile())) {
                var properties=new Properties();try(var input=Files.newInputStream(selectionFile())){properties.load(input);}
                String selected=properties.getProperty("key.path");
                if(selected==null||selected.isBlank())throw new KeyFailure(State.INVALID);
                return Path.of(selected).toAbsolutePath().normalize();
            }
            return defaultPath;
        }catch(KeyFailure e){throw e;}catch(Exception e){throw new KeyFailure(State.INVALID);}
    }
    public boolean fileEvidence() {
        return externallyConfigured() || Files.exists(selectionFile(),LinkOption.NOFOLLOW_LINKS)
                || Files.exists(defaultPath.getParent(),LinkOption.NOFOLLOW_LINKS);
    }
    public byte[] load() { return load(activePath()); }
    public byte[] load(Path path) {
        try {
            if(!Files.exists(path,LinkOption.NOFOLLOW_LINKS))throw new KeyFailure(State.MISSING);
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))throw new KeyFailure(State.INVALID);
            checkPermissions(path);
            if(Files.size(path)>4096)throw new KeyFailure(State.INVALID);
            byte[] key=Base64.getDecoder().decode(Files.readString(path,StandardCharsets.UTF_8).strip());
            if(key.length!=32){Arrays.fill(key,(byte)0);throw new KeyFailure(State.INVALID);}
            return key;
        }catch(KeyFailure e){throw e;}catch(Exception e){throw new KeyFailure(State.INVALID);}
    }
    private static void checkPermissions(Path path)throws java.io.IOException {
        var acl=Files.getFileAttributeView(path,AclFileAttributeView.class);
        if(acl!=null) {
            var owner=Files.getOwner(path);
            if(acl.getAcl().stream().anyMatch(a->a.type()==AclEntryType.ALLOW&&!a.principal().equals(owner)))throw new KeyFailure(State.INSECURE_PERMISSIONS);
        } else if(Files.getPosixFilePermissions(path).stream().anyMatch(p->p.name().startsWith("GROUP_")||p.name().startsWith("OTHERS_")))throw new KeyFailure(State.INSECURE_PERMISSIONS);
    }
    public void select(Path path) {try(var lease=br.com.wadahouse.config.StorageGate.read()){selectLocked(path);}}
    private void selectLocked(Path path) {
        if(externallyConfigured()&&!activePath().equals(path.toAbsolutePath().normalize()))
            throw new IllegalStateException("Há um caminho definido pela configuração externa. Ele tem prioridade; selecione esse mesmo arquivo ou solicite ao responsável o ajuste da configuração.");
        if(externallyConfigured())return;
        Path temporary=null;
        try {
            temporary=Files.createTempFile(dataDirectory,"biometric-key-location-",".tmp");
            var properties=new Properties();properties.setProperty("key.path",path.toAbsolutePath().normalize().toString());
            try(var output=Files.newOutputStream(temporary)){properties.store(output,"Localizacao da chave; nao contem segredos");}
            Files.move(temporary,selectionFile(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(Exception e){throw new IllegalStateException("Não foi possível salvar a localização da chave. A chave original foi preservada; tente novamente.");}
        finally { if(temporary!=null)try{Files.deleteIfExists(temporary);}catch(java.io.IOException ignored){/* Contains only a path, never key data. */} }
    }
    /** Explicit initialization only; never overwrites a directory ACL or an existing file. */
    public void createNew() {try(var lease=br.com.wadahouse.config.StorageGate.read()){createNewLocked();}}
    private void createNewLocked() {
        Path path=activePath();byte[] secret=new byte[32],encoded=null;
        try {
            Path parent=path.getParent();
            if(!Files.exists(parent))createProtected(parent,true);else checkPermissions(parent);
            new SecureRandom().nextBytes(secret);encoded=Base64.getEncoder().encode(secret);
            createProtected(path,false);
            Files.write(path,encoded,StandardOpenOption.WRITE);
            byte[] checked=load(path);Arrays.fill(checked,(byte)0);
        }catch(Exception e){throw new IllegalStateException("Não foi possível concluir a inicialização segura. Nenhum arquivo anterior foi substituído. Confira o armazenamento e as permissões antes de localizar uma chave existente.");}
        finally {Arrays.fill(secret,(byte)0);if(encoded!=null)Arrays.fill(encoded,(byte)0);}
    }
    public static void createProtected(Path path,boolean directory)throws java.io.IOException {
        FileAttribute<?> permission;
        var acl=Files.getFileAttributeView(path.getParent(),AclFileAttributeView.class);
        UserPrincipal owner=null;
        if(acl!=null) {
            String domain=System.getenv("USERDOMAIN"),user=System.getenv("USERNAME");
            if(domain==null||domain.isBlank()||user==null||user.isBlank())throw new java.io.IOException("Identidade Windows não confirmada.");
            // An unqualified name may resolve to a machine/domain instead of the current user.
            owner=path.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(domain+"\\"+user);
            var entry=AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(owner).setPermissions(AclEntryPermission.values());
            if(directory)entry.setFlags(AclEntryFlag.DIRECTORY_INHERIT,AclEntryFlag.FILE_INHERIT);
            var entries=List.of(entry.build());
            permission=new FileAttribute<List<AclEntry>>() { public String name(){return "acl:acl";}public List<AclEntry> value(){return entries;} };
        }else permission=PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(directory?"rwx------":"rw-------"));
        if(directory)Files.createDirectory(path,permission);else Files.createFile(path,permission);
        if(owner!=null&&!Files.getOwner(path).equals(owner))Files.setOwner(path,owner);
    }
}
