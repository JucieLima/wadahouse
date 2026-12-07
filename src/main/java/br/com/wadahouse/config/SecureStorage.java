package br.com.wadahouse.config;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;

/** Least-privilege defaults for a NEW environment; existing ACLs are diagnosed, never silently rewritten. */
public final class SecureStorage {
    private SecureStorage(){}
    private static volatile Set<UserPrincipal> windowsAccounts;
    private static Set<UserPrincipal> allowed(Path path)throws IOException {
        if(windowsAccounts!=null)return windowsAccounts;
        synchronized(SecureStorage.class){
            if(windowsAccounts!=null)return windowsAccounts;
            String command="[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false); [Security.Principal.WindowsIdentity]::GetCurrent().Name; foreach($s in @('S-1-5-18','S-1-5-32-544')){([Security.Principal.SecurityIdentifier]::new($s)).Translate([Security.Principal.NTAccount]).Value}";
            var process=new ProcessBuilder(Path.of(System.getenv("SystemRoot"),"System32/WindowsPowerShell/v1.0/powershell.exe").toString(),"-NoProfile","-NonInteractive","-Command",command).redirectErrorStream(true).start();
            String output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            try{if(process.waitFor()!=0)throw new IOException("Identidades NTFS não confirmadas.");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
            var result=new HashSet<UserPrincipal>();for(String line:output.split("\\R"))if(!line.isBlank())result.add(path.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(line.strip()));
            if(result.size()!=3)throw new IOException("Identidades NTFS não confirmadas.");windowsAccounts=Set.copyOf(result);return windowsAccounts;
        }
    }
    public static void ensureRoot(Path root)throws IOException {
        if(Files.exists(root,LinkOption.NOFOLLOW_LINKS)){check(root);return;}
        Files.createDirectories(root.getParent());
        if(Files.getFileAttributeView(root.getParent(),AclFileAttributeView.class)!=null){
            var entries=allowed(root).stream().map(user->AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(user).setPermissions(AclEntryPermission.values()).setFlags(AclEntryFlag.DIRECTORY_INHERIT,AclEntryFlag.FILE_INHERIT).build()).toList();
            Files.createDirectory(root,new FileAttribute<List<AclEntry>>(){public String name(){return "acl:acl";}public List<AclEntry> value(){return entries;}});
        }else Files.createDirectory(root,PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        check(root);
    }
    public static void check(Path path)throws IOException {
        if(!Files.exists(path,LinkOption.NOFOLLOW_LINKS))return;
        if(Files.isSymbolicLink(path)||!path.toRealPath().equals(path.toAbsolutePath().normalize()))throw new IOException("Links não são aceitos no ambiente de dados.");
        var acl=Files.getFileAttributeView(path,AclFileAttributeView.class);
        if(acl!=null){var accounts=allowed(path);if(acl.getAcl().stream().anyMatch(e->e.type()==AclEntryType.ALLOW&&!accounts.contains(e.principal())&&!e.permissions().isEmpty()))throw new AccessDeniedException(path.toString(),null,"Permissões NTFS inadequadas. Use a correção assistida para a conta operacional; não conceda acesso a grupos genéricos.");}
        else if(Files.getPosixFilePermissions(path).stream().anyMatch(p->p.name().startsWith("GROUP_")||p.name().startsWith("OTHERS_")))throw new AccessDeniedException(path.toString(),null,"Permissões de dados inadequadas.");
    }
    public static void checkEnvironment(Path root)throws IOException {
        for(String name:List.of("config","database","security","uploads","backups","logs","installation.lock","config/biometric-installation.lock","config/installation.properties","database/wadahouse.db"))check(root.resolve(name));
    }
}
